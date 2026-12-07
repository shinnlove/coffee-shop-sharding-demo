package com.example.coffee.domain.model;

/** 沿用 Coffee Shop 的明细快照。商品名称、原价与数量在下单时确定，查单无需回查菜单。 */
public final class OrderLine {

    private final String itemId;
    private final String name;
    private final long unitPriceMinor;
    private final int quantity;
    private final long lineTotalMinor;

    public OrderLine(String itemId, String name, long unitPriceMinor, int quantity, long lineTotalMinor) {
        this.itemId = itemId;
        this.name = name;
        this.unitPriceMinor = unitPriceMinor;
        this.quantity = quantity;
        this.lineTotalMinor = lineTotalMinor;
    }

    public String getItemId() { return itemId; }
    public String getName() { return name; }
    public long getUnitPriceMinor() { return unitPriceMinor; }
    public int getQuantity() { return quantity; }
    public long getLineTotalMinor() { return lineTotalMinor; }
}
