#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/lib.sh"
sale=${1:-1001}
check_sale_id "$sale"
for d in 0 1; do
    # 四处都查；打印实际实例标识与表名，不能用 Java 端推算结果冒充落库证据。
    physical_mysql "$d" -t "coffee_ds$d" -e 'SELECT VERSION() AS mysql_version, @@server_uuid AS server_uuid, DATABASE() AS physical_db'
    for t in 0 1; do
        echo "ds$d / customer_order_$t · order_line_$t · receipt_$t · sale_stock_$t"
        physical_mysql "$d" -t "coffee_ds$d" <<SQL
SELECT bucket_id, capacity, available FROM sale_stock_$t WHERE sale_id=$sale;
SELECT user_id, order_id, quantity, subtotal_minor, discount_minor, total_minor, status
  FROM customer_order_$t WHERE sale_id=$sale ORDER BY user_id;
SELECT l.order_id, l.item_code, l.quantity, l.line_total_minor FROM order_line_$t l
  JOIN customer_order_$t o ON l.bucket_id=o.bucket_id AND l.order_id=o.order_id
 WHERE o.sale_id=$sale ORDER BY o.user_id,l.item_code;
SELECT r.order_id, r.total_minor, r.paid_at_ms FROM receipt_$t r
  JOIN customer_order_$t o ON r.bucket_id=o.bucket_id AND r.order_id=o.order_id
 WHERE o.sale_id=$sale ORDER BY o.user_id;
SQL
    done
done
