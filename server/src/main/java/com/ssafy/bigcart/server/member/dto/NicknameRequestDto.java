package com.ssafy.bigcart.server.member.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 닉네임 변경 요청. 빈 값을 포함한 검사는 모두 Nickname 이 한다. */
public record NicknameRequestDto(
        @Schema(description = "앞뒤 공백을 뺀 2~20자, 비속어가 없고 다른 회원과 겹치면 안 된다") String nickname) {
}
