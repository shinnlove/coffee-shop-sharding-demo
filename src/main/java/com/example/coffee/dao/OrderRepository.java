package com.example.coffee.dao;

import com.example.coffee.dao.mapper.OrderMapper;
import com.example.coffee.dao.model.OrderDO;
import com.example.coffee.domain.OrderStatus;
import com.example.coffee.domain.SaleException;
import org.springframework.stereotype.Repository;

/** 在 Mapper 的单行操作上集中处理数据归属与状态写入断言。 */
@Repository
public class OrderRepository {

    private final OrderMapper orders;

    public OrderRepository(OrderMapper orders) {
        this.orders = orders;
    }

    /** 同一桶中有许多顾客。即使调用者猜到别人的订单号，仍需校验实际购买人。 */
    public OrderDO owned(int bucket, String id, long user, boolean lock) {
        OrderDO order = orders.find(bucket, id, lock);
        if (order == null || order.getUserId() != user) {
            throw SaleException.of(SaleException.Code.ORDER_NOT_FOUND);
        }
        return order;
    }

    /** 调用者必须已持有订单行锁。旧状态或影响行数不符要让整个事务回滚。 */
    public void finish(OrderDO order, OrderStatus status) {
        requireOne(orders.finish(order.getBucketId(), order.getOrderId(), status), "更新待付款订单");
    }

    public static void requireOne(int affected, String operation) {
        if (affected != 1) {
            throw new IllegalStateException(operation + "应影响 1 行，实际为 " + affected);
        }
    }
}
