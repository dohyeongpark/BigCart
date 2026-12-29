package com.bigcart.server.notification.service;

import com.bigcart.server.notification.domain.NotificationType;
import com.bigcart.server.notification.dto.NotificationResponseDto;
import com.bigcart.server.order.domain.OrderStatus;
import java.util.List;

public interface NotificationService {

    /** 내 알림함(최신순). */
    List<NotificationResponseDto> getMyNotifications(long userId);

    /** 내 알림 하나를 지운다. 없거나 남의 알림이면 둘을 나누지 않고 NOT_FOUND. */
    void deleteMine(long userId, long notificationId);

    /** 내 안 읽은 알림을 모두 읽음으로 바꾼다. 앱이 알림함을 열 때 부른다. 여러 번 불러도 결과가 같다. */
    void markAllRead(long userId);

    /** 탈퇴 처리가 부른다. 이 회원의 알림함을 비운다. */
    void deleteAllOnWithdrawal(long userId);

    /**
     * 알림함에 저장하고, 트랜잭션이 커밋된 뒤 FCM 을 보낸다.
     * 롤백되면 보내지 않는다. FCM 실패는 1회 재시도하고 로그만 남긴다(요청은 실패시키지 않는다).
     */
    void notify(long userId, NotificationType type, String title, String body, Long orderId);

    /** 주문 상태가 바뀌었음을 고객에게 알린다. 문구는 상태별로 정해져 있다. */
    void notifyOrderStatus(long orderId, OrderStatus status);

    /**
     * 새 주문이 들어왔음을 지금 주문을 맡을 수 있는(회원권 승인이 유효한) 쇼퍼 모두에게 FCM 으로 알린다.
     * 먼저 수락한 한 명만 맡는 주문이라 쇼퍼마다 알림함에 남기지는 않는다.
     */
    void notifyNewOrder(long orderId, String storeName, int itemCount);

    /** 수락·취소로 "새 주문 요청" 목록에서 빠진 주문을 쇼퍼 화면에서도 빼도록 화면 갱신용 FCM 만 보낸다. */
    void refreshAvailableOrders(long orderId);

    /**
     * 알림함에 남기지 않고 화면 갱신용 FCM 만 보낸다(제목이 없어 앱이 알림을 띄우지 않는다).
     * 품목 하나 담을 때마다 알림함이 쌓이지 않게 할 때 쓴다.
     */
    void refreshOrder(long orderId, NotificationType type);

    /**
     * 소분 방이 바뀌었음을 모든 고객의 폰에 화면 갱신용 FCM 으로 알린다.
     * 방 목록과 방 상세는 어느 고객에게나 같은 방을 보여 줘서 참여자만 골라 보내지 않는다.
     * 제목이 없어 앱이 알림을 띄우지 않고, 알림함에도 남기지 않는다. 보통 우선순위로 보내 잠든 폰은 깨우지 않는다.
     */
    void refreshSplitRooms(long roomId);
}
