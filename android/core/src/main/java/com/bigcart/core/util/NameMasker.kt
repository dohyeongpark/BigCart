package com.bigcart.core.util

/**
 * 화면에 고객·쇼퍼 이름을 표시할 때 첫 글자만 남기고 가린다(기획서 표기 "박○○님").
 * "박도형" → "박○○", "홍길" → "홍○", "남궁민수" → "남○○○", "A" → "○"
 */
object NameMasker {
    private const val MASK = '○'

    fun mask(name: String?): String {
        val n = name?.trim().orEmpty()
        return when (n.length) {
            0 -> ""
            1 -> MASK.toString()
            else -> n.first() + MASK.toString().repeat(n.length - 1)
        }
    }
}
