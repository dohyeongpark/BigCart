package com.ssafy.bigcart.server.member.domain;

import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;

/**
 * 닉네임 규칙: 앞뒤 공백을 뺀 2~20자이고 비속어가 없어야 한다. 다른 회원과 겹치면 안 된다(users.uk_users_nickname).
 * 가입, 닉네임 변경, 닉네임 확인이 모두 이 규칙을 쓴다.
 */
public final class Nickname {

    public static final int MIN_LENGTH = 2;
    /** users.nickname VARCHAR(20) 과 같다. */
    public static final int MAX_LENGTH = 20;

    private Nickname() {
    }

    /** 가입 요청의 닉네임. 없거나 공백뿐이면 null(닉네임 없이 가입), 그 밖에는 {@link #parse(String)} 과 같다. */
    public static String parseOptional(String value) {
        return value == null || value.isBlank() ? null : parse(value);
    }

    /** 앞뒤 공백을 뺀 닉네임. 비었거나 2~20자가 아니면 INVALID_INPUT, 비속어가 있으면 NICKNAME_NOT_ALLOWED. */
    public static String parse(String value) {
        String nickname = value == null ? "" : value.strip();
        if (nickname.length() < MIN_LENGTH || nickname.length() > MAX_LENGTH) {
            throw new BusinessException(ErrorCode.INVALID_INPUT,
                    "닉네임은 " + MIN_LENGTH + "~" + MAX_LENGTH + "자로 입력해 주세요.");
        }
        if (Profanity.isIn(nickname)) {
            throw new BusinessException(ErrorCode.NICKNAME_NOT_ALLOWED);
        }
        return nickname;
    }
}
