package com.ssafy.bigcart.server.order.domain;

/**
 * 문 앞 배송 가능 판정 결과.
 *
 * @param available  배송 가능하면 true
 * @param distanceKm 매장 ↔ 배송지 직선거리 (km)
 * @param radiusKm   매장의 배송 가능 반경 (store.delivery_radius_km)
 * @param reason     배송 불가 사유 (앱에 그대로 표시), 가능하면 null
 */
public record DeliveryAvailability(boolean available, double distanceKm, int radiusKm, String reason) {
}
