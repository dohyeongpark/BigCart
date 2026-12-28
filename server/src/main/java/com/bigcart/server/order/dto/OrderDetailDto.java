package com.bigcart.server.order.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * 고객 주문 상세. 앱 OrderDetailDto 와 같은 모양에 deliveryDate·deliveryTime·splitRoom 을 더 준다
 * (앱은 모르는 필드를 무시한다).
 *
 * @param receiveType    항상 "DELIVERY". 픽업 수령은 없어졌다. TODO: 앱에서 필드를 지우면 제거
 * @param shopperName    담당 쇼퍼의 표시 이름(닉네임, 없으면 가린 실명 "이○○"). 실명은 주지 않는다. 배정 전이면 null
 * @param shopperPhone   담당 쇼퍼 전화번호. 쇼퍼가 맡아 일하는 동안(ASSIGNED~DELIVERING)에만 주고 그 밖의 상태는 null
 * @param serviceFee     대행 수수료 (orders.fee)
 * @param totalAmount    지금 기준 결제 금액 = 승인 금액 − 환불액. 결제 완료 뒤에는 최종 결제 금액과 같다
 * @param lockerName     항상 null (보관함 없음). TODO: 앱에서 필드를 지우면 제거
 * @param approvedAmount 주문 때 모의 승인한 결제 예정 금액
 * @param history        상태 이력. 오래된 것부터
 * @param deliveryDate   배송 날짜. 날짜 없이 주문했으면 null
 * @param deliveryTime   희망 배송 시간. 예: "14:00". 소분 주문이거나 날짜 없이 주문했으면 null
 * @param splitRoom      소분 주문이면 그 방, 일반 주문은 null
 * @param delivery       배송 중(DELIVERING)일 때의 배달 현황. 그 밖의 상태는 null
 */
public record OrderDetailDto(
        long id,
        String storeName,
        String status,
        String receiveType,
        String shopperName,
        String shopperPhone,
        List<OrderItemDto> items,
        int itemsAmount,
        int serviceFee,
        int deliveryFee,
        int refundAmount,
        int totalAmount,
        String address,
        String lockerName,
        LocalDateTime createdAt,
        String requestNote,
        int approvedAmount,
        List<OrderStatusHistoryDto> history,
        LocalDate deliveryDate,
        @JsonFormat(pattern = "HH:mm") LocalTime deliveryTime,
        OrderSplitRoomDto splitRoom,
        OrderDeliveryDto delivery) {
}
