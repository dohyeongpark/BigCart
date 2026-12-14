package com.ssafy.bigcart.server.member.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** FCM 토큰 등록 요청. 앱 FcmTokenRequest(token) 와 같다. */
public record FcmTokenRequestDto(@NotBlank @Size(max = 255) String token) {
}
