package com.ssafy.bigcart.server.notification.service;

import com.ssafy.bigcart.server.notification.domain.NotificationType;
import com.ssafy.bigcart.server.notification.dto.NotificationResponseDto;
import com.ssafy.bigcart.server.order.domain.OrderStatus;
import java.util.List;

public interface NotificationService {

    /** 내 알림함(최신순). */
    List<NotificationResponseDto> getMyNotifications(long userId);

    /** 내 알림 하나를 지운다. 없거나 남의 알림이면 둘을 나누지 않고 NOT_FOUND. */
    void deleteMine(long userId, long notificationId);

    /** 내 안 읽은 알림을 모두 읽음으로 바꾼다. 앱이 알림함을 열 때 부른다. 여러 번 불러도 결과가 같다. */
    void markAllRead(long userId);

    /**
     * 알림함에 저장하고, 트랜잭션이 커밋된 뒤 FCM 을 보낸다.
     * 롤백되면 보내지 않는다. FCM 실패는 1회 재시도하고 로그만 남긴다(요청은 실패시키지 않는다).
     */
    void notify(long userId, NotificationType type, String title, String body, Long orderId);

    /** 주문 상태가 바뀌었음을 고객에게 알린다. 문구는 상태별로 정해져 있다. */
    void notifyOrderStatus(long orderId, OrderStatus status);

    /**
     * 알림함에 남기지 않고 화면 갱신용 FCM 만 보낸다(제목이 없어 앱이 알림을 띄우지 않는다).
     * 품목 하나 담을 때마다 알림함이 쌓이지 않게 할 때 쓴다.
     */
    void refreshOrder(long orderId, NotificationType type);
}
