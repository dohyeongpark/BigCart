package com.bigcart.server.auth.dto;

import com.bigcart.server.global.auth.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 회원가입 요청. 비밀번호 8자 이상은 앱 가입 화면과 같은 규칙이다.
 * TODO: 앱 SignupRequest 에 아직 role 이 없다. 앱이 보내기 전까지는 생략하면 고객(CUSTOMER)으로 가입한다.
 * TODO: 앱 SignupRequest 에 아직 nickname 이 없다. 생략하면 닉네임 없이 가입하고 후기에는 가린 이름이 보인다.
 */
public record SignupRequestDto(
        @NotBlank @Email @Size(max = 100) String email,
        @NotBlank @Size(min = 8, max = 64) String password,
        @NotBlank @Size(max = 50) String name,
        @NotBlank @Size(max = 20)
        @Pattern(regexp = "^01[0-9][- ]?[0-9]{3,4}[- ]?[0-9]{4}$", message = "휴대폰 번호를 숫자 10~11자리로 입력해 주세요.")
        @Schema(description = "휴대폰 번호 10~11자리. 010-1234-5678 처럼 하이픈이나 빈칸으로 끊어 써도 된다")
        String phone,
        @Schema(description = "CUSTOMER 또는 SHOPPER. 생략하면 CUSTOMER") Role role,
        @Schema(description = "선택. 앞뒤 공백을 뺀 2~20자, 비속어가 없고 다른 회원과 겹치면 안 된다. 생략하거나 비우면 닉네임 없음")
        String nickname) {
}
