package com.example.coffee.service;

import com.example.coffee.dao.mapper.OrderMapper;
import com.example.coffee.domain.SaleBucket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 扫描每桶到期索引，每轮每桶最多取 50 笔；每笔关单有独立本地事务。 */
@Component
public class ExpiryScanner {

    private static final Logger LOG = LoggerFactory.getLogger(ExpiryScanner.class);
    private final OrderMapper orders;
    private final CheckoutService checkout;

    public ExpiryScanner(OrderMapper orders, CheckoutService checkout) {
        this.orders = orders;
        this.checkout = checkout;
    }

    @Scheduled(initialDelayString = "${coffee.expiry-scan-ms}", fixedDelayString = "${coffee.expiry-scan-ms}")
    public void scan() {
        for (int bucket = 0; bucket < SaleBucket.COUNT; bucket++) {
            try {
                for (String id : orders.due(bucket, System.currentTimeMillis())) {
                    checkout.expire(bucket, id);
                }
            } catch (RuntimeException ex) {
                LOG.warn("第 {} 桶本轮未完成，到期订单将在后续扫描中重试", bucket, ex);
            }
        }
    }
}
