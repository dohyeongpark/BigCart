package com.bigcart.server.member.domain;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import java.text.Normalizer;

/**
 * 닉네임 규칙: 앞뒤 공백을 뺀 2~20자이고, 화면을 깨뜨리는 글자({@link NicknameCharacters})와 비속어가 없어야 한다.
 * 다른 회원과 겹치면 안 된다(users.uk_users_nickname). 가입, 닉네임 변경, 닉네임 확인이 모두 이 규칙을 쓴다.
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

    /**
     * 저장할 닉네임: 자모가 나뉘어 온 한글을 합치고(NFC) 앞뒤 공백을 뺀 값.
     * 비었거나 2~20자가 아니면 INVALID_INPUT, 보이지 않는 글자·제어 문자·줄바꿈·글자 방향을 바꾸는 문자가 있거나
     * 보이는 글자가 하나도 없어도 INVALID_INPUT, 비속어가 있으면 NICKNAME_NOT_ALLOWED.
     */
    public static String parse(String value) {
        String nickname = value == null ? "" : Normalizer.normalize(value, Normalizer.Form.NFC).strip();
        if (nickname.length() < MIN_LENGTH || nickname.length() > MAX_LENGTH) {
            throw new BusinessException(ErrorCode.INVALID_INPUT,
                    "닉네임은 " + MIN_LENGTH + "~" + MAX_LENGTH + "자로 입력해 주세요.");
        }
        // 보이지 않는 글자만으로 만든 닉네임(빈 닉네임처럼 보인다)을 먼저 본다. 그래야 무엇이 틀렸는지 맞는 문구가 나간다.
        if (!NicknameCharacters.hasVisible(nickname)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "닉네임에는 보이는 글자가 하나 이상 있어야 해요.");
        }
        if (NicknameCharacters.hasBlocked(nickname)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "닉네임에 쓸 수 없는 글자가 있어요. 보이지 않는 글자나 줄바꿈은 빼 주세요.");
        }
        if (Profanity.isIn(nickname)) {
            throw new BusinessException(ErrorCode.NICKNAME_NOT_ALLOWED);
        }
        return nickname;
    }
}
