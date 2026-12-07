package com.example.coffee.domain;

import com.example.coffee.domain.model.OrderLine;
import com.example.coffee.domain.model.Quote;
import java.util.Arrays;

/**
 * Coffee Shop 的 coffee-pastry 活动。沿用原菜单的商品编码、美元最小单位和套餐价。
 * 运营先划出成套的活动配额；卖出一份对应一杯卡布奇诺和一个可颂。
 */
public final class BreakfastOffer {

    private static final long BUNDLE_PRICE_MINOR = 700L;

    private BreakfastOffer() {
    }

    public static Quote quote(int quantity) {
        if (quantity < 1 || quantity > 2) {
            throw SaleException.of(SaleException.Code.INVALID_REQUEST);
        }
        OrderLine coffee = new OrderLine("cappuccino", "Cappuccino", 450L, quantity, 450L * quantity);
        OrderLine pastry = new OrderLine("croissant", "Croissant", 350L, quantity, 350L * quantity);
        long subtotal = coffee.getLineTotalMinor() + pastry.getLineTotalMinor();
        long total = BUNDLE_PRICE_MINOR * quantity;
        return new Quote("USD", Arrays.asList(coffee, pastry), subtotal, subtotal - total, total);
    }
}
