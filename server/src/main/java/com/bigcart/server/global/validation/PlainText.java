package com.bigcart.server.global.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 다른 사람 화면에 그대로 보이는 한 줄짜리 글자 칸(배송지, 주문 주소, 요청 사항)에 붙인다.
 * 줄바꿈 같은 제어 문자와 보이지 않는 서식 문자(폭 없는 공백, 글자 방향을 바꾸는 문자 등)를 받지 않고,
 * 값이 있으면 보이는 글자가 하나는 있어야 한다. null 과 빈 문자열은 통과한다(필수 여부는 @NotBlank 로 따로 건다).
 * 규칙은 {@link PlainTextValidator#isPlain(String)} 한 곳에 있다.
 */
@Documented
@Constraint(validatedBy = PlainTextValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT, ElementType.TYPE_USE})
@Retention(RetentionPolicy.RUNTIME)
public @interface PlainText {

    String message() default "줄바꿈이나 보이지 않는 글자는 쓸 수 없어요.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
