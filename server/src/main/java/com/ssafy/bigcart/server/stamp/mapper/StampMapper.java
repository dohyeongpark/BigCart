package com.ssafy.bigcart.server.stamp.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface StampMapper {

    /** 고객의 누적 Stamp 수(users.stamp_count). 회원이 없으면 null. */
    Integer selectStampCount(@Param("userId") long userId);

    /** 주문 한 건의 적립 기록. 같은 주문을 또 넣으면 order_id UNIQUE 위반이다. */
    void insertHistory(@Param("userId") long userId, @Param("orderId") long orderId);

    void incrementStampCount(@Param("userId") long userId);
}
