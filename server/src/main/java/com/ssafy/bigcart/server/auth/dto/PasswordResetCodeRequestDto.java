package com.ssafy.bigcart.server.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** 비밀번호 재설정 인증번호 요청. 이메일과 이름이 같은 회원에게만 보낸다. */
public record PasswordResetCodeRequestDto(@NotBlank String email, @NotBlank String name) {
}
