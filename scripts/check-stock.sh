#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/lib.sh"
sale=${1:?用法 check-stock.sh 场次号}
check_sale_id "$sale"
for d in 0 1; do
    for t in 0 1; do
        bucket=$((d*2+t))
        # 同一桶的全部检查共享一个 InnoDB 一致性快照；核对过程中允许顾客继续下单。
        # 按单核对两条商品明细，避免不同订单的缺行和多行相互抵消。LEFT JOIN 保留零明细订单。
        row=$(physical_mysql "$d" -BN "coffee_ds$d" <<SQL
SET TRANSACTION ISOLATION LEVEL REPEATABLE READ;
START TRANSACTION WITH CONSISTENT SNAPSHOT;
SELECT COUNT(*), COALESCE(MAX(capacity),0), COALESCE(MAX(available),0)
  INTO @stock_rows, @capacity, @available FROM sale_stock_$t
 WHERE bucket_id=$bucket AND sale_id=$sale;
SELECT COUNT(*),
       COALESCE(SUM(CASE WHEN status IN ('PENDING_PAYMENT','PAID') THEN quantity ELSE 0 END),0),
       COALESCE(SUM(bucket_id<>$bucket OR MOD(user_id,4)<>$bucket),0)
  INTO @orders, @reserved, @bad_route FROM customer_order_$t WHERE sale_id=$sale;
SELECT COALESCE(SUM(line_count),0), COALESCE(SUM(line_count<>2),0)
  INTO @lines, @bad_lines
  FROM (
      SELECT COUNT(l.item_code) AS line_count
        FROM customer_order_$t o
        LEFT JOIN order_line_$t l ON l.bucket_id=o.bucket_id AND l.order_id=o.order_id
       WHERE o.sale_id=$sale
       GROUP BY o.bucket_id, o.order_id
  ) AS per_order;
SELECT COUNT(*) INTO @bad_receipts FROM customer_order_$t o
  LEFT JOIN receipt_$t r ON r.bucket_id=o.bucket_id AND r.order_id=o.order_id
 WHERE o.sale_id=$sale AND
       ((o.status='PAID' AND (r.order_id IS NULL OR r.total_minor<>o.total_minor OR r.currency<>o.currency))
        OR (o.status<>'PAID' AND r.order_id IS NOT NULL));
SELECT @stock_rows, @capacity, @available, @reserved, @orders, @lines, @bad_lines, @bad_receipts, @bad_route;
COMMIT;
SQL
)
        read -r stock_rows capacity available reserved orders lines bad_lines bad_receipts bad_route <<< "$row"
        [[ "$stock_rows" == 1 ]] || { echo "缺少库存桶 $bucket" >&2; exit 1; }
        if (( capacity != available+reserved || bad_lines != 0 || bad_receipts != 0 || bad_route != 0 )); then
            echo "核账失败：ds$d 表后缀 $t，请执行 inspect.sh $sale 查原始数据" >&2
            exit 1
        fi
        echo "ds$d/_$t · 桶 $bucket · 配额 $capacity = 可售 $available + 待付及已付 $reserved · 订单 $orders · 明细 $lines · 小票与路由通过"
    done
done
