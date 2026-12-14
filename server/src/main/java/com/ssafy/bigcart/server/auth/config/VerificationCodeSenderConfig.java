package com.ssafy.bigcart.server.auth.config;

import com.ssafy.bigcart.server.auth.service.LogVerificationCodeSender;
import com.ssafy.bigcart.server.auth.service.MailVerificationCodeSender;
import com.ssafy.bigcart.server.auth.service.VerificationCodeSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

/** 메일 계정(spring.mail.username)이 있으면 Gmail SMTP 로, 없으면 로그만 남기는 발송기로 인증번호를 보낸다. */
@Configuration
public class VerificationCodeSenderConfig {

    private static final Logger log = LoggerFactory.getLogger(VerificationCodeSenderConfig.class);

    @Bean
    VerificationCodeSender verificationCodeSender(@Value("${spring.mail.username:}") String username,
                                                  JavaMailSender mailSender) {
        if (username.isBlank()) {
            log.warn("spring.mail.username 이 비어 있어 인증번호를 메일 대신 서버 로그에 남깁니다.");
            return new LogVerificationCodeSender();
        }
        return new MailVerificationCodeSender(mailSender, username);
    }
}
