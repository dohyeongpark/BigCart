package com.ssafy.bigcart.server.shopper.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.Map;

/**
 * 영수증 요약(A03). OCR 과 주문 대조는 기기가 하고, 서버는 이 숫자를 검증 없이 기록만 한다.
 * 요청 한 번이 그 주문의 영수증 요약 전체다.
 *
 * @param matchedCount    기기가 주문과 일치로 본 품목 수
 * @param recognizedTotal 영수증 합계 줄의 금액. 합계 줄을 못 읽었으면 null
 * @param itemPrices      orderItemId → 영수증에 찍힌 그 품목 줄 금액(단가×수량, 할인 줄 제외). 못 읽은 품목은 빠진다
 */
public record ReceiptSummaryRequestDto(
        @NotNull @Min(0) Integer matchedCount,
        @Min(0) Integer recognizedTotal,
        @Schema(description = "키는 주문 상세 items[].orderItemId, 담은(PICKED) 품목만")
        Map<Long, @NotNull @Min(0) Integer> itemPrices) {

    public ReceiptSummaryRequestDto {
        itemPrices = itemPrices == null ? Map.of() : itemPrices;
    }
}
