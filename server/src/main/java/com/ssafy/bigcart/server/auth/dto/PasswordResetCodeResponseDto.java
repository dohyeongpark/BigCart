package com.ssafy.bigcart.server.auth.dto;

/** 인증번호 유효 시간(초). 앱은 남은 시간 표시에 쓴다. */
public record PasswordResetCodeResponseDto(int expiresInSeconds) {
}
