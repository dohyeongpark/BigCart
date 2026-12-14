package com.ssafy.bigcart.server.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 아이디(이메일) 찾기 요청. 휴대폰 번호는 하이픈이 있어도 없어도 된다. */
public record FindEmailRequestDto(
        @NotBlank @Size(max = 50) String name,
        @NotBlank @Size(max = 20) String phone) {
}
