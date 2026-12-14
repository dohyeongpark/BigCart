package com.ssafy.bigcart.server.order.domain;

/** 수령 방식. orders.receive_type 값과 이름이 같다. */
public enum ReceiveType {
    /** 문 앞 배송 (매장에서 직선 delivery_radius_km 이내만) */
    DELIVERY,
    /** 픽업존 보관함 */
    PICKUP
}
