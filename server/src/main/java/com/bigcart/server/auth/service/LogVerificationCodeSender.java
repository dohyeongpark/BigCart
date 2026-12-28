package com.bigcart.server.auth.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 메일 대신 서버 로그에 인증번호를 남긴다. SMTP 계정(spring.mail.username)이 없고
 * bigcart.auth.log-verification-code=true 인 로컬에서만 쓴다. 로그를 볼 수 있으면 남의 비밀번호를 바꿀 수 있으므로 운영에서는 켜지 않는다.
 */
public class LogVerificationCodeSender implements VerificationCodeSender {

    private static final Logger log = LoggerFactory.getLogger(LogVerificationCodeSender.class);

    @Override
    public void send(String email, String code) {
        log.info("메일 계정이 없어 인증번호를 로그로 남김: {} → {}", email, code);
    }
}
