package com.example.coffee.api;

import com.example.coffee.dao.mapper.OrderMapper;
import com.example.coffee.dao.model.ReceiptDO;
import com.example.coffee.domain.SaleException;
import com.example.coffee.service.CheckoutService;
import com.example.coffee.service.FlashOrderService;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** 顾客侧 HTTP 入口。演示用 X-User-Id 模拟登录身份，物理库名、表名不接受客户端输入。 */
@RestController
@RequestMapping("/api/v1")
public class FlashSaleController {

    private static final Pattern REQUEST_KEY = Pattern.compile("[A-Za-z0-9._:-]{8,64}");
    private final FlashOrderService ordering;
    private final CheckoutService checkout;
    private final OrderMapper orders;

    public FlashSaleController(FlashOrderService ordering, CheckoutService checkout, OrderMapper orders) {
        this.ordering = ordering;
        this.checkout = checkout;
        this.orders = orders;
    }

    @PostMapping("/flash-sales/{saleId}/orders")
    public ResponseEntity<OrderView> create(@PathVariable long saleId, @RequestHeader("X-User-Id") long user,
            @RequestHeader(value = "Idempotency-Key", required = false) List<String> keys,
            @RequestBody BuyRequest request) {
        if (keys == null || keys.size() != 1 || !REQUEST_KEY.matcher(keys.get(0)).matches()) {
            throw SaleException.of(SaleException.Code.INVALID_KEY);
        }
        if (saleId <= 0 || request.quantity == null) {
            throw SaleException.of(SaleException.Code.INVALID_REQUEST);
        }
        FlashOrderService.Creation result = ordering.create(saleId, user, keys.get(0), request.quantity);
        return ResponseEntity.status(201).header("Idempotency-Replayed", String.valueOf(result.replayed))
                .body(result.order);
    }

    @GetMapping("/orders/{id}")
    public OrderView order(@PathVariable UUID id, @RequestHeader("X-User-Id") long user) {
        return ordering.get(user, id.toString());
    }

    @PostMapping("/orders/{id}/payments/mock")
    public Map<String, CheckoutService.Outcome> pay(@PathVariable UUID id, @RequestHeader("X-User-Id") long user,
                                                     @RequestBody PayRequest request) {
        if (request.outcome == null) {
            throw SaleException.of(SaleException.Code.INVALID_REQUEST);
        }
        CheckoutService.Outcome outcome = checkout.pay(user, id.toString(), request.outcome);
        if (outcome == CheckoutService.Outcome.EXPIRED) {
            // Service 的本地事务已提交。此处才返回 409，超时归还的名额不会随 HTTP 错误回滚。
            throw SaleException.of(SaleException.Code.ORDER_CLOSED);
        }
        return Collections.singletonMap("outcome", outcome);
    }

    @PostMapping("/orders/{id}/cancel")
    public Map<String, CheckoutService.Outcome> cancel(@PathVariable UUID id, @RequestHeader("X-User-Id") long user) {
        return Collections.singletonMap("outcome", checkout.cancel(user, id.toString()));
    }

    @GetMapping("/orders/{id}/receipt")
    public ReceiptDO receipt(@PathVariable UUID id, @RequestHeader("X-User-Id") long user) {
        return ordering.receipt(user, id.toString());
    }

    /** 课堂观察入口。只按活动查询，实际 SQL 会分发到四张物理表，再合并 COUNT。 */
    @GetMapping("/flash-sales/{saleId}/summary")
    public Map<String, Long> summary(@PathVariable long saleId) {
        if (saleId <= 0) {
            throw SaleException.of(SaleException.Code.INVALID_REQUEST);
        }
        return Collections.singletonMap("orders", orders.countBySale(saleId));
    }

    public static final class BuyRequest {
        public Integer quantity;
    }

    public static final class PayRequest {
        public CheckoutService.PaymentIntent outcome;
    }
}
