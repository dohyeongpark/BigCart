package com.ssafy.bigcart.server.order.dto;

import java.util.List;

/**
 * 배송 중(DELIVERING)인 주문의 배달 현황. 앱은 매장(0%)에서 내 문 앞(100%)까지의 막대에 그대로 그린다.
 * 쇼퍼의 좌표와 다른 고객의 주소는 주지 않는다.
 *
 * @param progressPercent        쇼퍼의 위치 0~99
 * @param estimated              쇼퍼 앱이 보낸 위치가 방금 것이 아니라 시간으로 추정했으면 true
 * @param shopperProfileImageUrl 쇼퍼 프로필 사진(/uploads/profile/파일명). 없으면 null
 * @param myProfileImageUrl      내 프로필 사진. 없으면 null
 * @param stopsBeforeMe          나보다 먼저 받는 고객. 배송 순서대로이고, 일반 주문이거나 내가 첫 번째면 빈 목록
 */
public record OrderDeliveryDto(
        int progressPercent,
        boolean estimated,
        String shopperProfileImageUrl,
        String myProfileImageUrl,
        List<OrderDeliveryStopDto> stopsBeforeMe) {
}
