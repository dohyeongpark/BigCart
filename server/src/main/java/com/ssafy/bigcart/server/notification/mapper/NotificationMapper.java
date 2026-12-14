package com.ssafy.bigcart.server.notification.mapper;

import com.ssafy.bigcart.server.notification.dto.NotificationDto;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface NotificationMapper {

    void insert(NotificationDto notification);

    /** 최신순 최대 limit 개. */
    List<NotificationDto> findByUserId(@Param("userId") long userId, @Param("limit") int limit);

    /** 받을 사람의 FCM 토큰. 로그아웃했거나 등록 전이면 null. */
    String findFcmToken(@Param("userId") long userId);

    /** 주문의 고객 id. 주문이 없으면 null. */
    Long findCustomerIdByOrderId(@Param("orderId") long orderId);
}
