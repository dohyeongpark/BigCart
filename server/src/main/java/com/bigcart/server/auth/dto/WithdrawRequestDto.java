package com.bigcart.server.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** 회원 탈퇴 요청. 로그인해 있어도 지금 쓰는 비밀번호를 다시 받는다. */
public record WithdrawRequestDto(@NotBlank String password) {
}
