package com.bigcart.server.notification.fcm;

/**
 * FCM 발송 실패. 다시 보낼지, 토큰을 지울지는 {@link Kind} 로 나눈다.
 * 메시지에는 HTTP 상태와 FCM 오류 코드만 넣는다. FCM 이 돌려준 설명에는 보낸 값이 섞여 있을 수 있어 로그에 남기지 않는다.
 */
public class FcmSendException extends RuntimeException {

    public enum Kind {
        /** 5xx 와 연결 오류. 잠시 뒤 한 번 더 보낸다. */
        RETRYABLE,
        /** 4xx. 다시 보내도 같은 답이라 보내지 않는다. */
        REJECTED,
        /** FCM 이 이 토큰은 더는 쓸 수 없다고 답했다. 다시 보내지 않고 저장된 토큰을 지운다. */
        TOKEN_GONE
    }

    private final Kind kind;

    public FcmSendException(Kind kind, String summary) {
        super(summary);
        this.kind = kind;
    }

    public FcmSendException(Kind kind, String summary, Throwable cause) {
        super(summary, cause);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
