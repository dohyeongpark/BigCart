package com.bigcart.server.member.domain;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;

/** 회원 이름(실명). 가입과 내 정보 수정이 같은 규칙을 쓴다. 길이(50자)는 요청 DTO 의 @Size 가 본다. */
public final class MemberName {

    private MemberName() {
    }

    /**
     * 앞뒤 공백을 뺀 이름(아이디 찾기·비밀번호 재설정이 입력을 trim 해서 비교하므로 같은 방식으로 뺀다).
     * 탈퇴한 회원 자리에 쓰는 이름({@link WithdrawnMember#NAME})이면 INVALID_INPUT.
     */
    public static String parse(String value) {
        String name = value.trim();
        if (WithdrawnMember.NAME.equals(name)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "쓸 수 없는 이름이에요.");
        }
        return name;
    }
}
