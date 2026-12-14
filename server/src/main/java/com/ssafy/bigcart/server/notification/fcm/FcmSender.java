package com.ssafy.bigcart.server.notification.fcm;

import java.util.Map;

/** 기기 하나에 FCM 데이터 메시지를 보낸다. 실패하면 예외를 던진다. */
public interface FcmSender {

    void send(String deviceToken, Map<String, String> data);
}
