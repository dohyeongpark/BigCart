package com.bigcart.server.notification.fcm;

import com.bigcart.server.notification.domain.PushKind;
import java.util.Map;

/**
 * 기기 하나에 보낼 푸시 한 건.
 *
 * @param userId       받는 회원. FCM 이 토큰이 죽었다고 답하면 이 회원의 토큰을 지운다
 * @param highPriority true 면 잠든 폰도 깨우는 높은 우선순위({@link FcmSender#send}), false 면 보통 우선순위({@link FcmSender#sendSilent})
 */
public record FcmPush(long userId, String token, Map<String, String> data, boolean highPriority) {

    public FcmPush {
        data = Map.copyOf(data);
    }

    /** 제목이 있으면 앱이 알림으로 띄우고, 없으면 화면만 다시 받는다. */
    public PushKind kind() {
        return data.containsKey("title") ? PushKind.ALERT : PushKind.SIGNAL;
    }
}
