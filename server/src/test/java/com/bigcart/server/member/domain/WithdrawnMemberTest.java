package com.bigcart.server.member.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import org.junit.jupiter.api.Test;

/** 탈퇴한 회원 자리에 남기는 값과, 그 이름을 다른 회원이 쓰지 못하게 하는 규칙. */
class WithdrawnMemberTest {

    @Test
    void 탈퇴한_회원의_이름은_가리지_않고_그대로_보여_준다() {
        assertThat(NameMasker.displayName(null, WithdrawnMember.NAME)).isEqualTo("탈퇴한 회원");
        // 다른 이름은 전처럼 첫 글자만 남긴다
        assertThat(NameMasker.displayName(null, "정하늘")).isEqualTo("정○○");
        assertThat(NameMasker.displayName("장보기왕", "정하늘")).isEqualTo("장보기왕");
    }

    @Test
    void 가입과_내_정보_수정에서는_탈퇴한_회원이라는_이름을_쓸_수_없다() {
        assertThatThrownBy(() -> MemberName.parse(" 탈퇴한 회원 "))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_INPUT);

        assertThat(MemberName.parse("  김민지 ")).isEqualTo("김민지");
    }

    @Test
    void 탈퇴한_회원의_이메일_자리_값은_회원마다_다르고_이메일_모양이_아니라_가입에_쓸_수_없다() {
        assertThat(WithdrawnMember.emailOf(12)).isNotEqualTo(WithdrawnMember.emailOf(13)).doesNotContain("@");
    }

    @Test
    void 탈퇴한_회원의_비밀번호_자리_값은_BCrypt_해시_모양이_아니다() {
        assertThat(WithdrawnMember.PASSWORD_HASH).doesNotStartWith("$2");
    }
}
