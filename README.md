# Coffee Shop 秒杀分库分表

用户 `1002` 抢到一份 700 美分的咖啡早餐。从下单到模拟付款，MyBatis 始终写 `customer_order`、`order_line`、`sale_stock` 和 `receipt` 这些逻辑表名。ShardingSphere-JDBC 根据 `bucket_id` 改写 SQL，将这位买家的数据写入 `coffee_ds1` 中后缀为 `_0` 的物理表。

这个支付 OLTP 示例使用 JDK 8、Spring Boot 2.7.18、MyBatis、ShardingSphere-JDBC 5.2.1 和两个独立的 MySQL 5.6.30 实例。每次下单、付款或关单都在一个分片内完成本地事务。

## 跑一笔订单

准备 Docker Compose v2、Bash、curl 和 Python 3。MySQL 5.6.30 镜像面向 AMD64，首次构建需下载 MySQL 归档和 Maven 依赖。下面的命令从克隆仓库开始。

```bash
git clone https://github.com/shinnlove/coffee-shop-sharding-demo.git
cd coffee-shop-sharding-demo
./scripts/up.sh
sale_id=$(date +%s)
./scripts/demo.sh "$sale_id"
```

`demo.sh` 让四位买家分别通过 HTTP 下单。它会为 `1002` 模拟拒付、批准和重复批准，为 `1003` 取消订单，最后直连两个 MySQL 打印物理表和订单。下面在同一终端用 `$sale_id` 核对刚才的场次。若直接运行 `./scripts/demo.sh`，脚本会自动生成场次号，可从输出末行读到它。

```bash
./scripts/routes.sh > /tmp/coffee-routes.log
grep 'INSERT INTO receipt_0' /tmp/coffee-routes.log
./scripts/inspect.sh "$sale_id"
./scripts/check-stock.sh "$sale_id"
```

在待付订单到期前，桶 0、1、2 应各剩 2 份。桶 3 的订单已取消，可售库存恢复到 3 份。可以对照[逐桶核账结果](docs/verification/demo-balance.txt)检查输出。

## 用户 1002 的订单去了哪里

Java 先计算 `bucket_id = userId % 4`。配置中的两条 INLINE 表达式分别计算数据源编号 `bucket_id.intdiv(2)` 和物理表后缀 `bucket_id % 2`。用户 `1002` 得到桶 `2`，所以走 `ds1`，表后缀为 `_0`。

| 买家 | 桶 | 实际订单表 | `demo.sh` 执行后的状态 |
|---|---:|---|---|
| 1000 | 0 | `coffee_ds0.customer_order_0` | `PENDING_PAYMENT` |
| 1001 | 1 | `coffee_ds0.customer_order_1` | `PENDING_PAYMENT` |
| 1002 | 2 | `coffee_ds1.customer_order_0` | `PAID`，两条商品明细，一张小票 |
| 1003 | 3 | `coffee_ds1.customer_order_1` | `CANCELLED`，配额已归还本桶 |

例如，1002 抢一份早餐时，库存 Mapper 使用逻辑表 `sale_stock`。下面是随项目保存的场次 `23002` 的真实路由日志，四个绑定值依次是扣减份数、桶号、场次和最低可用份数。

```text
Actual SQL: ds1 ::: UPDATE sale_stock_0 SET available = available - ? WHERE bucket_id = ? AND sale_id = ? AND available >= ? ::: [1, 2, 23002, 1]
```

活动开始前先把配额分给四个桶。下单时在买家所属的桶占单、扣配额、写明细，库存不足会回滚刚插入的订单。付款、取消和超时都先锁住同一行订单。付款批准后写小票，取消或到期时归还本桶配额。一个桶售罄时，该桶的买家会收到 `SOLD_OUT`，其他桶可以继续销售。

![下单流程：占单、幂等重放、扣本桶配额和写入明细](docs/figures/create-flow.svg)

![订单状态：待付款、已付、取消和到期](docs/figures/order-state.svg)

## 图文导读

| 想追的链路 | 项目配图 |
|---|---|
| 一个 Spring Boot 进程如何连接两个物理库 | [系统架构](docs/figures/architecture.svg) |
| 用户付款时，行锁、状态更新、小票和 HTTP 响应的先后关系 | [支付时序](docs/figures/payment-sequence.svg) |
| 四类业务表如何用桶号、订单号和场次关联 | [逻辑 ER 图](docs/figures/schema.svg) |
| 从 Controller、Service 跟到 Repository 和 Mapper | [核心类图](docs/figures/classes.svg) |

完整导读收录了六张图、分片路由演算和框架断点。克隆后用浏览器打开 `docs/Coffee-Shop-Sharding-Guide.html` 即可离线阅读。[查看 HTML 文件](docs/Coffee-Shop-Sharding-Guide.html)

## 两份 ShardingSphere 配置分别怎么读

| 文件 | 跟着哪条业务看 |
|---|---|
| [Coffee Shop 默认配置](src/main/resources/application.yml) | 启动项目时加载。`ds0`、`ds1` 对应两个 MySQL，四类逻辑表按 `bucket_id` 路由。`customer_order`、`order_line` 和 `receipt` 是绑定表，库存按相同规则分片。 |
| [支付系统参考配置](application-payment-reference.yml) | 独立的 `pay_order`、`pay_attempt`、`pay_receipt` 示例，按 `route_slot` 分片，展示 ZooKeeper 集群配置、读写分离、缺少分片条件的 SQL 审计和 Snowflake 流水号。运行这套配置需要另备支付表、主从库、ZooKeeper 和相应的 `PAY_*` 环境变量。 |

每笔咖啡订单写入一个分片。按场次汇总时，`SELECT COUNT(*) FROM customer_order WHERE sale_id = ?` 没有桶号，ShardingSphere 会查询两个库并合并结果。可以在[实测 SQL](docs/verification/logic-and-actual-sql.txt)中对照定点写和跨库读。完整的 HTTP 响应、库存核账、并发重试和回滚结果见[验收记录](docs/verification/README.md)。

## 在 IDE 里单步调试

在本地用 JDK 8 打开 `pom.xml`。仅将数据库放进 Docker 的方式适合打断点。

```bash
docker compose up --build -d ds0 ds1
docker compose ps
# 两个服务均 healthy 后，启动 com.example.coffee.CoffeeApplication，或使用
./scripts/run-local.sh
```

另开终端执行 `./scripts/demo.sh`。命令通过默认的 `8088` 访问本机 Java 进程，通过两个容器查物理表。如果之前运行过全套 Compose，先执行 `docker compose stop app` 释放 8088。

**已有 MySQL 5.6.30 的本机模式。** 默认连接两个 TCP 端口 33306、33307。提供已有账号，初始化阶段需能创建 `coffee_ds0`、`coffee_ds1` 并建表。下面使用当前终端输入的口令。若本机只有一个 MySQL，可把两个端口都设为 3306，仍能验证跨 schema 路由。要观察两个实例间的隔离，使用不同的 mysqld 进程。

```bash
export DB_MODE=native DB_USER=root
printf 'Local MySQL password: '; IFS= read -rs DB_PASSWORD; echo; export DB_PASSWORD
export DS0_HOST=127.0.0.1 DS0_PORT=33306 DS1_HOST=127.0.0.1 DS1_PORT=33307
./scripts/init-native.sh
./scripts/run-local.sh
```

在另一终端设置相同的 `DB_MODE`、数据源端口和账号后运行请求脚本。`init-native.sh` 可重跑，补齐物理表和默认场次，不重置已使用的库存。应用与演练脚本日常使用 SELECT、INSERT、UPDATE 即可。默认 Docker 演示账号为 `coffee / coffee_local`，仅绑定回环地址的端口。

## 手工跟踪一个请求

默认场次 1001 各桶初始 3 份。以下两条命令把同一个买家和同一幂等键发两次。第二次响应头应为 `Idempotency-Replayed: true`，订单 UUID 相同。响应 JSON 中的 `quantity` 表示套餐份数。

```bash
for attempt in 1 2; do
  curl -si -X POST 'http://127.0.0.1:8088/api/v1/flash-sales/1001/orders' \
    -H 'Content-Type: application/json' -H 'X-User-Id: 1002' \
    -H 'Idempotency-Key: my-breakfast-1002' --data '{"quantity":1}'
done
./scripts/inspect.sh 1001
```

将返回的 UUID 填入 `order_id` 后可继续支付、查询订单并查小票。`demo.sh` 会自动提取 UUID 并完成同一流程。

```bash
order_id='填入返回的订单 UUID'
curl -sS -X POST "http://127.0.0.1:8088/api/v1/orders/$order_id/payments/mock" \
  -H 'X-User-Id: 1002' -H 'Content-Type: application/json' --data '{"outcome":"APPROVE"}'
curl -sS -H 'X-User-Id: 1002' "http://127.0.0.1:8088/api/v1/orders/$order_id"
curl -sS -H 'X-User-Id: 1002' "http://127.0.0.1:8088/api/v1/orders/$order_id/receipt"
./scripts/check-stock.sh 1001
```

**为什么付款成功后重试下单仍显示待付款？** 同一买家在同一场次用相同幂等键和份数重试时，创建接口会重放首次下单的响应，状态仍为 `PENDING_PAYMENT`。要查看当前状态，请用上面的 `GET /api/v1/orders/{id}` 查询，支付成功后应看到 `PAID`。若沿用原键把份数从 1 改为 2，接口会返回 `409 KEY_REUSED`。这三种响应可以在[用户 1002 的 HTTP 记录](docs/verification/demo-http-mysql.txt)中对照。

## 先打开哪些文件

| 顺序 | 位置 | 在这里观察什么 |
|---:|---|---|
| 1 | [活动入口](src/main/java/com/example/coffee/api/FlashSaleController.java) | `create` 拿到活动、顾客、请求键和份数 |
| 2 | [抢购事务](src/main/java/com/example/coffee/service/FlashOrderService.java) | `create` 先占单，再扣本桶配额，最后写两条商品快照 |
| 3 | [订单 SQL](src/main/resources/mapper/OrderMapper.xml) 和 [库存 SQL](src/main/resources/mapper/StockMapper.xml) | 每条写入都携带同一 `bucket_id`，表名仍为逻辑名 |
| 4 | [分片配置](src/main/resources/application.yml) | `actual-data-nodes`、`binding-tables` 和分库、分表两级 INLINE 算法 |
| 5 | [支付与关单](src/main/java/com/example/coffee/service/CheckoutService.java) | 订单锁、终态、库存归还与唯一小票 |
| 6 | [建表](db/schema.sql) 与 [物理表检查](scripts/inspect.sh) | 两个实例、每库八张业务表及各自的数据 |
| 7 | [代码和框架断点](docs/Coffee-Shop-Sharding-Guide.html#debug) | 从 MyBatis 进入 5.2.1 的 PreparedStatement、KernelProcessor 和 InlineShardingAlgorithm |

## 其他演练

| 操作 | 命令或用法 |
|---|---|
| 建独立场次 | `./scripts/new-sale.sh 9001 2` 分给四个桶各 2 份。重跑保留余额。运营初始化两个实例全部成功后再开放该场次。 |
| 并发抢购 | `./scripts/race.sh` 建两个新场次，校验 64 人争 8 份、16 次重放、重复支付、同桶余额不足、同桶他人查单和支付取消竞态。Python 标准库负责并发 HTTP，Shell 负责建场和物理核账。 |
| 双应用实例 | 另起一个 Java 进程，共用两个库并指定 `HTTP_PORT=8089`。运行 `SECOND_BASE_URL=http://127.0.0.1:8089 ./scripts/race.sh`，幂等重放和支付轮流发往两个 JVM。 |
| 到期归还 | 用 `HOLD_SECONDS=3 EXPIRY_SCAN_MS=1000 ./scripts/up.sh` 启动短时演练，再执行 `./scripts/expiry.sh`。结束后用 `./scripts/up.sh` 恢复默认 900 秒和 15 秒扫描间隔。短时设置适用于独立的到期演练。 |
| 原生应用日志 | `./scripts/routes.sh /path/to/app.log` 将多行 SQL 合成一行，保留绑定值、数据源与物理表名。可用 `./scripts/run-local.sh 2>&1 \| tee /tmp/coffee-app.log` 记录本地日志。 |
| 定点查账 | `./scripts/check-stock.sh 场次号` 按桶核对初始配额、可售余额、占用量、两条明细与支付小票。每桶读同一个 InnoDB 快照。 |

## 实现范围与版本

这是 Coffee Shop 2.0 的独立秒杀活动。沿用 `coffee-pastry` 套餐、整数美分、两条商品快照、模拟支付及小票。常规购物车、店主队列和真实支付渠道属于原工程或后续业务。此活动一人一单、每单一到两份，取消或超时后同场的购买资格仍已使用。`X-User-Id` 是本地演示身份。

Spring Boot 2.7.18、JDK 8、MyBatis Starter 2.3.2、ShardingSphere-JDBC Starter 5.2.1、Connector/J 8.0.33、MySQL Server 5.6.30。POM 对齐 ShardingSphere 所需的 SnakeYAML 1.33。MySQL 镜像用原工程的固定版本归档及 SHA-256 构建。应用交易只依赖两个 MySQL 实例；预分桶将下单、支付与关单各自收敛成一个本地事务。导读末节说明拆成独立库存服务时的 Seata TCC 设计边界。

[ShardingSphere 5.2.1 Spring Boot 分片配置](https://shardingsphere.apache.org/document/5.2.1/en/user-manual/shardingsphere-jdbc/spring-boot-starter/rules/sharding/) · [Spring Boot 2.7 系统要求](https://docs.spring.io/spring-boot/docs/2.7.x/reference/html/getting-started.html)
