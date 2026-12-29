package com.bigcart.server.member.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import java.text.Normalizer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** 닉네임에서 화면을 깨뜨리는 글자를 막는 규칙. 글자는 눈에 보이지 않는 것이 많아 코드로 적는다. */
class NicknameCharacterRuleTest {

    static Stream<Arguments> 쓸_수_없는_글자() {
        return Stream.of(
                Arguments.of("폭 없는 빈칸 U+200B", "장보\u200B기왕"),
                Arguments.of("폭 없는 이음 금지 U+200C", "장보\u200C기왕"),
                Arguments.of("이모지 밖의 폭 없는 이음 U+200D", "장보\u200D기왕"),
                Arguments.of("낱말 이음 U+2060", "장보\u2060기왕"),
                Arguments.of("BOM U+FEFF", "장보\uFEFF기왕"),
                Arguments.of("소프트 하이픈 U+00AD", "장보\u00AD기왕"),
                Arguments.of("줄바꿈", "장보\n기왕"),
                Arguments.of("캐리지 리턴", "장보\r기왕"),
                Arguments.of("탭", "장보\t기왕"),
                Arguments.of("NUL", "장보\u0000기왕"),
                Arguments.of("지우기 U+007F", "장보\u007F기왕"),
                Arguments.of("C1 제어 문자 U+0085", "장보\u0085기왕"),
                Arguments.of("줄 나눔 U+2028", "장보\u2028기왕"),
                Arguments.of("문단 나눔 U+2029", "장보\u2029기왕"),
                Arguments.of("오른쪽에서 왼쪽으로 덮어쓰기 U+202E", "장보\u202E기왕"),
                Arguments.of("방향 끼워 넣기 U+202B", "장보\u202B기왕"),
                Arguments.of("방향 격리 U+2067", "장보\u2067기왕"),
                Arguments.of("왼쪽에서 오른쪽 표시 U+200E", "장보\u200E기왕"),
                Arguments.of("아랍 문자 방향 표시 U+061C", "장보\u061C기왕"),
                Arguments.of("줄바꿈 없는 빈칸 U+00A0", "장보\u00A0기왕"),
                Arguments.of("전각 빈칸 U+3000", "장보\u3000기왕"),
                Arguments.of("가는 빈칸 U+2009", "장보\u2009기왕"),
                Arguments.of("한글 채움 문자 U+3164", "장보\u3164기왕"),
                Arguments.of("한글 초성 채움 U+115F", "장보\u115F기왕"),
                Arguments.of("반각 한글 채움 U+FFA0", "장보\uFFA0기왕"),
                Arguments.of("점자 빈칸 U+2800", "장보\u2800기왕"),
                Arguments.of("결합 문자 이음표 U+034F", "장보\u034F기왕"),
                Arguments.of("변형 선택자 U+FE00", "장보\uFE00기왕"),
                Arguments.of("이모지가 아닌 글자 뒤의 U+FE0F", "장보\uFE0F기왕"),
                Arguments.of("태그 문자 U+E0041", "장보" + Character.toString(0xE0041) + "기왕"),
                Arguments.of("짝 없는 서러게이트", "장보\uD83D기왕"),
                Arguments.of("글자로 쓰지 않는 코드 U+FFFF", "장보\uFFFF기왕"),
                Arguments.of("맨 앞의 결합 문자", "\u0301장보기왕"),
                // b 는 악센트와 합친 글자가 따로 없어 정규화해도 결합 문자 수가 그대로다
                Arguments.of("한 글자에 결합 문자를 " + (NicknameCharacters.MAX_STACKED_MARKS + 1) + "개 쌓음",
                        "장b" + "\u0301".repeat(NicknameCharacters.MAX_STACKED_MARKS + 1) + "보기"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("쓸_수_없는_글자")
    void 화면을_깨뜨리는_글자가_있으면_INVALID_INPUT이다(String what, String nickname) {
        assertThatThrownBy(() -> Nickname.parse(nickname))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(e.getMessage()).contains("쓸 수 없는 글자");
                });
    }

    static Stream<Arguments> 보이지_않는_닉네임() {
        return Stream.of(
                Arguments.of("한글 채움 문자만", "\u3164\u3164\u3164"),
                Arguments.of("폭 없는 빈칸만", "\u200B\u200B"),
                Arguments.of("점자 빈칸만", "\u2800\u2800"),
                Arguments.of("채움 문자 사이에 빈칸", "\u3164 \u3164"),
                Arguments.of("결합 문자만", "\u0301\u0302"),
                Arguments.of("이모지를 잇고 꾸미는 글자만", "\u200D\uFE0F"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("보이지_않는_닉네임")
    void 보이는_글자가_하나도_없으면_INVALID_INPUT이다(String what, String nickname) {
        assertThatThrownBy(() -> Nickname.parse(nickname))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(e.getMessage()).contains("보이는 글자");
                });
    }

    static Stream<Arguments> 쓸_수_있는_닉네임() {
        return Stream.of(
                Arguments.of("한글", "장보기왕"),
                Arguments.of("한글 자음만", "ㅋㅋㅋ"),
                Arguments.of("영문·숫자·빈칸", "Big Cart 2"),
                Arguments.of("기호", "코스트코_러버★"),
                Arguments.of("악센트가 붙은 글자", "\u00E9clair"),
                Arguments.of("일본어", "\u8CB7\u3044\u7269\u30E6\u30FC\u30B6\u30FC"),
                Arguments.of("태국어(모음·성조 부호가 글자에 붙는다)", "\u0E2A\u0E27\u0E31\u0E2A\u0E14\u0E35"),
                Arguments.of("결합 문자 " + NicknameCharacters.MAX_STACKED_MARKS + "개까지",
                        "장b" + "\u0301".repeat(NicknameCharacters.MAX_STACKED_MARKS) + "보기"),
                Arguments.of("이모지", "장보기\uD83D\uDE00"),
                Arguments.of("하트(U+2764 U+FE0F)", "하트\u2764\uFE0F"),
                Arguments.of("가족 이모지(U+200D 로 이은 것)", "가족\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"),
                Arguments.of("무지개 깃발(U+FE0F U+200D)", "깃발\uD83C\uDFF3\uFE0F\u200D\uD83C\uDF08"),
                Arguments.of("피부색을 고른 이모지에 이은 것", "우주\uD83D\uDC69\uD83C\uDFFD\u200D\uD83D\uDE80"),
                Arguments.of("키캡 숫자(1 U+FE0F U+20E3)", "일번1\uFE0F\u20E3"),
                Arguments.of("국기", "한국\uD83C\uDDF0\uD83C\uDDF7"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("쓸_수_있는_닉네임")
    void 평범한_글자와_이모지는_그대로_쓸_수_있다(String what, String nickname) {
        assertThat(Nickname.parse(nickname)).isEqualTo(nickname);
    }

    @Test
    void 자모가_나뉘어_온_한글은_합쳐서_저장하고_합친_길이로_센다() {
        String composed = "장보기왕".repeat(5);
        String decomposed = Normalizer.normalize(composed, Normalizer.Form.NFD);
        assertThat(decomposed.length()).as("나뉜 글자는 20자를 넘는다").isGreaterThan(Nickname.MAX_LENGTH);

        assertThat(Nickname.parse(decomposed)).isEqualTo(composed);
    }

    @Test
    void 앞뒤의_빈칸과_줄바꿈은_빼고_가운데_빈칸_하나는_받는다() {
        assertThat(Nickname.parse("  장보기 왕\n")).isEqualTo("장보기 왕");
    }

    @Test
    void 가입할_때_보이지_않는_글자뿐인_닉네임은_닉네임_없음으로_넘어가지_않고_거절된다() {
        assertThatThrownBy(() -> Nickname.parseOptional("\u3164\u3164"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_INPUT);
        // 빈칸뿐이면 전처럼 닉네임 없이 가입한다
        assertThat(Nickname.parseOptional("   ")).isNull();
    }
}
