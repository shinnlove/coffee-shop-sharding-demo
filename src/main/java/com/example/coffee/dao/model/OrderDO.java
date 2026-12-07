package com.example.coffee.dao.model;

import com.example.coffee.domain.OrderStatus;
import com.example.coffee.domain.model.Quote;
import java.util.UUID;

/** 订单主表快照。bucketId 跟随整笔交易，购买人、套餐金额与创建请求键一经写入即固定。 */
public class OrderDO {

    private int bucketId;
    private String orderId;
    private long saleId;
    private long userId;
    private String requestKey;
    private int quantity;
    private String currency;
    private long subtotalMinor;
    private long discountMinor;
    private long totalMinor;
    private OrderStatus status;
    private long expiresAtMs;

    public static OrderDO pending(int bucket, long saleId, long userId, String key,
                                  int quantity, Quote quote, long expiresAtMs) {
        OrderDO order = new OrderDO();
        order.bucketId = bucket;
        order.orderId = UUID.randomUUID().toString();
        order.saleId = saleId;
        order.userId = userId;
        order.requestKey = key;
        order.quantity = quantity;
        order.currency = quote.getCurrency();
        order.subtotalMinor = quote.getSubtotalMinor();
        order.discountMinor = quote.getDiscountMinor();
        order.totalMinor = quote.getTotalMinor();
        order.status = OrderStatus.PENDING_PAYMENT;
        order.expiresAtMs = expiresAtMs;
        return order;
    }

    public int getBucketId() { return bucketId; }
    public String getOrderId() { return orderId; }
    public long getSaleId() { return saleId; }
    public long getUserId() { return userId; }
    public String getRequestKey() { return requestKey; }
    public int getQuantity() { return quantity; }
    public String getCurrency() { return currency; }
    public long getSubtotalMinor() { return subtotalMinor; }
    public long getDiscountMinor() { return discountMinor; }
    public long getTotalMinor() { return totalMinor; }
    public OrderStatus getStatus() { return status; }
    public long getExpiresAtMs() { return expiresAtMs; }
}
