package com.bigcart.server.admin.service;

/** 관리자 웹 로그인과 관리자 계정 만들기. users.role = ADMIN 인 계정만 로그인된다. */
public interface AdminAuthService {

    /**
     * 이메일·비밀번호가 맞는 관리자면 그 id, 아니면 null.
     * 같은 계정에 같은 접속 주소(clientIp)에서 10분에 5번 넘게 시도하면 TOO_MANY_REQUESTS.
     */
    Long login(String email, String password, String clientIp);

    /**
     * 이 회원이 지금 관리자면 그 토큰 버전(users.token_version), 아니면(없는 회원·다른 역할) null.
     * 관리자 세션이 아직 유효한지 요청마다 확인하는 데 쓴다. 비밀번호를 바꾸면 버전이 올라간다.
     */
    Integer adminTokenVersion(long adminId);

    /**
     * 이 이메일의 회원이 없으면 관리자 계정을 만든다. 이미 있으면 아무것도 바꾸지 않는다(비밀번호도 그대로).
     * 비밀번호가 8자보다 짧거나 72바이트를 넘으면 IllegalStateException.
     */
    void createAdminIfAbsent(String email, String password);
}
