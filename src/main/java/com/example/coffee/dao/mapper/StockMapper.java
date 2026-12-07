package com.example.coffee.dao.mapper;

import org.apache.ibatis.annotations.Param;

/** 每场活动预分四行库存；条件更新由主键锁串行裁决同一桶的最后一份套餐。 */
public interface StockMapper {

    Integer available(@Param("bucket") int bucket, @Param("sale") long sale);

    int reserve(@Param("bucket") int bucket, @Param("sale") long sale, @Param("quantity") int quantity);

    int release(@Param("bucket") int bucket, @Param("sale") long sale, @Param("quantity") int quantity);
}
