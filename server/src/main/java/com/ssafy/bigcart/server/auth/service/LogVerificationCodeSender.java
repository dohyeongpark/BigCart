package com.ssafy.bigcart.server.auth.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** SMTP 계정(spring.mail.username)이 없을 때(로컬·테스트) 쓰는 대체 발송기. 메일 대신 서버 로그에 인증번호를 남긴다. */
public class LogVerificationCodeSender implements VerificationCodeSender {

    private static final Logger log = LoggerFactory.getLogger(LogVerificationCodeSender.class);

    @Override
    public void send(String email, String code) {
        log.info("메일 계정이 없어 인증번호를 로그로 남김: {} → {}", email, code);
    }
}
