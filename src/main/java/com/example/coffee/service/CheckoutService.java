package com.example.coffee.service;

import com.example.coffee.dao.OrderRepository;
import com.example.coffee.dao.mapper.OrderMapper;
import com.example.coffee.dao.mapper.ReceiptMapper;
import com.example.coffee.dao.mapper.StockMapper;
import com.example.coffee.dao.model.OrderDO;
import com.example.coffee.domain.OrderStatus;
import com.example.coffee.domain.SaleBucket;
import com.example.coffee.domain.SaleException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 模拟支付、人工取消及到期关单。三个入口以相同的订单行锁仲裁终态。 */
@Service
public class CheckoutService {

    public enum PaymentIntent { APPROVE, DECLINE }
    public enum Outcome { APPROVED, DECLINED, CANCELLED, EXPIRED }

    private final OrderRepository repository;
    private final OrderMapper orders;
    private final StockMapper stock;
    private final ReceiptMapper receipts;

    public CheckoutService(OrderRepository repository, OrderMapper orders,
                           StockMapper stock, ReceiptMapper receipts) {
        this.repository = repository;
        this.orders = orders;
        this.stock = stock;
        this.receipts = receipts;
    }

    /**
     * 模拟支付结果。付款成功只结转订单并开小票，套餐名额在下单时已经占用。
     * 等待锁的请求必须重读状态，支付和取消并发时只有一个操作能从待付款转为终态。
     */
    @Transactional
    public Outcome pay(long user, String id, PaymentIntent intent) {
        OrderDO order = repository.owned(SaleBucket.forUser(user), id, user, true);
        if (order.getStatus() == OrderStatus.PAID) {
            if (intent == PaymentIntent.DECLINE) {
                throw SaleException.of(SaleException.Code.ALREADY_PAID);
            }
            return Outcome.APPROVED;
        }
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw SaleException.of(SaleException.Code.ORDER_CLOSED);
        }

        // 先取到锁，再判断截止时间。若已到期，要先提交归还库存，再由 Controller 返回冲突。
        long now = System.currentTimeMillis();
        if (now >= order.getExpiresAtMs()) {
            close(order, OrderStatus.EXPIRED);
            return Outcome.EXPIRED;
        }
        if (intent == PaymentIntent.DECLINE) {
            return Outcome.DECLINED;
        }
        repository.finish(order, OrderStatus.PAID);
        OrderRepository.requireOne(receipts.issue(order, now), "开具支付小票");
        return Outcome.APPROVED;
    }

    @Transactional
    public Outcome cancel(long user, String id) {
        OrderDO order = repository.owned(SaleBucket.forUser(user), id, user, true);
        if (order.getStatus() == OrderStatus.PAID) {
            throw SaleException.of(SaleException.Code.ALREADY_PAID);
        }
        if (order.getStatus() == OrderStatus.EXPIRED) {
            return Outcome.EXPIRED;
        }
        if (order.getStatus() == OrderStatus.PENDING_PAYMENT) {
            if (System.currentTimeMillis() >= order.getExpiresAtMs()) {
                close(order, OrderStatus.EXPIRED);
                return Outcome.EXPIRED;
            }
            close(order, OrderStatus.CANCELLED);
        }
        return Outcome.CANCELLED;
    }

    /** 后台扫描只提供候选订单；拿到锁以后还要确认它没有被顾客支付或取消。 */
    @Transactional
    public void expire(int bucket, String id) {
        OrderDO order = orders.find(bucket, id, true);
        if (order != null && order.getStatus() == OrderStatus.PENDING_PAYMENT
                && System.currentTimeMillis() >= order.getExpiresAtMs()) {
            close(order, OrderStatus.EXPIRED);
        }
    }

    private void close(OrderDO order, OrderStatus reason) {
        repository.finish(order, reason);
        OrderRepository.requireOne(stock.release(order.getBucketId(), order.getSaleId(),
                                                 order.getQuantity()), "归还套餐配额");
    }
}
