package com.ssafy.bigcart.server.auth.dto;

import com.ssafy.bigcart.server.global.auth.Role;

/**
 * 로그인 결과. 앱은 role 로 홈을 나누고, 쇼퍼의 approved 가 false 면 "인증 대기 중" 화면을 보여준다.
 * approved 는 로그인한 시점에 유효한 회원권 승인이 있는지다. 제출 전·심사 중·반려·만료면 false, 고객은 항상 true 다.
 */
public record LoginResponseDto(String accessToken, Role role, boolean approved) {
}
