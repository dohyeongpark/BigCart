package com.ssafy.bigcart.server.auth.service;

/** 비밀번호 재설정 인증번호를 회원 이메일로 보낸다. 어느 구현을 쓸지는 auth/config 의 VerificationCodeSenderConfig 가 정한다. */
public interface VerificationCodeSender {

    void send(String email, String code);
}
