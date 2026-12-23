package com.ssafy.bigcart.server.shopper.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * 쇼퍼 주문 목록 한 줄. 앱 core/network/dto/ShopperDto.kt 의 ShopperOrderSummaryDto 와 같은 모양이다.
 *
 * @param customerName 고객 표시 이름. 닉네임, 없으면 가린 실명("김○○"). 쇼퍼에게 실명은 보내지 않는다.
 * @param receiveType  항상 "DELIVERY". TODO: 앱에서 수령 방식 필드를 지우면 함께 제거
 * @param destination  배송지 동네. 동(도로명 주소는 길 이름)까지(예: "대구광역시 북구 복현로")
 * @param storeLatitude  매장 위도. 앱이 매장까지 거리·도착 알림에 쓴다.
 * @param storeLongitude 매장 경도
 * @param deliveryDate   배송 날짜. 고르지 않은 일반 주문은 null
 * @param deliveryTime   희망 배송 시간. 예: "14:00". 소분 주문과 고르지 않은 일반 주문은 null
 * @param splitRoom      소분 방. 일반 주문은 null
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
        double storeLongitude,
        LocalDate deliveryDate,
        @JsonFormat(pattern = "HH:mm") LocalTime deliveryTime,
        ShopperSplitRoomDto splitRoom) {
}
