package com.ssafy.bigcart.server.auth.dto;

/** 새 비밀번호 변경에만 쓰는 일회용 토큰(10분). */
public record PasswordResetVerifyResponseDto(String resetToken) {
}
