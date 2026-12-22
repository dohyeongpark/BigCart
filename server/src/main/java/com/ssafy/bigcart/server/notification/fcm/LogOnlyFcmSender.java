package com.ssafy.bigcart.server.notification.fcm;

import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 서비스 계정 키가 없을 때(로컬·테스트) 쓰는 발송기. 보내지 않고 로그만 남긴다. */
public class LogOnlyFcmSender implements FcmSender {

    private static final Logger log = LoggerFactory.getLogger(LogOnlyFcmSender.class);

    @Override
    public void send(String deviceToken, Map<String, String> data) {
        log.info("FCM 키가 없어 발송을 건너뜀: {}", data);
    }

    @Override
    public void sendSilent(String deviceToken, Map<String, String> data) {
        log.info("FCM 키가 없어 화면 갱신 신호 발송을 건너뜀: {}", data);
    }
}
