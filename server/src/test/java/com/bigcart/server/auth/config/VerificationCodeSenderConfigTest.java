package com.bigcart.server.auth.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.bigcart.server.auth.service.LogVerificationCodeSender;
import com.bigcart.server.auth.service.MailVerificationCodeSender;
import com.bigcart.server.auth.service.UnavailableVerificationCodeSender;
import com.bigcart.server.auth.service.VerificationCodeSender;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

class VerificationCodeSenderConfigTest {

    JavaMailSender mailSender = mock(JavaMailSender.class);
    VerificationCodeSenderConfig config = new VerificationCodeSenderConfig();

    @Test
    void 메일_계정이_있으면_메일로_보낸다() {
        VerificationCodeSender sender = config.verificationCodeSender("bigcart@example.com", false, mailSender);

        assertThat(sender).isInstanceOf(MailVerificationCodeSender.class);
        sender.send("minji@bigcart.test", "123456");
        verify(mailSender).send(any(SimpleMailMessage.class));
    }

    @Test
    void 메일_계정이_있으면_로그_설정을_켜도_메일로_보낸다() {
        assertThat(config.verificationCodeSender("bigcart@example.com", true, mailSender))
                .isInstanceOf(MailVerificationCodeSender.class);
    }

    @Test
    void 메일_계정이_없으면_보내지도_로그에_남기지도_않고_INTERNAL_ERROR_로_답한다() {
        VerificationCodeSender sender = config.verificationCodeSender(" ", false, mailSender);

        assertThat(sender).isInstanceOf(UnavailableVerificationCodeSender.class);
        assertThatThrownBy(() -> sender.send("minji@bigcart.test", "123456"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INTERNAL_ERROR);
        verifyNoInteractions(mailSender);
    }

    @Test
    void 메일_계정이_없고_로그_설정을_켠_로컬에서만_로그에_남긴다() {
        VerificationCodeSender sender = config.verificationCodeSender("", true, mailSender);

        assertThat(sender).isInstanceOf(LogVerificationCodeSender.class);
        assertThatCode(() -> sender.send("minji@bigcart.test", "123456")).doesNotThrowAnyException();
        verifyNoInteractions(mailSender);
    }
}
