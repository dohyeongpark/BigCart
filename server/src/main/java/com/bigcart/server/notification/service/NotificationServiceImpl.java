package com.bigcart.server.notification.service;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import com.bigcart.server.membership.mapper.MembershipMapper;
import com.bigcart.server.notification.domain.NotificationType;
import com.bigcart.server.notification.dto.NotificationDto;
import com.bigcart.server.notification.dto.NotificationResponseDto;
import com.bigcart.server.notification.dto.PushDeviceDto;
import com.bigcart.server.notification.fcm.FcmConfig;
import com.bigcart.server.notification.fcm.FcmSender;
import com.bigcart.server.notification.mapper.NotificationMapper;
import com.bigcart.server.order.domain.OrderStatus;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@Transactional
public class NotificationServiceImpl implements NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationServiceImpl.class);
    private static final int INBOX_LIMIT = 50;
    /** 소분 방 갱신 신호의 type. 알림함에 저장하지 않아 NotificationType(notification.type 의 값)에 넣지 않는다. */
    private static final String SPLIT_ROOM_CHANGED = "SPLIT_ROOM_CHANGED";

    private final NotificationMapper mapper;
    private final MembershipMapper membershipMapper;
    private final FcmSender fcmSender;
    /** FCM 은 응답을 늦추지 않게 별도 스레드에서 보낸다. */
    private final Executor executor;

    public NotificationServiceImpl(NotificationMapper mapper, MembershipMapper membershipMapper,
                                   FcmSender fcmSender,
                                   @Qualifier(FcmConfig.EXECUTOR) Executor executor) {
        this.mapper = mapper;
        this.membershipMapper = membershipMapper;
        this.fcmSender = fcmSender;
        this.executor = executor;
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
        sendAfterCommit(userId, mapper.findFcmToken(userId), data, fcmSender::send);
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
            sendAfterCommit(customerId, mapper.findFcmToken(customerId), data(type, orderId), fcmSender::send);
        }
    }

    @Override
    public void notifyNewOrder(long orderId, String storeName, int itemCount) {
        Map<String, String> data = data(NotificationType.STATUS_CHANGED, orderId);
        data.put("title", "새 주문이 들어왔어요");
        data.put("body", storeName + " · 상품 " + itemCount + "개 · 먼저 수락한 쇼퍼가 맡아요.");
        sendToAll(membershipMapper.selectApprovedShopperDevices(), data, fcmSender::send);
    }

    @Override
    public void refreshAvailableOrders(long orderId) {
        sendToAll(membershipMapper.selectApprovedShopperDevices(), data(NotificationType.STATUS_CHANGED, orderId),
                fcmSender::send);
    }

    @Override
    public void refreshSplitRooms(long roomId) {
        // 방이 한 번 바뀔 때마다 로그인한 고객 수만큼 FCM 을 보낸다. 계정이 몇 개뿐인 시험 서버라 괜찮다.
        // 고객이 많은 서비스라면 FCM 토픽이나 별도 푸시 채널로 한 번만 보내야 한다.
        sendToAll(mapper.findCustomerDevices(),
                Map.of("type", SPLIT_ROOM_CHANGED, "roomId", String.valueOf(roomId)),
                fcmSender::sendSilent);
    }

    private void sendToAll(List<PushDeviceDto> devices, Map<String, String> data,
                           BiConsumer<String, Map<String, String>> sender) {
        for (PushDeviceDto device : devices) {
            sendAfterCommit(device.userId(), device.fcmToken(), data, sender);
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
     * 커밋된 뒤에만 보낸다. 트랜잭션 밖에서 부르면 바로 보낸다.
     * 받는 회원 번호를 함께 보내, 한 폰에서 계정을 바꿨을 때 앱이 앞 계정의 푸시를 걸러낼 수 있게 한다.
     */
    private void sendAfterCommit(long userId, String token, Map<String, String> data,
                                 BiConsumer<String, Map<String, String>> sender) {
        if (token == null || token.isBlank()) {
            return;
        }
        Map<String, String> message = new HashMap<>(data);
        message.put("userId", String.valueOf(userId));
        Runnable task = () -> executor.execute(() -> sendWithRetry(token, message, sender));
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    /** 명세: FCM 은 실패하면 1회 재시도한다. */
    private void sendWithRetry(String token, Map<String, String> data,
                               BiConsumer<String, Map<String, String>> sender) {
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                sender.accept(token, data);
                return;
            } catch (RuntimeException e) {
                log.warn("FCM 발송 실패({}회째): {}", attempt, e.getMessage());
            }
        }
    }
}
