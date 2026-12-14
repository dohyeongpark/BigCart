package com.ssafy.bigcart.server.shopper.dto;

/** 장보기 시작 요청. 위치를 못 얻으면 앱이 null 로 보내고, 서버는 매장 밖으로 본다. */
public record ArriveRequestDto(Double latitude, Double longitude) {
}
