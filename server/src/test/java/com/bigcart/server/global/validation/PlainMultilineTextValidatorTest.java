package com.bigcart.server.global.validation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PlainMultilineTextValidatorTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "국물이 진하고 맛있어요",
            "첫 줄\n둘째 줄",
            "첫 줄\r\n둘째 줄",                 // 윈도우 줄바꿈은 줄바꿈으로 본다
            "문단 하나\n\n문단 둘",
            "양이 많아요 👍 재구매 의사 100%!",
            "Café 라떼로 마시면 좋아요",          // 결합 부호가 붙은 글자
            "잘 모르겠어요 \uD83E\uDD37\u200D\u2640\uFE0F",        // 🤷‍♀️: 그림 글자를 잇는 결합자
            "가족이 다 좋아해요 \uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67",  // 👨‍👩‍👧
            "좋아요 \uD83D\uDC4D\uD83C\uDFFD",                        // 👍🏽: 피부색 꾸밈
            "1\uFE0F\u20E3 번 추천",                                    // 1️⃣: 결합 부호 두 개
    })
    void 평범한_후기는_통과한다(String value) {
        assertThat(PlainMultilineTextValidator.isPlain(value)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "맛있어요\r다음",          // 혼자 있는 \r
            "맛있어요\t최고",          // 탭
            "맛\u0000있어요",          // NUL
            "맛\u001B[31m있어요",      // ESC
            "맛\u0085있어요",          // C1 제어 문자(다음 줄)
            "맛\u200B있어요",          // 폭 없는 공백
            "맛\u200D있어요",          // 한글 사이의 폭 없는 결합자
            "\uD83D\uDC4D\u200D맛",   // 그림 글자 뒤, 글자 앞의 결합자
            "맛\u202E요어있",          // 오른쪽에서 왼쪽으로 덮어쓰기
            "맛\u2066있어요\u2069",    // 방향 격리
            "\uFEFF맛있어요",          // BOM
            "맛\u00AD있어요",          // 소프트 하이픈
            "맛\u2028있어요",          // 줄 구분자
            "맛\u2029있어요",          // 문단 구분자
            "맛\uD83D있어요",          // 짝이 없는 서러게이트
    })
    void 줄바꿈_말고_다른_제어_문자와_서식_문자가_있으면_거절한다(String value) {
        assertThat(PlainMultilineTextValidator.isPlain(value)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            " ",
            "\n\n\n",                  // 줄바꿈만
            "\u3000\n\u3000",          // 전각 공백과 줄바꿈만
            "\u3164\u3164",            // 한글 채움 문자(빈칸으로 보인다)
            "\u115F\u1160\n\u2800",   // 한글 초성·중성 채움, 점자 빈칸
            "\u0301",                  // 결합 부호만
    })
    void 보이는_글자가_하나도_없으면_거절한다(String value) {
        assertThat(PlainMultilineTextValidator.isPlain(value)).isFalse();
    }

    @Test
    void 결합_부호는_한_글자에_세_개까지만_쌓을_수_있다() {
        assertThat(PlainMultilineTextValidator.isPlain("a\u0301\u0302\u0303 맛있어요")).isTrue();
        assertThat(PlainMultilineTextValidator.isPlain("a\u0301\u0302\u0303\u0304 맛있어요")).isFalse();
        // 글자가 바뀌면 다시 센다
        assertThat(PlainMultilineTextValidator.isPlain("a\u0301\u0302\u0303b\u0301\u0302\u0303")).isTrue();
    }

    @Test
    void 제약으로는_null과_빈_문자열을_통과시킨다_필수_여부는_따로_건다() {
        PlainMultilineTextValidator validator = new PlainMultilineTextValidator();
        assertThat(validator.isValid(null, null)).isTrue();
        assertThat(validator.isValid("", null)).isTrue();
        assertThat(validator.isValid("좋아요\n또 살게요", null)).isTrue();
        assertThat(validator.isValid("\n", null)).isFalse();
    }
}
