package com.ssafy.bigcart.server.admin.service;

/** 관리자 웹 로그인. users.role = ADMIN 인 계정만 통과한다. */
public interface AdminAuthService {

    /** 이메일·비밀번호가 맞는 관리자면 그 id, 아니면 null. */
    Long login(String email, String password);
}
