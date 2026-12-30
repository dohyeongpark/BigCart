package com.bigcart.server.notification.service;

import com.bigcart.server.notification.domain.NotificationType;
import com.bigcart.server.notification.dto.NotificationResponseDto;
import com.bigcart.server.order.domain.OrderStatus;
import java.util.Collection;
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
     * 만든 지 보관 기간(bigcart.notification.retention-days)이 넘은 알림을 오래된 것부터 limit 건까지 지운다.
     * 새벽 정리 작업이 지운 수가 limit 보다 적어질 때까지 되풀이해 부른다. 부를 때마다 트랜잭션이 따로다.
     *
     * @return 지운 수
     */
    int deleteExpired(int limit);

    /**
     * 알림함에 저장하고, 트랜잭션이 커밋된 뒤 FCM 을 보낸다. 롤백되면 보내지 않는다.
     * FCM 은 발송 대기열을 거쳐 따로 나가고, 밀려서 버려지거나 실패해도 요청은 실패하지 않는다(알림함에는 남는다).
     * 5xx·연결 오류만 한 번 더 보낸다.
     */
    void notify(long userId, NotificationType type, String title, String body, Long orderId);

    /** 주문 상태가 바뀌었음을 고객에게 알린다. 문구는 상태별로 정해져 있다. */
    void notifyOrderStatus(long orderId, OrderStatus status);

    /**
     * 새 주문이 들어왔음을 지금 주문을 맡을 수 있는(회원권 승인이 유효한) 쇼퍼 모두에게 FCM 으로 알린다.
     * 먼저 수락한 한 명만 맡는 주문이라 쇼퍼마다 알림함에 남기지는 않는다.
     */
    void notifyNewOrder(long orderId, String storeName, int itemCount);

    /**
     * 수락·취소로 "새 주문 요청" 목록에서 빠진 주문을 쇼퍼 화면에서도 빼도록 화면 갱신용 FCM 만 보낸다.
     * 제목이 없는 신호라 보통 우선순위로 보낸다(잠든 폰은 깨우지 않는다. 쇼퍼가 홈 화면을 열면 목록을 다시 받는다).
     */
    void refreshAvailableOrders(long orderId);

    /**
     * 알림함에 남기지 않고 화면 갱신용 FCM 만 보낸다(제목이 없어 앱이 알림을 띄우지 않는다).
     * 품목 하나 담을 때마다 알림함이 쌓이지 않게 할 때 쓴다.
     */
    void refreshOrder(long orderId, NotificationType type);

    /**
     * 소분 방이 바뀌었음을 memberIds 의 폰에 화면 갱신용 FCM 으로 알린다. 누구에게 알릴지는 부르는 쪽(방을 바꾼 쪽)이 정한다.
     * 방에 없는 고객은 소분 화면이 보이는 동안 10초마다 다시 받는 것으로 바뀐 목록을 본다.
     * 제목이 없어 앱이 알림을 띄우지 않고, 알림함에도 남기지 않는다. 보통 우선순위로 보내 잠든 폰은 깨우지 않는다.
     */
    void refreshSplitRooms(long roomId, Collection<Long> memberIds);
}
