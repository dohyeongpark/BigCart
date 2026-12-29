package com.bigcart.server.member.domain;

/**
 * 닉네임에 쓸 수 없는 글자를 찾는다. 닉네임은 후기 목록, 주문 화면, 쇼퍼 화면처럼 남의 화면에 그대로 나가므로
 * 화면을 깨뜨리는 글자만 막는다: 보이지 않는 글자, 제어 문자와 줄바꿈, 글자 방향을 바꾸는 문자, 위아래 줄을 덮도록 쌓은 결합 문자.
 * 모양이 비슷한 다른 문자와 사칭 단어는 여기서 보지 않는다.
 * NFC 로 정규화한 글자를 넘겨야 한다({@link Nickname#parse} 가 그렇게 부른다).
 */
final class NicknameCharacters {

    /**
     * 한 글자 뒤에 이어 붙일 수 있는 결합 문자(위아래에 겹쳐 그리는 것) 수. 넘으면 글자가 줄 밖으로 자라 위아래 줄을 덮는다.
     * 태국어 모음+성조(2개), 히브리어 모음 부호(3개)처럼 실제 표기에 쓰는 만큼은 받는다.
     * TODO: 3 은 정해지지 않은 기본값이다. 정해지면 이 값만 바꾼다.
     */
    static final int MAX_STACKED_MARKS = 3;

    private static final int SPACE = 0x20;
    private static final int ZERO_WIDTH_JOINER = 0x200D;
    private static final int EMOJI_VARIATION_SELECTOR = 0xFE0F;

    private NicknameCharacters() {
    }

    /** 쓸 수 없는 글자가 하나라도 있는지. */
    static boolean hasBlocked(String nickname) {
        int previous = -1;
        int stackedMarks = 0;
        for (int i = 0; i < nickname.length(); ) {
            int codePoint = nickname.codePointAt(i);
            i += Character.charCount(codePoint);
            int next = i < nickname.length() ? nickname.codePointAt(i) : -1;
            if (isBlocked(codePoint, previous, next)) {
                return true;
            }
            // 결합 문자는 앞 글자에 붙는다. 맨 앞에 오면 닉네임 앞에 있는 화면의 다른 글자에 붙는다.
            if (previous < 0 && isMark(codePoint)) {
                return true;
            }
            stackedMarks = isStackingMark(codePoint) ? stackedMarks + 1 : 0;
            if (stackedMarks > MAX_STACKED_MARKS) {
                return true;
            }
            previous = codePoint;
        }
        return false;
    }

    /** 눈에 보이는 글자가 하나라도 있는지. 빈칸, 결합 문자, 이모지를 잇거나 꾸미는 글자는 혼자서는 보이지 않는 것으로 센다. */
    static boolean hasVisible(String nickname) {
        return nickname.codePoints().anyMatch(NicknameCharacters::isVisible);
    }

    private static boolean isBlocked(int codePoint, int previous, int next) {
        // 이모지 안에서만 뜻이 있는 두 글자는 그 자리에 있을 때만 받는다(예: 하트 ❤ + U+FE0F, 가족 이모지의 U+200D).
        if (codePoint == EMOJI_VARIATION_SELECTOR) {
            return previous < 0 || !Character.isEmoji(previous);
        }
        if (codePoint == ZERO_WIDTH_JOINER) {
            return !(joinsEmoji(previous) && next >= 0 && Character.isExtendedPictographic(next));
        }
        return switch (Character.getType(codePoint)) {
            // 제어 문자(줄바꿈·탭 포함), 줄·문단 나눔 문자
            case Character.CONTROL, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> true;
            // 폭이 없는 글자, 글자 방향을 바꾸는 문자(U+202A~U+202E, U+2066~U+2069 등), 태그 문자
            case Character.FORMAT -> true;
            // 짝이 없는 서러게이트는 글자가 아니다
            case Character.SURROGATE -> true;
            // 보통 빈칸(U+0020)만 받는다. 줄바꿈 없는 빈칸, 전각 빈칸 같은 것은 빈칸처럼 보이지만 다른 글자다
            case Character.SPACE_SEPARATOR -> codePoint != SPACE;
            default -> isInvisibleOther(codePoint);
        };
    }

    private static boolean joinsEmoji(int previous) {
        return previous >= 0 && (previous == EMOJI_VARIATION_SELECTOR
                || Character.isExtendedPictographic(previous) || Character.isEmojiModifier(previous));
    }

    /**
     * 유니코드 분류는 글자·기호·결합 문자인데 화면에는 아무것도 그려지지 않는 글자.
     * 유니코드가 "기본으로 무시하는 글자"(Default_Ignorable_Code_Point)로 정한 것과 빈 칸으로 그리는 글자다.
     */
    private static boolean isInvisibleOther(int c) {
        return c == 0x034F                      // 결합 문자 이음표
                || c == 0x115F || c == 0x1160   // 한글 자모 채움 문자
                || c == 0x17B4 || c == 0x17B5   // 크메르어의 보이지 않는 모음
                || (c >= 0x180B && c <= 0x180F) // 몽골 문자 변형 선택자
                || c == 0x2065
                || c == 0x2800                  // 점자 빈칸
                || c == 0x3164                  // 한글 채움 문자
                || (c >= 0xFE00 && c <= 0xFE0E) // 변형 선택자(이모지용 U+FE0F 는 위에서 따로 본다)
                || c == 0xFFA0                  // 반각 한글 채움 문자
                || (c >= 0xFFF0 && c <= 0xFFF8)
                || c == 0x1D159                 // 빈 음표 머리
                || (c >= 0xE0000 && c <= 0xE0FFF) // 태그 문자, 변형 선택자 보충
                || (c >= 0xFDD0 && c <= 0xFDEF) || (c & 0xFFFE) == 0xFFFE; // 글자로 쓰지 않기로 한 코드(noncharacter)
    }

    /** 앞 글자의 위아래에 겹쳐 그리는 결합 문자. 옆으로 자리를 차지하는 결합 문자(Mc)는 쌓이지 않아 세지 않는다. */
    private static boolean isStackingMark(int codePoint) {
        int type = Character.getType(codePoint);
        return type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK;
    }

    private static boolean isMark(int codePoint) {
        int type = Character.getType(codePoint);
        return type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK
                || type == Character.COMBINING_SPACING_MARK;
    }

    private static boolean isVisible(int codePoint) {
        if (codePoint == SPACE || codePoint == ZERO_WIDTH_JOINER || codePoint == EMOJI_VARIATION_SELECTOR) {
            return false;
        }
        return !isMark(codePoint) && !isBlocked(codePoint, -1, -1);
    }
}
