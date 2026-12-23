package com.ssafy.bigcart.server.shopper.dto;

/**
 * @param delivering 배송 중인 주문이 있다. false 면 앱은 위치 보내기를 멈춘다
 */
public record ShopperLocationResponseDto(boolean delivering) {
}
