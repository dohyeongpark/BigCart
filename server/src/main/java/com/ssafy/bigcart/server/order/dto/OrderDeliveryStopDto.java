package com.ssafy.bigcart.server.order.dto;

/**
 * 나보다 먼저 받는 고객 한 명.
 *
 * @param name            닉네임, 없으면 가린 실명("정○○")
 * @param profileImageUrl 프로필 사진(/uploads/profile/파일명). 없으면 null
 * @param positionPercent 막대 위의 위치 1~99
 * @param delivered       문 앞 배달을 마쳤다
 */
public record OrderDeliveryStopDto(String name, String profileImageUrl, int positionPercent, boolean delivered) {
}
