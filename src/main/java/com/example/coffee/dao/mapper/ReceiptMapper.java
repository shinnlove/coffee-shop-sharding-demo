package com.example.coffee.dao.mapper;

import com.example.coffee.dao.model.OrderDO;
import com.example.coffee.dao.model.ReceiptDO;
import org.apache.ibatis.annotations.Param;

/** 小票的唯一键与订单一致；同一笔支付的重试不能产生第二张小票。 */
public interface ReceiptMapper {

    int issue(@Param("order") OrderDO order, @Param("now") long now);

    ReceiptDO find(@Param("bucket") int bucket, @Param("id") String id);
}
