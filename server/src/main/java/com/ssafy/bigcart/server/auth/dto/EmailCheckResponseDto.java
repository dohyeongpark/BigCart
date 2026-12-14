package com.ssafy.bigcart.server.auth.dto;

/** 이메일 중복 확인 결과. 가입할 수 있으면 true. */
public record EmailCheckResponseDto(boolean available) {
}
