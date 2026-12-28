package com.bigcart.server.global.auth;

/** 검증을 통과한 로그인 토큰의 내용. tokenVersion 은 발급할 때의 users.token_version 이다. */
public record TokenClaims(AuthUser user, int tokenVersion) {
}
