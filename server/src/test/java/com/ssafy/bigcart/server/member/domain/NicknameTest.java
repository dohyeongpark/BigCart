package com.ssafy.bigcart.server.member.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class NicknameTest {

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"착한시발이", "시1발", "시 발", "시.발", "ㅅㅂ", "나는ㅂㅅ", "FuCk", "f_u_c_k"})
    void 비속어는_숫자_공백_기호_대소문자로_피해도_막는다(String value) {
        assertThatThrownBy(() -> Nickname.parse(value))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NICKNAME_NOT_ALLOWED);
                    assertThat(e.getMessage()).as("걸린 단어를 알려 주지 않는다").doesNotContain(value);
                });
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"시발점", "새끼손가락", "다시 발견한 맛", "시바견", "장보지마", "push it", "장보기왕 2호"})
    void 비속어와_글자만_겹치는_평범한_말은_쓸_수_있다(String value) {
        assertThat(Nickname.parse(value)).isEqualTo(value);
    }
}
