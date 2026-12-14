package com.ssafy.bigcart.server.auth.dto;

import com.ssafy.bigcart.server.global.auth.Role;

/**
 * 로그인 결과. 앱은 role 로 홈을 나누고, 쇼퍼의 approved 가 false 면 "인증 대기 중" 화면을 보여준다.
 * 고객은 approved 가 항상 true 다.
 */
public record LoginResponseDto(String accessToken, Role role, boolean approved) {
}
