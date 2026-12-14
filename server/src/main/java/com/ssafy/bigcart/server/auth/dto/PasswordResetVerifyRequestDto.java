package com.ssafy.bigcart.server.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record PasswordResetVerifyRequestDto(@NotBlank String email, @NotBlank String code) {
}
