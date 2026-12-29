package com.bigcart.server.global.validation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PlainTextValidatorTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "대구광역시 북구 복현로 100",
            "101동 302호 (공동현관 #1234*)",
            "Apt. 3-B, 2nd floor",
            "문 앞에 두고 벨 눌러 주세요 🙏",
            "집",
            "Café 1층",          // 결합 부호가 붙은 글자
            "１２３ 번지",         // 전각 숫자
            "가\u3000나",         // 전각 공백은 공백으로 본다
    })
    void 평범한_주소와_요청_글은_통과한다(String value) {
        assertThat(PlainTextValidator.isPlain(value)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "대구 북구\n가상로 1",     // 줄바꿈
            "대구 북구\r\n가상로 1",
            "대구 북구\t가상로 1",     // 탭
            "대구\u0000북구",          // NUL
            "대구\u001B[31m북구",      // ESC
            "대구\u007F북구",          // DEL
            "대구\u0085북구",          // C1 제어 문자(다음 줄)
            "대구\u200B북구",          // 폭 없는 공백
            "대구\u200D북구",          // 폭 없는 결합자
            "대구\u202E구북",          // 오른쪽에서 왼쪽으로 덮어쓰기
            "대구\u2066북구\u2069",    // 방향 격리
            "\uFEFF대구 북구",         // BOM
            "대구\u00AD북구",          // 소프트 하이픈
            "대구\u2028북구",          // 줄 구분자
            "대구\u2029북구",          // 문단 구분자
            "대구\uD83D북구",          // 짝이 없는 서러게이트
    })
    void 제어_문자와_서식_문자가_있으면_거절한다(String value) {
        assertThat(PlainTextValidator.isPlain(value)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            " ",
            "\u3000\u3000",       // 전각 공백만
            "\u00A0",             // 줄바꿈 없는 공백만
            "\u3164",             // 한글 채움 문자(빈칸으로 보인다)
            "\u115F\u1160",       // 한글 초성·중성 채움
            "\uFFA0 \u2800",      // 반각 한글 채움, 점자 빈칸
            "\u0301\u0301",       // 결합 부호만
    })
    void 보이는_글자가_하나도_없으면_거절한다(String value) {
        assertThat(PlainTextValidator.isPlain(value)).isFalse();
    }

    @Test
    void 빈칸으로_보이는_글자가_섞여_있어도_보이는_글자가_있으면_통과한다() {
        assertThat(PlainTextValidator.isPlain("대구\u3164북구")).isTrue();
    }

    @Test
    void 제약으로는_null과_빈_문자열을_통과시킨다_필수_여부는_따로_건다() {
        PlainTextValidator validator = new PlainTextValidator();
        assertThat(validator.isValid(null, null)).isTrue();
        assertThat(validator.isValid("", null)).isTrue();
        assertThat(validator.isValid("101호", null)).isTrue();
        assertThat(validator.isValid(" ", null)).isFalse();
        assertThat(validator.isValid("101호\n", null)).isFalse();
    }
}
