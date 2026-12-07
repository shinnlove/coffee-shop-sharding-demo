package com.example.coffee.api;

import com.example.coffee.dao.model.OrderDO;
import com.example.coffee.domain.OrderStatus;
import com.example.coffee.domain.model.OrderLine;
import java.util.List;

/** 顾客可见的价格、状态和商品快照。创建重试回放首次受理的状态，GET 查询返回当前状态。 */
public final class OrderView {

    public final String orderId;
    public final long saleId;
    public final long userId;
    public final int bucketId;
    public final int quantity;
    public final String currency;
    public final long subtotalMinor;
    public final long discountMinor;
    public final long totalMinor;
    public final long expiresAtMs;
    public final OrderStatus status;
    public final List<OrderLine> lines;

    public OrderView(OrderDO order, OrderStatus status, List<OrderLine> lines) {
        this.orderId = order.getOrderId();
        this.saleId = order.getSaleId();
        this.userId = order.getUserId();
        this.bucketId = order.getBucketId();
        this.quantity = order.getQuantity();
        this.currency = order.getCurrency();
        this.subtotalMinor = order.getSubtotalMinor();
        this.discountMinor = order.getDiscountMinor();
        this.totalMinor = order.getTotalMinor();
        this.expiresAtMs = order.getExpiresAtMs();
        this.status = status;
        this.lines = lines;
    }
}
