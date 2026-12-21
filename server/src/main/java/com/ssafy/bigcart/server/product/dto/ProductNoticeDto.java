package com.ssafy.bigcart.server.product.dto;

/**
 * 상품정보제공 고시 항목 하나. 코스트코 몰 상품 페이지의 표를 그대로 옮긴 값이다.
 *
 * @param name  항목 이름 (예: "원산지", "보관방법 또는 취급방법")
 * @param value 항목 값. 여러 줄이면 \n 으로 나뉜다
 */
public record ProductNoticeDto(String name, String value) {
}
