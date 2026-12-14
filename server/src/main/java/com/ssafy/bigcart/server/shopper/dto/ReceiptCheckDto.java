package com.ssafy.bigcart.server.shopper.dto;

import java.util.List;

/**
 * 영수증 대조 결과. 앱 ReceiptCheckDto 와 같은 모양이다.
 *
 * @param recognizedTotal 영수증에서 읽은(입력한) 금액 합계
 * @param orderTotal      담은 품목의 주문 금액 합계(품절 제외)
 * @param missingPart     합계 등이 안 보여 사진이 더 필요하면 true. OCR(SCRUM-36) 전에는 항상 false
 * @param soldOutText     품절 안내 문구. 품절이 없으면 null
 */
public record ReceiptCheckDto(
        List<ReceiptLineDto> lines,
        int matchedCount,
        int recognizedTotal,
        int orderTotal,
        boolean missingPart,
        String soldOutText) {
}
