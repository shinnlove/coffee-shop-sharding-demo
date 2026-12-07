"""用 Python 标准库并发发送真实 HTTP 请求。由 race.sh 创建独立场次并在结束后直查两个实例。"""
import concurrent.futures
import json
import os
import sys
from threading import Barrier
from urllib.error import HTTPError
from urllib.request import Request, build_opener, ProxyHandler

BASE, RUSH, REPLAY = sys.argv[1:]
API = BASE.rstrip("/") + "/api/v1"
SECOND_API = os.environ.get("SECOND_BASE_URL", BASE).rstrip("/") + "/api/v1"


def request(method, path, user, key=None, payload=None, endpoint=API):
    headers = {"X-User-Id": str(user)}
    data = None
    if key:
        headers["Idempotency-Key"] = key
    if payload is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(payload).encode()
    http_request = Request(endpoint + path, data=data, headers=headers, method=method)
    # BASE_URL 指向演示进程；使用直接连接使所有并发请求命中同一测试入口。
    try:
        response = build_opener(ProxyHandler({})).open(http_request, timeout=30)
    except HTTPError as error:
        response = error
    with response:
        return response.status, json.load(response), response.headers.get("Idempotency-Replayed")


def buy(sale, user, key, quantity=1, endpoint=API):
    return request("POST", "/flash-sales/{}/orders".format(sale), user, key, {"quantity": quantity}, endpoint)


def parallel(function, values, workers=16):
    with concurrent.futures.ThreadPoolExecutor(max_workers=workers) as executor:
        return list(executor.map(function, values))


def verify(condition, message):
    if not condition:
        raise AssertionError(message)


def expect(reply, status, field=None, value=None):
    verify(reply[0] == status, "HTTP {}，实际 {}".format(status, reply))
    if field:
        verify(reply[1].get(field) == value, "期望 {}={}，实际 {}".format(field, value, reply))
    return reply[1]


# 16 个并发槽位，64 位不同顾客，四桶各仅 2 份。
results = parallel(lambda user: buy(RUSH, user, "rush-{}".format(user)), range(12000, 12064))
winners = [reply for reply in results if reply[0] == 201]
sold_out = [reply for reply in results if reply[0] == 409 and reply[1].get("code") == "SOLD_OUT"]
verify(len(winners) == 8 and len(sold_out) == 56, "争抢中出现非预期响应 {}".format(results))
verify(sorted(reply[1]["bucketId"] for reply in winners) == [0, 0, 1, 1, 2, 2, 3, 3], "桶配额错误")
expect(request("GET", "/flash-sales/{}/summary".format(RUSH), 12000), 200, "orders", 8)
print("争抢 | 64 位顾客，16 并发，每桶 2 份 | 成功 8，售罄 56，跨库计数 8")

# 同一终端超时重发 16 次，只能出现一次首次受理。所有返回体必须完全相同。
user = 13000
key = "same-request"
gate = Barrier(16)


def duplicate(index):
    gate.wait(timeout=20)
    return buy(REPLAY, user, key, 2, (API, SECOND_API)[index % 2])


duplicates = parallel(duplicate, range(16))
for reply in duplicates:
    expect(reply, 201)
first = duplicates[0][1]
verify(all(reply[1] == first for reply in duplicates), "重放返回体不同")
verify(sorted(reply[2] for reply in duplicates) == ["false"] + ["true"] * 15, "首次受理计数错误")
expect(buy(REPLAY, user, key, 1), 409, "code", "KEY_REUSED")
expect(buy(REPLAY, user, "another-key", 2), 409, "code", "ALREADY_ORDERED")
# 这个桶只剩一份。另一位同桶买家抢两份会售罄，另外三个桶仍有配额。
expect(buy(REPLAY, user + 4, "bucket-shortage", 2), 409, "code", "SOLD_OUT")
path = "/orders/" + first["orderId"]
expect(request("GET", path, user + 4), 404, "code", "ORDER_NOT_FOUND")
expect(request("GET", path + "/receipt", user), 409, "code", "NOT_PAID")


def approve(index):
    return request("POST", path + "/payments/mock", user, payload={"outcome": "APPROVE"},
                   endpoint=(API, SECOND_API)[index % 2])


for reply in parallel(approve, range(16)):
    expect(reply, 200, "outcome", "APPROVED")
receipt = expect(request("GET", path + "/receipt", user), 200, "totalMinor", 1400)
verify(receipt["paidAtMs"] > 0, "缺少小票时间")
expect(request("POST", path + "/cancel", user), 409, "code", "ALREADY_PAID")
expect(request("GET", path, user), 200, "status", "PAID")
verify(buy(REPLAY, user, key, 2)[1] == first, "支付后的创建重放发生变化")
print("重试 | 同键 16 次，一次创建、15 次回放 | 16 次模拟批准，查得一张 1400 美分小票")
if SECOND_API != API:
    print("双进程 | 幂等重试与重复支付轮流发往 {} 和 {}".format(API, SECOND_API))

# 两个线程越过同一道栅栏分别支付和取消，二者只允许一个成功。
buyer = 13001
order = expect(buy(REPLAY, buyer, "pay-vs-cancel"), 201)
race_path = "/orders/" + order["orderId"]
gate = Barrier(2)


def pay_or_cancel(action):
    gate.wait(timeout=20)
    if action == "pay":
        return request("POST", race_path + "/payments/mock", buyer, payload={"outcome": "APPROVE"})
    return request("POST", race_path + "/cancel", buyer)


pay, cancel = parallel(pay_or_cancel, ["pay", "cancel"], 2)
final = expect(request("GET", race_path, buyer), 200)["status"]
if final == "PAID":
    expect(pay, 200, "outcome", "APPROVED")
    expect(cancel, 409, "code", "ALREADY_PAID")
    expect(request("GET", race_path + "/receipt", buyer), 200, "totalMinor", 700)
else:
    verify(final == "CANCELLED", "意外终态 {}".format(final))
    expect(cancel, 200, "outcome", "CANCELLED")
    expect(pay, 409, "code", "ORDER_CLOSED")
    expect(request("POST", race_path + "/cancel", buyer), 200, "outcome", "CANCELLED")
    expect(request("GET", race_path + "/receipt", buyer), 409, "code", "NOT_PAID")
print("支付与取消同时到达 | 最终 {}，HTTP {} / {}".format(final, pay[0], cancel[0]))
