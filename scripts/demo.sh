#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/lib.sh"
sale=${1:-$(fresh_sale_id)}
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
"$ROOT/scripts/new-sale.sh" "$sale" 3
api="$BASE_URL/api/v1"

# 每个调用都是一个真实的 HTTP 请求；状态码、响应头与响应 JSON 可对照 Controller 断点。
call() {
    local want=$1 method=$2 url=$3 user=$4 key=$5 payload=$6
    local args=(-sS --max-time 25 -D "$tmp/headers" -o "$tmp/body" -w '%{http_code}' -X "$method" -H "X-User-Id: $user")
    [[ -z "$key" ]] || args+=(-H "Idempotency-Key: $key")
    [[ -z "$payload" ]] || args+=(-H 'Content-Type: application/json' --data "$payload")
    local got
    got=$(curl "${args[@]}" "$api$url")
    echo "$method $url  user=$user  HTTP $got"
    cat "$tmp/body"; echo
    if [[ "$got" != "$want" ]]; then echo "期望 HTTP $want" >&2; exit 1; fi
}
json_value() {
    python3 -c 'import json,sys; print(json.load(sys.stdin)[sys.argv[1]])' "$1" < "$tmp/body"
}
for user in 1000 1001 1002 1003; do
    call 201 POST "/flash-sales/$sale/orders" "$user" "breakfast-$user" '{"quantity":1}'
    [[ "$(json_value bucketId)" == "$((user % 4))" && "$(json_value totalMinor)" == 700 ]]
    json_value orderId > "$tmp/$user"
done
id=$(cat "$tmp/1002")
call 200 GET "/orders/$id" 1002 '' ''
call 200 POST "/orders/$id/payments/mock" 1002 '' '{"outcome":"DECLINE"}'
call 200 POST "/orders/$id/payments/mock" 1002 '' '{"outcome":"APPROVE"}'
call 200 POST "/orders/$id/payments/mock" 1002 '' '{"outcome":"APPROVE"}'
call 200 GET "/orders/$id/receipt" 1002 '' ''
call 201 POST "/flash-sales/$sale/orders" 1002 breakfast-1002 '{"quantity":1}'
grep -Eiq '^Idempotency-Replayed: true' "$tmp/headers"
[[ "$(json_value orderId)" == "$id" && "$(json_value status)" == PENDING_PAYMENT ]]
call 200 GET "/orders/$id" 1002 '' ''
[[ "$(json_value status)" == PAID ]]
call 409 POST "/flash-sales/$sale/orders" 1002 breakfast-1002 '{"quantity":2}'
[[ "$(json_value code)" == KEY_REUSED ]]
call 200 POST "/orders/$(cat "$tmp/1003")/cancel" 1003 '' ''
call 200 GET "/flash-sales/$sale/summary" 1002 '' ''
[[ "$(json_value orders)" == 4 ]]
"$ROOT/scripts/inspect.sh" "$sale"
echo "场次 $sale · 用户 1002 的已付订单 $id · 物理库 coffee_ds1，订单表 customer_order_0"
