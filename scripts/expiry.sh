#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/lib.sh"
sale=$(fresh_sale_id)
"$ROOT/scripts/new-sale.sh" "$sale" 2
python3 - "$BASE_URL" "$sale" <<'PY'
import json, sys, time
from urllib.error import HTTPError
from urllib.request import Request, urlopen
base, sale = sys.argv[1:]
def call(method, path, user, payload=None):
    body = json.dumps(payload).encode() if payload is not None else None
    req = Request(base + "/api/v1" + path, method=method, data=body,
                  headers={"X-User-Id": str(user), "Idempotency-Key": "expiry-test",
                           "Content-Type": "application/json"})
    try:
        response = urlopen(req, timeout=15)
    except HTTPError as error:
        response = error
    with response:
        return response.status, json.load(response)
def require(test, message):
    if not test:
        raise RuntimeError(message)
orders = []
for user in (17000, 17001):
    status, order = call("POST", "/flash-sales/" + sale + "/orders", user, {"quantity": 1})
    require(status == 201, order)
    orders.append((user, "/orders/" + order["orderId"], order["expiresAtMs"]))
delay = max(item[2] for item in orders) / 1000 - time.time()
require(delay <= 60, "请按 README 以 HOLD_SECONDS=3、EXPIRY_SCAN_MS=1000 启动超时演练实例")
time.sleep(max(0, delay + .2))
user, path, _ = orders[0]
status, body = call("POST", path + "/payments/mock", user, {"outcome":"APPROVE"})
require(status == 409 and body["code"] == "ORDER_CLOSED", body)
for user, path, _ in orders:
    for attempt in range(40):
        status, body = call("GET", path, user)
        if status == 200 and body["status"] == "EXPIRED":
            break
        time.sleep(.5)
    else:
        raise RuntimeError("未观察到扫描关单，请检查 EXPIRY_SCAN_MS")
print("超时 | 两单均为 EXPIRED，过期支付返回 409，等待核对两个桶的归还量")
PY
"$ROOT/scripts/check-stock.sh" "$sale"
