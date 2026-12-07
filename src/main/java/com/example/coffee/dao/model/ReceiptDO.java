package com.example.coffee.dao.model;

/** 支付成功时写入的小票。重复支付读取同一笔金额和同一个支付时间。 */
public class ReceiptDO {

    private String orderId;
    private String currency;
    private long totalMinor;
    private long paidAtMs;

    public String getOrderId() { return orderId; }
    public String getCurrency() { return currency; }
    public long getTotalMinor() { return totalMinor; }
    public long getPaidAtMs() { return paidAtMs; }
}
