package com.example.coffee.dao.mapper;

import com.example.coffee.dao.model.OrderDO;
import com.example.coffee.domain.OrderStatus;
import com.example.coffee.domain.model.OrderLine;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 订单主表和明细共用路由。每个方法的 bucket 参数都要进入实际 SQL 的分片条件。 */
public interface OrderMapper {

    int claim(OrderDO order);

    OrderDO lockBuyerOrder(@Param("bucket") int bucket, @Param("sale") long sale, @Param("user") long user);

    OrderDO find(@Param("bucket") int bucket, @Param("id") String id, @Param("lock") boolean lock);

    int insertLine(@Param("order") OrderDO order, @Param("line") OrderLine line);

    List<OrderLine> lines(@Param("bucket") int bucket, @Param("id") String id);

    int finish(@Param("bucket") int bucket, @Param("id") String id, @Param("status") OrderStatus status);

    List<String> due(@Param("bucket") int bucket, @Param("now") long now);

    /** 教学用全活动计数。省略桶条件后，四张物理订单表各做一次 COUNT。 */
    long countBySale(@Param("sale") long sale);
}
