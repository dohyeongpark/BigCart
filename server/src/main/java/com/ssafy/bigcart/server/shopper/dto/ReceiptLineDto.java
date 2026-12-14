package com.ssafy.bigcart.server.shopper.dto;

/**
 * 영수증 대조 한 줄(담은 품목만).
 *
 * @param recognizedAmount 영수증에서 읽은(입력한) 금액. 아직 없으면 0
 * @param orderAmount      주문 금액(단가 × 수량)
 */
public record ReceiptLineDto(
        long orderItemId,
        String name,
        int recognizedAmount,
        int orderAmount,
        boolean matched) {
}
