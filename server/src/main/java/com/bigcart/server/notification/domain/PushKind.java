package com.bigcart.server.notification.domain;

/** 푸시의 종류. 발송 대기열이 밀릴 때 무엇부터 버릴지를 정한다({@link PushQueuePolicy}). */
public enum PushKind {

    /** 제목이 있어 앱이 알림으로 띄우는 푸시. */
    ALERT("알림"),
    /** 제목이 없는 화면 갱신 신호. 못 받아도 앱이 화면을 열 때와 10초마다 다시 받는다. */
    SIGNAL("신호");

    private final String label;

    PushKind(String label) {
        this.label = label;
    }

    /** 로그에 쓰는 이름. */
    public String label() {
        return label;
    }
}
