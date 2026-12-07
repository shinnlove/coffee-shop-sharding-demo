# Coffee Shop 秒杀分库分表

用户 `1002` 抢到一份 700 美分的咖啡早餐。从下单到模拟付款，MyBatis 始终写 `customer_order`、`order_line`、`sale_stock` 和 `receipt` 这些逻辑表名。ShardingSphere-JDBC 根据 `bucket_id` 改写 SQL，将这位买家的数据写入 `coffee_ds1` 中后缀为 `_0` 的物理表。

这个支付 OLTP 示例使用 JDK 8、Spring Boot 2.7.18、MyBatis、ShardingSphere-JDBC 5.2.1 和两个独立的 MySQL 5.6.30 实例。每次下单、付款或关单都在一个分片内完成本地事务。

## 跑一笔订单

准备 Docker Compose v2、Bash、curl 和 Python 3。MySQL 5.6.30 镜像面向 AMD64，首次构建需下载 MySQL 归档和 Maven 依赖。下面的命令从克隆仓库开始。

```bash
git clone https://github.com/shinnlove/coffee-shop-sharding-demo.git
cd coffee-shop-sharding-demo
./scripts/up.sh
./scripts/demo.sh
```

`demo.sh` 新建场次，让四位买家分别通过 HTTP 下单。它会为 `1002` 模拟拒付、批准和重复批准，为 `1003` 取消订单，最后直连两个 MySQL 打印物理表和订单。拿脚本末行打印的场次号，可以逐桶核对库存。

```bash
./scripts/routes.sh > /tmp/coffee-routes.log
grep 'INSERT INTO receipt_0' /tmp/coffee-routes.log
# 例如，查默认场次；复核刚才的订单时换成脚本打印的场次号
./scripts/inspect.sh 1001
./scripts/check-stock.sh 1001
```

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
