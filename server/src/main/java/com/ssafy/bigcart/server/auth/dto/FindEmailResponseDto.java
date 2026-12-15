package com.ssafy.bigcart.server.auth.dto;

import java.time.LocalDate;

/** 아이디 찾기 결과. 이메일은 앞 두 글자만 보이게 가린다(예: bi***@gmail.com). joinedAt 은 yyyy-MM-dd. */
public record FindEmailResponseDto(String maskedEmail, LocalDate joinedAt) {
}
