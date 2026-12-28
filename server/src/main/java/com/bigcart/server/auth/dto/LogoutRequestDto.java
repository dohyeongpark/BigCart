package com.bigcart.server.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/** 로그아웃 요청. 본문은 생략할 수 있다(본문을 보내지 않는 옛 앱은 저장된 FCM 토큰을 그냥 지운다). */
public record LogoutRequestDto(
        @Schema(description = "이 기기의 FCM 토큰. 서버에 저장된 토큰과 같을 때만 지워서, 다른 기기에서 받는 푸시는 끊지 않는다. "
                + "푸시 토큰이 없는 기기는 생략하고, 그러면 아무것도 지우지 않는다")
        @Size(max = 255) String fcmToken) {
}
