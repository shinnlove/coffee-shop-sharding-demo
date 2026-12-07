package com.example.coffee.domain;

/** 用户归属的库存桶。这里计算业务桶；物理数据源与表名只在 ShardingSphere 配置中决定。 */
public final class SaleBucket {

    public static final int COUNT = 4;

    private SaleBucket() {
    }

    public static int forUser(long userId) {
        if (userId <= 0) {
            throw SaleException.of(SaleException.Code.INVALID_REQUEST);
        }
        return (int) (userId % COUNT);
    }
}
