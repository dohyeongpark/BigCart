package com.bigcart.core.util

/**
 * 다른 사람 화면과 알림에 그대로 보이는 한 줄짜리 글자 칸의 규칙. 서버 global.validation.PlainTextValidator 와 같은 규칙이다.
 * 어기면 서버가 400 INVALID_INPUT 으로 거절하는데 어느 칸 때문인지는 알려 주지 못해서, 화면이 보내기 전에 먼저 보고 안내한다.
 */
object PlainTextRule {

    /** 글자 종류로는 보이는 글자지만 화면에는 빈칸으로 나오는 글자(한글 채움 문자, 점자 빈칸). */
    private val BLANK_LOOKING = setOf(0x115F, 0x1160, 0x2800, 0x3164, 0xFFA0)

    /**
     * 빈 값은 통과한다(필수인지는 화면이 따로 본다).
     * 제어 문자(줄바꿈·탭), 보이지 않는 서식 문자(폭 없는 공백, 글자 방향을 바꾸는 문자), 줄·문단 구분자, 짝 없는 서러게이트가
     * 하나라도 있으면 false. 그런 글자가 없어도 보이는 글자가 하나도 없으면 false.
     */
    fun isPlain(text: String): Boolean {
        if (text.isEmpty()) return true
        var visible = false
        var i = 0
        while (i < text.length) {
            val codePoint = text.codePointAt(i)
            i += Character.charCount(codePoint)
            when (Character.getType(codePoint).toByte()) {
                Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR,
                Character.PARAGRAPH_SEPARATOR, Character.SURROGATE -> return false
                Character.SPACE_SEPARATOR, Character.NON_SPACING_MARK, Character.ENCLOSING_MARK,
                Character.COMBINING_SPACING_MARK, Character.UNASSIGNED, Character.PRIVATE_USE -> Unit // 있어도 되지만 보이는 글자로 세지 않는다.
                else -> if (codePoint !in BLANK_LOOKING) visible = true
            }
        }
        return visible
    }
}
