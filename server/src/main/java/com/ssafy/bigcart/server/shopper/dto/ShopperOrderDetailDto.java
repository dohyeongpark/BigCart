package com.ssafy.bigcart.server.shopper.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 쇼퍼 주문 상세. 상세 조회와 모든 쇼퍼 동작 API 가 바뀐 주문을 이 모양으로 돌려준다.
 * 앱 core/network/dto/ShopperDto.kt 의 ShopperOrderDetailDto 와 같은 모양이다.
 *
 * @param receiveType 항상 "DELIVERY". 픽업 수령은 없어졌다. TODO: 앱에서 수령 방식 필드를 지우면 함께 제거
 * @param lockerName  항상 null(보관함 없음). TODO: 앱에서 필드를 지우면 함께 제거
 * @param requestNote 고객 요청 사항(orders.request_note)
 * @param arrivedAt   장보기 시작(SHOPPING) 시각. 상태 이력에서 읽는다.
 * @param itemsAmount 주문 당시 상품 금액(orders.item_amount)
 * @param paidAmount  결제 완료 후 최종 결제 금액(orders.final_amount). 결제 전에는 null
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
        LocalDateTime createdAt) {
}
