package com.ssafy.bigcart.server.store.dto;

/**
 * 매장 한 곳. JSON 필드 이름은 안드로이드 core 의 StoreDto 와 같다.
 * tel 은 앱 DTO 에 아직 없지만(앱은 모르는 필드를 무시한다) 명세 9장 "위치·전화 포함"이라 같이 준다.
 */
public record StoreDto(
        long id,
        String name,
        String address,
        double latitude,
        double longitude,
        String tel) {
}
