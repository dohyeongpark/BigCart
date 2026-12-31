package com.bigcart.server.notification.service;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import com.bigcart.server.membership.service.ApprovedShopperLookup;
import com.bigcart.server.notification.domain.NotificationRetention;
import com.bigcart.server.notification.domain.NotificationType;
import com.bigcart.server.notification.dto.NotificationDto;
import com.bigcart.server.notification.dto.NotificationResponseDto;
import com.bigcart.server.notification.dto.PushDeviceDto;
import com.bigcart.server.notification.fcm.FcmDispatcher;
import com.bigcart.server.notification.fcm.FcmPush;
import com.bigcart.server.notification.mapper.NotificationMapper;
import com.bigcart.server.order.domain.OrderStatus;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@Transactional
public class NotificationServiceImpl implements NotificationService {

    private static final int INBOX_LIMIT = 50;
    /** 소분 방 갱신 신호의 type. 알림함에 저장하지 않아 NotificationType(notification.type 의 값)에 넣지 않는다. */
    private static final String SPLIT_ROOM_CHANGED = "SPLIT_ROOM_CHANGED";

    private final NotificationMapper mapper;
    private final ApprovedShopperLookup approvedShopperLookup;
    /** FCM 은 응답을 늦추지 않게 대기열에 넣기만 한다. 보내기·버리기·다시 보내기는 FcmDispatcher 가 한다. */
    private final FcmDispatcher dispatcher;
    private final Clock clock;
    private final int retentionDays;

    public NotificationServiceImpl(NotificationMapper mapper, ApprovedShopperLookup approvedShopperLookup,
                                   FcmDispatcher dispatcher, Clock clock,
                                   @Value("${bigcart.notification.retention-days:90}") int retentionDays) {
        this.mapper = mapper;
        this.approvedShopperLookup = approvedShopperLookup;
        this.dispatcher = dispatcher;
        this.clock = clock;
        this.retentionDays = retentionDays;
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationResponseDto> getMyNotifications(long userId) {
        return mapper.findByUserId(userId, INBOX_LIMIT).stream().map(NotificationResponseDto::from).toList();
    }

    @Override
    public void deleteMine(long userId, long notificationId) {
        // 남의 알림 id 가 있는지 드러내지 않게 FORBIDDEN 과 나누지 않는다.
        if (mapper.deleteMine(notificationId, userId) == 0) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "알림을 찾을 수 없어요.");
        }
    }

    @Override
    public void markAllRead(long userId) {
        mapper.markAllRead(userId);
    }

    @Override
    public void deleteAllOnWithdrawal(long userId) {
        mapper.deleteAllByUser(userId);
    }

    @Override
    public int deleteExpired(int limit) {
        return mapper.deleteCreatedBefore(
                NotificationRetention.deleteBefore(LocalDateTime.now(clock), retentionDays), limit);
    }

    @Override
    public void notify(long userId, NotificationType type, String title, String body, Long orderId) {
        NotificationDto row = new NotificationDto();
        row.setUserId(userId);
        row.setType(type.name());
        row.setTitle(title);
        row.setBody(body);
        row.setOrderId(orderId);
        mapper.insert(row);

        Map<String, String> data = data(type, orderId);
        data.put("title", title);
        data.put("body", body);
        // 방금 저장한 알림까지 센 수. 앱이 아이콘 숫자로 쓴다.
        data.put("unreadCount", String.valueOf(mapper.countUnread(userId)));
        sendAfterCommit(userId, mapper.findFcmToken(userId), data, true);
    }

    @Override
    public void notifyOrderStatus(long orderId, OrderStatus status) {
        Long customerId = mapper.findCustomerIdByOrderId(orderId);
        if (customerId == null) {
            return;
        }
        String[] message = statusMessage(status);
        notify(customerId, NotificationType.STATUS_CHANGED, message[0], message[1], orderId);
    }

    @Override
    public void refreshOrder(long orderId, NotificationType type) {
        Long customerId = mapper.findCustomerIdByOrderId(orderId);
        if (customerId != null) {
            // TODO: 제목 없는 신호지만 아직 높은 우선순위로 보낸다. 실제 FCM 으로 확인한 뒤 보통 우선순위로 옮길지 정한다.
            sendAfterCommit(customerId, mapper.findFcmToken(customerId), data(type, orderId), true);
        }
    }

    @Override
    public void notifyNewOrder(long orderId, String storeName, int itemCount) {
        Map<String, String> data = data(NotificationType.STATUS_CHANGED, orderId);
        data.put("title", "새 주문이 들어왔어요");
        data.put("body", storeName + " · 상품 " + itemCount + "개 · 먼저 수락한 쇼퍼가 맡아요.");
        sendToAll(approvedShopperLookup.approvedShopperDevices(), data, true);
    }

    @Override
    public void refreshAvailableOrders(long orderId) {
        sendToAll(approvedShopperLookup.approvedShopperDevices(), data(NotificationType.STATUS_CHANGED, orderId),
                false);
    }

    @Override
    public void refreshSplitRooms(long roomId, Collection<Long> memberIds) {
        if (memberIds.isEmpty()) {
            return;
        }
        sendToAll(mapper.findDevices(memberIds),
                Map.of("type", SPLIT_ROOM_CHANGED, "roomId", String.valueOf(roomId)), false);
    }

    private void sendToAll(List<PushDeviceDto> devices, Map<String, String> data, boolean highPriority) {
        for (PushDeviceDto device : devices) {
            sendAfterCommit(device.userId(), device.fcmToken(), data, highPriority);
        }
    }

    /** 상태별 고객 알림 문구 {제목, 본문}. */
    private static String[] statusMessage(OrderStatus status) {
        return switch (status) {
            case PLACED -> new String[]{"주문이 접수됐어요", "쇼퍼를 찾고 있어요. 배정되면 알려 드릴게요."};
            case ASSIGNED -> new String[]{"쇼퍼가 배정됐어요", "쇼퍼가 주문을 수락했어요. 곧 매장으로 가요."};
            case SHOPPING -> new String[]{"장보기를 시작했어요", "쇼퍼가 매장에 도착해 장보기를 시작했어요."};
            case PAID -> new String[]{"계산을 마쳤어요", "쇼퍼가 계산을 마쳤어요. 최종 결제 금액을 확인해 주세요."};
            case DELIVERING -> new String[]{"배송을 시작했어요", "쇼퍼가 문 앞으로 출발했어요."};
            case COMPLETED -> new String[]{"배달이 완료됐어요", "주문하신 상품이 문 앞에 도착했어요."};
            case CANCELED -> new String[]{"주문이 취소됐어요", "요청하신 주문이 취소돼 전액 환불돼요."};
        };
    }

    private static Map<String, String> data(NotificationType type, Long orderId) {
        Map<String, String> data = new HashMap<>();
        data.put("type", type.fcmType());
        if (orderId != null) {
            data.put("orderId", String.valueOf(orderId));
        }
        return data;
    }

    /**
     * 커밋된 뒤에만 발송 대기열에 넣는다. 트랜잭션 밖에서 부르면 바로 넣는다.
     * 넣기만 하고 돌아오므로(기다리지 않는다) 커밋 직후 DB 연결을 쥔 요청 스레드가 FCM 때문에 멈추지 않는다.
     * 받는 회원 번호를 함께 보내, 한 폰에서 계정을 바꿨을 때 앱이 앞 계정의 푸시를 걸러낼 수 있게 한다.
     *
     * @param highPriority 잠든 폰도 깨울지. 알림을 띄우는 푸시만 true 로 보낸다
     */
    private void sendAfterCommit(long userId, String token, Map<String, String> data, boolean highPriority) {
        if (token == null || token.isBlank()) {
            return;
        }
        Map<String, String> message = new HashMap<>(data);
        message.put("userId", String.valueOf(userId));
        FcmPush push = new FcmPush(userId, token, message, highPriority);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatcher.submit(push);
                }
            });
        } else {
            dispatcher.submit(push);
        }
    }
}
