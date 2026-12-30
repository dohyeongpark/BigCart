package com.bigcart.server.global.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/** {@link PlainMultilineText} 의 규칙. Spring 없이 {@link #isPlain(String)} 만 불러 단위 테스트한다. */
public class PlainMultilineTextValidator implements ConstraintValidator<PlainMultilineText, String> {

    /** 한 글자 위에 겹쳐 쌓을 수 있는 결합 부호 수. 넘으면 글자가 위아래 줄을 덮는다. */
    static final int MAX_STACKED_MARKS = 3;

    private static final int ZERO_WIDTH_JOINER = 0x200D;
    private static final int EMOJI_VARIATION_SELECTOR = 0xFE0F;

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        return value == null || value.isEmpty() || isPlain(value);
    }

    /**
     * {@link PlainTextValidator#isPlain(String)} 과 같은 규칙에서 세 가지만 다르다.
     * <ul>
     *   <li>줄바꿈 \n 과 \r\n 은 받는다. 혼자 있는 \r, 탭, 그 밖의 제어 문자와 줄·문단 구분자(U+2028, U+2029)는 받지 않는다.</li>
     *   <li>그림 글자를 잇는 폭 없는 결합자(U+200D)는 그림 글자 사이에 있을 때만 받는다("🤷‍♀️" 같은 글자가 이것으로 이어져 있다).
     *       그 밖의 서식 문자는 받지 않는다.</li>
     *   <li>결합 부호를 한 글자에 {@value #MAX_STACKED_MARKS}개 넘게 쌓으면 받지 않는다.</li>
     * </ul>
     * 그런 글자가 없어도 보이는 글자(문자·숫자·문장 부호·기호)가 하나도 없으면 false.
     */
    public static boolean isPlain(String value) {
        boolean visible = false;
        int stackedMarks = 0;
        int previous = -1;
        for (int i = 0; i < value.length(); ) {
            int codePoint = value.codePointAt(i);
            int next = i + Character.charCount(codePoint);
            int type = Character.getType(codePoint);
            boolean mark = type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK;
            stackedMarks = mark ? stackedMarks + 1 : 0;
            if (stackedMarks > MAX_STACKED_MARKS) {
                return false;
            }
            switch (type) {
                case Character.CONTROL -> {
                    boolean lineBreak = codePoint == '\n'
                            || (codePoint == '\r' && next < value.length() && value.charAt(next) == '\n');
                    if (!lineBreak) {
                        return false;
                    }
                }
                case Character.FORMAT -> {
                    boolean joinsPictographs = codePoint == ZERO_WIDTH_JOINER
                            && endsPictograph(previous)
                            && next < value.length() && Character.isExtendedPictographic(value.codePointAt(next));
                    if (!joinsPictographs) {
                        return false;
                    }
                }
                case Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR, Character.SURROGATE -> {
                    return false;
                }
                case Character.SPACE_SEPARATOR, Character.NON_SPACING_MARK, Character.ENCLOSING_MARK,
                     Character.COMBINING_SPACING_MARK, Character.UNASSIGNED, Character.PRIVATE_USE -> {
                    // 있어도 되지만 보이는 글자로 세지 않는다.
                }
                default -> visible |= !PlainTextValidator.isBlankLooking(codePoint);
            }
            previous = codePoint;
            i = next;
        }
        return visible;
    }

    /** 결합자 바로 앞에 올 수 있는 글자: 그림 글자, 그림 글자 뒤에 붙는 모양 선택자, 피부색 같은 그림 글자 꾸밈. */
    private static boolean endsPictograph(int codePoint) {
        return codePoint >= 0 && (Character.isExtendedPictographic(codePoint)
                || codePoint == EMOJI_VARIATION_SELECTOR
                || Character.isEmojiModifier(codePoint));
    }
}
