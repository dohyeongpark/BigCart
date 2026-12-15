package com.ssafy.bigcart.server.auth.service;

import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

/** Gmail SMTP 로 인증번호 메일을 보낸다. 보내지 못하면 앱이 성공으로 오해하지 않게 오류로 돌려준다. */
public class MailVerificationCodeSender implements VerificationCodeSender {

    private static final Logger log = LoggerFactory.getLogger(MailVerificationCodeSender.class);

    private final JavaMailSender mailSender;
    private final String from;

    public MailVerificationCodeSender(JavaMailSender mailSender, String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    @Override
    public void send(String email, String code) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("[BigCart] 비밀번호 재설정 인증번호");
        message.setText("인증번호: " + code + "\n" + PasswordResetStore.CODE_TTL.toMinutes() + "분 안에 입력해 주세요.");
        try {
            mailSender.send(message);
        } catch (MailException e) {
            log.warn("인증번호 메일을 보내지 못했어요", e);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
    }
}
