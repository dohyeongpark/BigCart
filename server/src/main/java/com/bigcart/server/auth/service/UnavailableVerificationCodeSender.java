package com.bigcart.server.auth.service;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * SMTP 계정(spring.mail.username)이 없을 때 쓴다. 인증번호를 보내지도 로그에 남기지도 않고 오류로 답해서,
 * 앱이 메일이 간 줄 알고 기다리지 않게 한다. 서버의 다른 기능은 그대로 돈다.
 */
public class UnavailableVerificationCodeSender implements VerificationCodeSender {

    private static final Logger log = LoggerFactory.getLogger(UnavailableVerificationCodeSender.class);

    @Override
    public void send(String email, String code) {
        log.warn("메일 계정이 없어 비밀번호 재설정 인증번호를 보내지 못했어요. MAIL_USERNAME·MAIL_PASSWORD 를 넣어 주세요.");
        throw new BusinessException(ErrorCode.INTERNAL_ERROR);
    }
}
