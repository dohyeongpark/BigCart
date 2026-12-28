package com.bigcart.server.auth.config;

import com.bigcart.server.auth.service.LogVerificationCodeSender;
import com.bigcart.server.auth.service.MailVerificationCodeSender;
import com.bigcart.server.auth.service.UnavailableVerificationCodeSender;
import com.bigcart.server.auth.service.VerificationCodeSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * 메일 계정(spring.mail.username)이 있으면 Gmail SMTP 로 인증번호를 보낸다.
 * 없으면 인증번호를 보내지 않고 오류로 답한다. 인증번호는 비밀번호를 바꿀 수 있는 값이라 운영 로그에 남기지 않는다.
 * 로컬처럼 bigcart.auth.log-verification-code=true 로 켠 곳에서만 메일 대신 서버 로그에 남긴다.
 */
@Configuration
public class VerificationCodeSenderConfig {

    private static final Logger log = LoggerFactory.getLogger(VerificationCodeSenderConfig.class);

    @Bean
    VerificationCodeSender verificationCodeSender(
            @Value("${spring.mail.username:}") String username,
            @Value("${bigcart.auth.log-verification-code:false}") boolean logVerificationCode,
            JavaMailSender mailSender) {
        if (!username.isBlank()) {
            return new MailVerificationCodeSender(mailSender, username);
        }
        if (logVerificationCode) {
            log.warn("spring.mail.username 이 비어 있어 인증번호를 메일 대신 서버 로그에 남깁니다. 로컬에서만 써야 해요.");
            return new LogVerificationCodeSender();
        }
        log.warn("spring.mail.username 이 비어 있어 비밀번호 재설정 인증번호를 보낼 수 없어요. 인증번호 요청은 오류로 답합니다.");
        return new UnavailableVerificationCodeSender();
    }
}
