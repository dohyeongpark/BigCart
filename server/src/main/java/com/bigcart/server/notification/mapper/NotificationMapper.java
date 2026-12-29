package com.bigcart.server.notification.mapper;

import com.bigcart.server.notification.dto.NotificationDto;
import com.bigcart.server.notification.dto.PushDeviceDto;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface NotificationMapper {

    void insert(NotificationDto notification);

    /** 최신순 최대 limit 개. */
    List<NotificationDto> findByUserId(@Param("userId") long userId, @Param("limit") int limit);

    /** 내 알림 하나를 지운다. 지운 행 수를 돌려준다(없거나 남의 알림이면 0). */
    int deleteMine(@Param("id") long id, @Param("userId") long userId);

    /** 내 안 읽은 알림을 모두 지금 읽은 것으로 바꾼다. 이미 읽은 알림의 읽은 시각은 그대로 둔다. */
    void markAllRead(@Param("userId") long userId);

    /** 이 회원의 알림을 모두 지운다(탈퇴). */
    int deleteAllByUser(@Param("userId") long userId);

    /** 내 안 읽은 알림 수. */
    int countUnread(@Param("userId") long userId);

    /** 받을 사람의 FCM 토큰. 로그아웃했거나 등록 전이면 null. */
    String findFcmToken(@Param("userId") long userId);

    /** 모든 고객과 그 FCM 토큰. 토큰이 없는 고객은 뺀다. */
    List<PushDeviceDto> findCustomerDevices();

    /** 주문의 고객 id. 주문이 없으면 null. */
    Long findCustomerIdByOrderId(@Param("orderId") long orderId);
}
