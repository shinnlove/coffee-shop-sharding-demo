# 运行与验收记录

2026-12-07，Linux x86_64。使用 Amazon Corretto 1.8.0_514、Maven 3.9.9、Spring Boot 2.7.18、MyBatis Starter 2.3.2、ShardingSphere-JDBC 5.2.1 与 MySQL Connector/J 8.0.33。两套 MySQL Community Server 5.6.30 来自与 Dockerfile 相同、SHA-256 已核对的 Oracle 归档。两个进程使用独立数据目录、端口、schema 和 server_uuid。所有业务请求通过 HTTP 进入 Spring MVC，核账脚本使用 MySQL 客户端直连物理库。

| 验收项 | 实测结果 | 记录 |
|---|---|---|
| 下单到小票 | 场次 23002，用户 1000 至 1003 各下一单，覆盖全部物理节点。1002 拒付后批准并重复批准，小票金额 700。1003 取消并归还库存。 | [HTTP 和物理表输出](demo-http-mysql.txt) |
| 分片与绑定表 | 实际日志显示 1002 的下单、库存、两条明细、小票均落 ds1 的 _0 表组。查订单明细的 JOIN 命中同一物理库。场次 COUNT 在每个库内 UNION ALL 两个子查询。 | [同场次相关 Logic SQL 和 Actual SQL](logic-and-actual-sql.txt) |
| 逐桶核账 | 每个库存桶满足“初始 = 可售 + 待付及已付份数”，购买人的路由、商品明细数和支付小票核对通过。 | [演示场次结余](demo-balance.txt) |
| 售罄与独立买家 | 64 个不同用户，16 并发，4 桶各 2 份。8 单成功，56 次 SOLD_OUT，每桶 2 单，各有 4 条商品明细。 | [并发与双 JVM](race-two-jvms.txt) |
| 进程间重试 | 同键 16 次创建和 16 次批准交替发往 8088、8089 两个 JVM。1 次创建、15 次回放，响应体相同，两份套餐只出一张 1400 美分小票。断言另覆盖改数量、换键、同桶余额不足、同桶其他用户查单和已付取消。 | [请求结果与两库核账](race-two-jvms.txt) |
| 支付与取消竞争 | 两个 HTTP 请求同时越过栅栏。此轮最终 CANCELLED，支付 409、取消 200，重复取消后配额也正确。脚本按实际获锁顺序检查两种合法终态。 | [竞态实际结果](race-two-jvms.txt) |
| 到期归还 | 独立短时进程使用 HOLD_SECONDS=3、EXPIRY_SCAN_MS=1000。两单均 EXPIRED，迟到支付 409，各自桶余额恢复为 2。 | [到期演练](expiry.txt) |
| 付款部分失败 | 只在独立验收库用临时触发器让写小票报错。前一步状态更新被回滚，原下单的库存预占仍在。移除触发器后再次批准成功。 | [故障前后物理结果](payment-rollback.txt) |
| 重启持久性 | 停止 Java 进程和两个 mysqld 后，使用原数据目录启动两库，再启动应用。场次 22001 的 1002 原订单号、已付状态与原小票仍可读。 | [重启后实际读取](restart.txt) |

`mvn clean package` 在 JDK 8 构建成功。Shell 已通过 `bash -n`。Compose v2.32.4 成功解析 `compose.yaml`。Maven、Temurin、Ubuntu 三个基础镜像标签均可解析到 AMD64 清单。容器镜像构建和容器启动未执行，端到端结果来自上面的原生运行。

`logic-and-actual-sql.txt` 按场次号及已付订单 UUID 筛选，保留实际绑定值，并将多行 SQL 合成一行。脚本会同时记录表达式改写前后的语句。新开场次的订单号、付款时间与竞态获锁顺序自然会不同。

## 取消了一单，为什么汇总仍是 4 单？

在仓库根目录读取场次 `23002` 的验收记录，无需启动应用或数据库。

```bash
grep -A 1 -e '/cancel .*user=1003' -e '/23002/summary' docs/verification/demo-http-mysql.txt
grep -F 'Actual SQL: ds1 ::: UPDATE sale_stock_1' docs/verification/logic-and-actual-sql.txt
cat docs/verification/demo-balance.txt
```

1. **看订单数。** 用户 `1003` 取消成功后，`summary` 仍返回 `{"orders":4}`。[订单查询](../../src/main/resources/mapper/OrderMapper.xml)中的 `countBySale` 只按场次统计，已取消的订单也算一单。
2. **看库存变化。** 桶 3 对应 `ds1` 的 `sale_stock_1`。两条 SQL 先扣 1 份，再加回 1 份。对照[取消逻辑](../../src/main/java/com/example/coffee/service/CheckoutService.java)和[库存 SQL](../../src/main/resources/mapper/StockMapper.xml)，可以看到关单时按原订单份数归还配额。
3. **看四个桶的合计。** [核账脚本](../../scripts/check-stock.sh)只把待付和已付订单的 `quantity` 计入占用。桶 3 仍有 1 条订单记录，库存占用为 0。四个桶合计占用 `1 + 1 + 1 + 0 = 3` 份，可售 `2 + 2 + 2 + 3 = 9` 份，正好是初始的 12 份。
