package com.ssafy.bigcart.server.shopper.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 쇼퍼 주문 상세. 상세 조회와 모든 쇼퍼 동작 API 가 바뀐 주문을 이 모양으로 돌려준다.
 * 앱 core/network/dto/ShopperDto.kt 의 ShopperOrderDetailDto 와 같은 모양이다.
 *
 * @param customerName 고객 표시 이름. 닉네임, 없으면 가린 실명("김○○"). 쇼퍼에게 실명은 보내지 않는다.
 * @param receiveType 항상 "DELIVERY". 픽업 수령은 없어졌다. TODO: 앱에서 수령 방식 필드를 지우면 함께 제거
 * @param lockerName  항상 null(보관함 없음). TODO: 앱에서 필드를 지우면 함께 제거
 * @param requestNote 고객 요청 사항(orders.request_note)
 * @param arrivedAt   장보기 시작(SHOPPING) 시각. 상태 이력에서 읽는다.
 * @param itemsAmount 주문 당시 상품 금액(orders.item_amount)
 * @param paidAmount  결제 완료 후 최종 결제 금액(orders.final_amount). 결제 전에는 null
 * @param receiptImageUrl   잘라낸 영수증 사진 경로(분쟁 대비 증빙). 안 올렸으면 null
 * @param receiptMatchCount 폰이 대조한 일치 품목 수(서버는 검증하지 않고 기록만). 없으면 null
 * @param receiptTotal      폰이 인식한 영수증 합계(서버는 검증하지 않고 기록만). 없으면 null
 * @param storeLatitude     매장 위도. 앱이 매장 길 찾기·도착 알림에 쓴다. 도착 판정은 서버가 /arrive 에서 한다.
 * @param storeLongitude    매장 경도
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
        String receiptImageUrl,
        Integer receiptMatchCount,
        Integer receiptTotal,
        double storeLatitude,
        double storeLongitude) {
}
