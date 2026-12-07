package com.example.coffee.domain;

/** 只有待付款订单占有可释放的名额。已付款订单占用最终售出份额。 */
public enum OrderStatus {
    PENDING_PAYMENT, PAID, CANCELLED, EXPIRED
}
