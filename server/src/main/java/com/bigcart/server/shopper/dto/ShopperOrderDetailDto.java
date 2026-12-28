package com.bigcart.server.shopper.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * 쇼퍼 주문 상세. 상세 조회와 모든 쇼퍼 동작 API 가 바뀐 주문을 이 모양으로 돌려준다.
 * 앱 core/network/dto/ShopperDto.kt 의 ShopperOrderDetailDto 와 같은 모양이다.
 *
 * @param customerName 고객 표시 이름. 닉네임, 없으면 가린 실명("김○○"). 쇼퍼에게 실명은 보내지 않는다.
 * @param customerPhone 고객 전화번호. 담당 쇼퍼가 맡아 일하는 동안(ASSIGNED~DELIVERING)에만 준다.
 *                      수락 전과 배달 완료·취소 뒤에는 null
 * @param address     배송지 주소. 전화번호를 주지 않을 때는 동(도로명 주소는 길 이름)까지만 준다
 * @param receiveType 항상 "DELIVERY". 픽업 수령은 없어졌다. TODO: 앱에서 수령 방식 필드를 지우면 함께 제거
 * @param lockerName  항상 null(보관함 없음). TODO: 앱에서 필드를 지우면 함께 제거
 * @param requestNote 고객 요청 사항(orders.request_note). 전화번호를 주지 않을 때는 null
 * @param arrivedAt   장보기 시작(SHOPPING) 시각. 상태 이력에서 읽는다.
 * @param items       장 볼 상품. 소분 주문이면 방 전체에서 살 묶음(수량 1, 가격은 묶음 가격)이라 이 사람이 고르지 않은 상품도 있다
 * @param itemsAmount 주문 당시 상품 금액(orders.item_amount). 소분 주문이면 방의 묶음 가격 합
 * @param refundAmount 품절로 뺀 금액. 소분 주문이면 품절된 묶음 가격 합
 * @param paidAmount  결제 완료 후 최종 결제 금액(orders.final_amount). 소분 주문이면 산 묶음 가격 합. 결제 전에는 null
 * @param receiptMatchCount 기기가 주문과 일치로 본 품목 수(서버는 검증하지 않고 기록만). 영수증 요약을 안 보냈으면 null
 * @param receiptTotal      기기가 읽은 영수증 합계(서버는 검증하지 않고 기록만). 없으면 null
 * @param storeLatitude     매장 위도. 앱이 매장 길 찾기·도착 알림에 쓴다. 도착 판정은 서버가 /arrive 에서 한다.
 * @param storeLongitude    매장 경도
 * @param deliveryDate      배송 날짜. 고르지 않은 일반 주문은 null
 * @param deliveryTime      희망 배송 시간. 예: "14:00". 소분 주문과 고르지 않은 일반 주문은 null
 * @param splitRoom         소분 방. 일반 주문은 null
 */
public record ShopperOrderDetailDto(
        long id,
        String storeName,
        String status,
        String receiveType,
        String customerName,
        String customerPhone,
        String address,
        String lockerName,
        String lockerAddress,
        String requestNote,
        LocalDateTime arrivedAt,
        List<ShopperOrderItemDto> items,
        int itemsAmount,
        int refundAmount,
        Integer paidAmount,
        LocalDateTime paidAt,
        LocalDateTime completedAt,
        LocalDateTime createdAt,
        Integer receiptMatchCount,
        Integer receiptTotal,
        double storeLatitude,
        double storeLongitude,
        LocalDate deliveryDate,
        @JsonFormat(pattern = "HH:mm") LocalTime deliveryTime,
        ShopperSplitRoomDto splitRoom) {
}
