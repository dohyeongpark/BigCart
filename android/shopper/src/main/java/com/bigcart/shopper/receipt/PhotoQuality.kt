package com.bigcart.shopper.receipt

/**
 * OCR 전에(또는 OCR 직후) 사진이 읽을 만한지 본다. 순수 Kotlin.
 * 글자가 너무 작거나 흐린 사진을 카메라로 찍거나 갤러리에서 올리면 바로 "다시 찍어 주세요" 알림을 띄우기 위한 것(2026-12-16 사용자 요구).
 *
 * 기준(ML Kit 한국어 기준, 글자 줄 높이가 16px 이상일 때 잘 읽힌다):
 *  - 글자 조각이 하나도 없으면 [Issue.NO_TEXT]
 *  - 줄 높이 중앙값이 [MIN_LINE_PX] 미만이거나 사진 긴 변의 [MIN_LINE_RATIO] 미만이면 [Issue.TOO_SMALL]
 *  - 엔진이 신뢰도를 주고 그 평균이 [MIN_CONFIDENCE] 미만이면 [Issue.BLURRY]
 * TODO: 문턱값은 S23 실측(docs/ocr_test 사진)으로 조정한다. 지금 값은 ML Kit 권장 글자 크기에서 잡은 첫 값이다.
 */
object PhotoQuality {
    const val MIN_LINE_PX = 12
    const val MIN_LINE_RATIO = 0.009
    const val MIN_CONFIDENCE = 0.55f

    enum class Issue(val message: String) {
        NO_TEXT("사진에서 글자를 찾지 못했어요. 밝은 곳에서 글자가 보이게 다시 찍어 주세요."),
        TOO_SMALL("글자가 너무 작아요. 더 가까이에서 글자가 크게 보이게 다시 찍어 주세요."),
        BLURRY("사진이 흐려서 글자를 읽기 어려워요. 흔들리지 않게 초점을 맞춰 다시 찍어 주세요."),
    }

    /** 문제가 없으면 null. [longSide] 는 사진 긴 변(px), 모르면 null. */
    fun check(fragments: List<OcrFragment>, longSide: Int? = null): Issue? {
        val lines = fragments.filter { it.text.isNotBlank() && it.height > 0 }
        if (lines.isEmpty()) return Issue.NO_TEXT
        val median = lines.map { it.height }.sorted()[lines.size / 2]
        if (median < MIN_LINE_PX) return Issue.TOO_SMALL
        if (longSide != null && longSide > 0 && median.toDouble() / longSide < MIN_LINE_RATIO) return Issue.TOO_SMALL
        val conf = lines.mapNotNull { it.confidence }
        if (conf.isNotEmpty() && conf.average() < MIN_CONFIDENCE) return Issue.BLURRY
        return null
    }
}
