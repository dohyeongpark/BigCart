package com.ssafy.bigcart.server.shopper.dto;

import java.time.LocalDateTime;

/**
 * 쇼퍼 주문 목록 한 줄. 앱 core/network/dto/ShopperDto.kt 의 ShopperOrderSummaryDto 와 같은 모양이다.
 *
 * @param customerName 원본 이름. 앱이 NameMasker 로 가린다.
 * @param receiveType  항상 "DELIVERY". TODO: 앱에서 수령 방식 필드를 지우면 함께 제거
 * @param destination  배송지 주소 앞 두 단어(예: "대구광역시 북구")
 * @param storeLatitude  매장 위도. 앱이 매장까지 거리·도착 알림에 쓴다.
 * @param storeLongitude 매장 경도
 */
public record ShopperOrderSummaryDto(
        long id,
        String storeName,
        String status,
        String receiveType,
        String customerName,
        int itemCount,
        LocalDateTime createdAt,
        String destination,
        double storeLatitude,
        double storeLongitude) {
}
