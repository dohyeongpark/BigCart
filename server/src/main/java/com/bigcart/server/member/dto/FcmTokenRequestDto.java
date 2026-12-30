package com.bigcart.server.member.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * FCM 토큰 등록 요청. 앱 FcmTokenRequest(token) 와 같다.
 *
 * @param token 255자까지(users.fcm_token 의 길이). 빈칸·제어 문자·한글 같은 ASCII 밖 글자가 있으면 INVALID_INPUT.
 *              FCM 문서는 토큰의 글자와 길이를 정해 두지 않아서, 실제 토큰이 거절되지 않게 보이는 ASCII 글자는 모두 받는다.
 *              이 범위 안의 엉터리 값은 여기서 거르지 못하고, 처음 보낼 때 FCM 이 잘못된 토큰이라고 답하면 지운다
 */
public record FcmTokenRequestDto(
        @NotBlank @Size(max = 255)
        @Pattern(regexp = "[\\x21-\\x7E]*", message = "FCM 토큰에 쓸 수 없는 글자가 있어요.") String token) {
}
