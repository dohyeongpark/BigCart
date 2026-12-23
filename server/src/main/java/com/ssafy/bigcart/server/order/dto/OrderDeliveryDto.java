package com.ssafy.bigcart.server.order.dto;

/**
 * 배송 중(DELIVERING)인 주문의 배달 현황. 앱은 매장(0%)에서 내 문 앞(100%)까지의 막대에 그대로 그린다.
 * 쇼퍼의 좌표, 그리고 소분 주문에서 먼저 받는 다른 고객이 누구이고 어디 사는지는 주지 않는다.
 *
 * @param progressPercent        쇼퍼의 위치 0~99
 * @param estimated              쇼퍼 앱이 보낸 위치가 방금 것이 아니라 시간으로 추정했으면 true
 * @param shopperProfileImageUrl 쇼퍼 프로필 사진(/uploads/profile/파일명). 없으면 null
 * @param myProfileImageUrl      내 프로필 사진. 없으면 null
 * @param remainingStopsBeforeMe 쇼퍼가 나보다 먼저 들를 배송지 가운데 아직 배달하지 않은 곳의 수. 일반 주문이거나 내 차례면 0
 */
public record OrderDeliveryDto(
        int progressPercent,
        boolean estimated,
        String shopperProfileImageUrl,
        String myProfileImageUrl,
        int remainingStopsBeforeMe) {
}
