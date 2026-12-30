package com.bigcart.server.notification.fcm;

import java.util.Map;

/**
 * 기기 하나에 FCM 데이터 메시지를 보낸다. 실패하면 {@link FcmSendException} 을 던진다.
 * 직접 부르지 않고 {@link FcmDispatcher} 에 맡긴다(대기열, 다시 보내기, 죽은 토큰 지우기).
 */
public interface FcmSender {

    /** 앱이 알림으로 띄우는 메시지. 높은 우선순위로 보내 잠든 폰도 깨운다. */
    void send(String deviceToken, Map<String, String> data);

    /**
     * 알림을 띄우지 않는 화면 갱신 신호. 보통 우선순위로 보내 잠든 폰은 깨우지 않는다.
     * 알림 없는 메시지를 높은 우선순위로 계속 보내면 FCM 이 그 폰의 우선순위를 낮춰(최근 7일 기준) 주문 알림까지 늦어진다.
     */
    void sendSilent(String deviceToken, Map<String, String> data);
}
