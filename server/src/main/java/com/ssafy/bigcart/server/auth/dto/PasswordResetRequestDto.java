package com.ssafy.bigcart.server.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 새 비밀번호 변경. 비밀번호 길이 규칙은 회원가입(SignupRequestDto)과 같다. */
public record PasswordResetRequestDto(
        @NotBlank String resetToken,
        @NotBlank @Size(min = 8, max = 64) String newPassword) {
}
