package com.bigcart.server.notification.domain;

/**
 * 알림 종류. 이름은 notification.type 의 CHECK 값과 같다.
 * fcmType 은 앱 FcmType(ORDER_STATUS_CHANGED, ITEM_STATUS_CHANGED, NOTICE) 으로 보내는 값이다.
 */
public enum NotificationType {
    STATUS_CHANGED("ORDER_STATUS_CHANGED"),
    ITEM_PICKED("ITEM_STATUS_CHANGED"),
    ITEM_SOLD_OUT("ITEM_STATUS_CHANGED"),
    AUTO_CANCELED("ORDER_STATUS_CHANGED"),
    STORE_ARRIVED("ORDER_STATUS_CHANGED"),
    MEMBERSHIP_RESULT("NOTICE"),
    /** 관리자가 신고된 후기를 지웠을 때 작성자에게 보낸다. */
    REVIEW_REMOVED("NOTICE");

    private final String fcmType;

    NotificationType(String fcmType) {
        this.fcmType = fcmType;
    }

    public String fcmType() {
        return fcmType;
    }
}
