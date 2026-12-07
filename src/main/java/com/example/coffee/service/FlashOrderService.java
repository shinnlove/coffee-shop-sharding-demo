package com.example.coffee.service;

import com.example.coffee.api.OrderView;
import com.example.coffee.dao.OrderRepository;
import com.example.coffee.dao.mapper.OrderMapper;
import com.example.coffee.dao.mapper.ReceiptMapper;
import com.example.coffee.dao.mapper.StockMapper;
import com.example.coffee.dao.model.OrderDO;
import com.example.coffee.dao.model.ReceiptDO;
import com.example.coffee.domain.BreakfastOffer;
import com.example.coffee.domain.OrderStatus;
import com.example.coffee.domain.SaleBucket;
import com.example.coffee.domain.SaleException;
import com.example.coffee.domain.model.OrderLine;
import com.example.coffee.domain.model.Quote;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 早餐套餐的抢购与查询。订单及配额都以购买人归属桶为路由输入。 */
@Service
public class FlashOrderService {

    private final OrderMapper orders;
    private final StockMapper stock;
    private final ReceiptMapper receipts;
    private final OrderRepository repository;
    private final long holdMillis;

    public FlashOrderService(OrderMapper orders, StockMapper stock, ReceiptMapper receipts,
                             OrderRepository repository, @Value("${coffee.hold-seconds}") long holdSeconds) {
        if (holdSeconds < 1 || holdSeconds > 86400) {
            throw new IllegalArgumentException("coffee.hold-seconds 需要在 1 到 86400 秒之间");
        }
        this.orders = orders;
        this.stock = stock;
        this.receipts = receipts;
        this.repository = repository;
        this.holdMillis = holdSeconds * 1000L;
    }

    /**
     * 接受一笔抢购。先用 (桶、场次、用户) 占住本人的订单，再触碰该桶的公用库存行。
     *
     * <p>买家重试时，MySQL 的唯一键把请求引向已提交的订单。我们比较创建键和购买份数，
     * 只有赢得占单的线程能扣库存。库存不足会连同刚插入的订单一并回滚。</p>
     *
     * <p>锁的持有期到 Spring 提交事务为止。四类 Mapper 使用相同的逻辑数据源；
     * 一笔写业务的所有 SQL 都带同一个 bucket_id，因此只有一个物理连接参与提交。</p>
     */
    @Transactional
    public Creation create(long sale, long user, String key, int quantity) {
        int bucket = SaleBucket.forUser(user);
        Quote quote = BreakfastOffer.quote(quantity);
        OrderDO attempt = OrderDO.pending(bucket, sale, user, key, quantity, quote,
                                          System.currentTimeMillis() + holdMillis);

        // 占单后按唯一业务键读回。不同驱动参数会改变 upsert 的影响行数，故用订单号识别赢家。
        orders.claim(attempt);
        OrderDO accepted = orders.lockBuyerOrder(bucket, sale, user);
        if (accepted == null) {
            throw new IllegalStateException("占单后未找到该顾客的订单");
        }
        if (!attempt.getOrderId().equals(accepted.getOrderId())) {
            if (!key.equals(accepted.getRequestKey())) {
                throw SaleException.of(SaleException.Code.ALREADY_ORDERED);
            }
            if (quantity != accepted.getQuantity()) {
                throw SaleException.of(SaleException.Code.KEY_REUSED);
            }
            // 即使旧单后来已付款，重放仍返回原始金额、明细与初始状态。
            return new Creation(new OrderView(accepted, OrderStatus.PENDING_PAYMENT,
                                               orders.lines(bucket, accepted.getOrderId())), true);
        }

        // 一条带余额条件的 UPDATE 同时判断并占用名额；零行时区分未投放和本桶售罄。
        if (stock.reserve(bucket, sale, quantity) != 1) {
            throw SaleException.of(stock.available(bucket, sale) == null
                    ? SaleException.Code.SALE_NOT_FOUND : SaleException.Code.SOLD_OUT);
        }
        for (OrderLine line : quote.getLines()) {
            OrderRepository.requireOne(orders.insertLine(accepted, line), "写入套餐商品明细");
        }
        return new Creation(new OrderView(accepted, OrderStatus.PENDING_PAYMENT, quote.getLines()), false);
    }

    @Transactional(readOnly = true)
    public OrderView get(long user, String id) {
        int bucket = SaleBucket.forUser(user);
        OrderDO order = repository.owned(bucket, id, user, false);
        return new OrderView(order, order.getStatus(), orders.lines(bucket, id));
    }

    @Transactional(readOnly = true)
    public ReceiptDO receipt(long user, String id) {
        int bucket = SaleBucket.forUser(user);
        OrderDO order = repository.owned(bucket, id, user, false);
        if (order.getStatus() != OrderStatus.PAID) {
            throw SaleException.of(SaleException.Code.NOT_PAID);
        }
        ReceiptDO receipt = receipts.find(bucket, id);
        if (receipt == null) {
            throw new IllegalStateException("已付款订单缺少小票");
        }
        return receipt;
    }

    public static final class Creation {
        public final OrderView order;
        public final boolean replayed;

        private Creation(OrderView order, boolean replayed) {
            this.order = order;
            this.replayed = replayed;
        }
    }
}
