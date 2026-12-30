package com.bigcart.server.global.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/** {@link PlainText} 의 규칙. Spring 없이 {@link #isPlain(String)} 만 불러 단위 테스트한다. */
public class PlainTextValidator implements ConstraintValidator<PlainText, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        return value == null || value.isEmpty() || isPlain(value);
    }

    /**
     * 제어 문자(줄바꿈·탭 포함), 서식 문자(폭 없는 공백·결합자, 글자 방향을 바꾸는 문자, BOM 등),
     * 줄·문단 구분자, 짝이 없는 서러게이트가 하나라도 있으면 false.
     * 그런 글자가 없어도 보이는 글자(문자·숫자·문장 부호·기호)가 하나도 없으면 false.
     * 공백, 결합 부호, 빈칸으로 보이는 글자(한글 채움 문자 등)는 보이는 글자로 세지 않는다.
     */
    public static boolean isPlain(String value) {
        boolean visible = false;
        for (int i = 0; i < value.length(); ) {
            int codePoint = value.codePointAt(i);
            i += Character.charCount(codePoint);
            switch (Character.getType(codePoint)) {
                case Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR,
                     Character.PARAGRAPH_SEPARATOR, Character.SURROGATE -> {
                    return false;
                }
                case Character.SPACE_SEPARATOR, Character.NON_SPACING_MARK, Character.ENCLOSING_MARK,
                     Character.COMBINING_SPACING_MARK, Character.UNASSIGNED, Character.PRIVATE_USE -> {
                    // 있어도 되지만 보이는 글자로 세지 않는다.
                }
                default -> visible |= !isBlankLooking(codePoint);
            }
        }
        return visible;
    }

    /** 문자·기호로 분류되지만 화면에는 빈칸으로 보이는 글자. 여러 줄용 규칙(PlainMultilineTextValidator)도 같이 쓴다. */
    static boolean isBlankLooking(int codePoint) {
        return codePoint == 0x115F      // 한글 초성 채움
                || codePoint == 0x1160  // 한글 중성 채움
                || codePoint == 0x3164  // 한글 채움 문자
                || codePoint == 0xFFA0  // 반각 한글 채움 문자
                || codePoint == 0x2800; // 점자 빈칸
    }
}
