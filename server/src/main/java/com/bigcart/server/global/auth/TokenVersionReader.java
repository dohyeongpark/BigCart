package com.bigcart.server.global.auth;

/**
 * 회원의 지금 토큰 버전(users.token_version)을 읽는다. 비밀번호를 바꾸면 버전이 올라가고,
 * LoginUserArgumentResolver 는 그보다 낮은 버전으로 발급한 토큰을 받지 않는다.
 * global 이 회원 기능을 직접 부르지 않도록 인터페이스만 여기 두고, 구현은 member 패키지에 있다.
 */
public interface TokenVersionReader {

    /** 회원이 없으면 null. */
    Integer currentTokenVersion(long userId);
}
