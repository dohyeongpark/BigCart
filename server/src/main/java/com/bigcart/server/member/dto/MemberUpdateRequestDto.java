package com.bigcart.server.member.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 내 정보(이름·휴대폰 번호) 수정 요청. 두 값의 형식 규칙은 가입(auth 의 SignupRequestDto)과 같다.
 * 이메일은 고칠 수 없다(이메일 인증이 없다). 비밀번호는 비밀번호 재설정으로 바꾼다.
 */
public record MemberUpdateRequestDto(
        @NotBlank @Size(max = 50) String name,
        @NotBlank @Size(max = 20)
        @Pattern(regexp = "^01[0-9][- ]?[0-9]{3,4}[- ]?[0-9]{4}$", message = "휴대폰 번호를 숫자 10~11자리로 입력해 주세요.")
        @Schema(description = "휴대폰 번호 10~11자리. 010-1234-5678 처럼 하이픈이나 빈칸으로 끊어 써도 된다")
        String phone) {
}
