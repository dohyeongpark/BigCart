package com.bigcart.server.notification.domain;

/** 푸시를 보내지 않고 버린 사유. */
public enum PushDropReason {

    /** 대기열에 자리가 없었다. 신호는 대기열이 절반 넘게 찼을 때부터 여기에 든다. */
    QUEUE_FULL("대기열 참"),
    /** 대기열에서 너무 오래 기다렸다. */
    WAITED_TOO_LONG("오래 기다림"),
    /** 서버가 내려가는 중이라 보내지 못했다. */
    SHUTTING_DOWN("서버 종료");

    private final String label;

    PushDropReason(String label) {
        this.label = label;
    }

    /** 로그에 쓰는 이름. */
    public String label() {
        return label;
    }
}
