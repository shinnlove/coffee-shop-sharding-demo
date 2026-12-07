#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/lib.sh"
sale=${1:?用法 new-sale.sh 场次号 每桶份数}
capacity=${2:?需要每桶份数}
check_sale_id "$sale"
[[ "$capacity" =~ ^[1-9][0-9]{0,5}$ ]] || { echo "每桶配额须为 1 到 999999" >&2; exit 2; }

# 相同场次号重跑只补未初始化的桶。已经消耗的名额不会被加回，已存在的配额不会被调大。
for d in 0 1; do
    {
        echo "SET @first_bucket=$((d * 2)), @sale=$sale, @capacity=$capacity;"
        cat "$ROOT/db/seed-sale.sql"
    } | physical_mysql "$d" "coffee_ds$d"
    for t in 0 1; do
        actual=$(scalar "$d" "SELECT capacity FROM sale_stock_$t WHERE bucket_id=$((2*d+t)) AND sale_id=$sale")
        [[ "$actual" == "$capacity" ]] || { echo "场次 $sale 已存在且配额为 $actual，请另选场次号" >&2; exit 1; }
    done
done
echo "已核对场次 $sale，四桶初始配额各 $capacity 份"
