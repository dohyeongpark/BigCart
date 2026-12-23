package com.ssafy.bigcart.server.shopper.dto;

/**
 * 배송 중인 쇼퍼의 지금 위치. 위치를 못 얻었으면 앱이 둘 다 null 로 보내고, 서버는 계속 보낼지만 답한다.
 */
public record ShopperLocationRequestDto(Double latitude, Double longitude) {
}
