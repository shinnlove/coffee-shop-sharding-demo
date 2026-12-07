package com.example.coffee.domain;

/** 可向买家解释的业务拒绝。事务中抛出时，已经写入的订单、明细和库存变更一同回滚。 */
public final class SaleException extends RuntimeException {

    public enum Code {
        INVALID_REQUEST(400, "请检查用户、活动、订单号、购买份数与请求格式"),
        INVALID_KEY(400, "请提供一个 8 到 64 位的 Idempotency-Key"),
        SALE_NOT_FOUND(404, "该活动在本桶尚未发售"),
        ORDER_NOT_FOUND(404, "未找到该用户的这笔订单"),
        SOLD_OUT(409, "该用户所在桶的可售套餐数量不足"),
        ALREADY_ORDERED(409, "本场每位顾客只能创建一笔订单"),
        KEY_REUSED(409, "同一幂等键对应的购买份数发生了变化"),
        ORDER_CLOSED(409, "订单已关闭"),
        ALREADY_PAID(409, "订单已经付款"),
        NOT_PAID(409, "付款完成后才能查看小票"),
        RETRY_LATER(503, "数据库暂时繁忙，请以同一请求稍后重试");

        public final int httpStatus;
        public final String message;

        Code(int httpStatus, String message) {
            this.httpStatus = httpStatus;
            this.message = message;
        }
    }

    private final Code code;

    private SaleException(Code code) {
        super(code.message);
        this.code = code;
    }

    public static SaleException of(Code code) {
        return new SaleException(code);
    }

    public Code getCode() {
        return code;
    }
}
