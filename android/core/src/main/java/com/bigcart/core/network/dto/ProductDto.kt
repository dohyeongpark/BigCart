package com.bigcart.core.network.dto

import kotlinx.serialization.Serializable

@Serializable
data class StoreDto(
    val id: Long,
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    /** 매장 전화번호(명세 9장 "위치·전화 포함"). */
    val tel: String? = null,
)

@Serializable
data class ProductDto(
    val id: Long,
    val name: String,
    val category: String,
    /** 서버가 준 판매가(원). 앱은 표시만 한다. */
    val price: Int,
    val imageUrl: String? = null,
    val unit: String? = null,
    /** 누적 주문 수(인기 정렬·"누적 N개 주문" 표시). */
    val orderCount: Int = 0,
)

/** 상품 검색어 규칙. 서버 ProductSearchRule.MAX_KEYWORD_LENGTH 와 같다(넘으면 GET /api/products 가 INVALID_INPUT). */
object ProductSearchRule {
    const val MAX_KEYWORD = 50

    /**
     * 검색 칸에 적은 글자를 한도까지만 남긴다. 서버는 앞뒤 공백을 떼고 글자 수(이모지도 한 글자)로 세므로 여기서 자른 값은 늘 한도 안이다.
     * 자른 자리가 이모지 한가운데면 반쪽만 남지 않게 그 글자를 뺀다.
     */
    fun clean(typed: String): String {
        if (typed.length <= MAX_KEYWORD) return typed
        val cut = typed.take(MAX_KEYWORD)
        return if (cut.last().isHighSurrogate()) cut.dropLast(1) else cut
    }
}

@Serializable
data class ProductDetailDto(
    val id: Long,
    val name: String,
    val category: String,
    val price: Int,
    val imageUrl: String? = null,
    /**
     * 상품 사진 여러 장(상세 화면 넘기기용). 서버가 주는 순서대로 보여 준다.
     * TODO(B-서버): 서버 product 는 사진 1장(image)만 있어 아직 오지 않는다. 오지 않으면 imageUrl 1장만 쓴다. TODO(명세 9장)
     */
    val imageUrls: List<String> = emptyList(),
    val unit: String? = null,
    val description: String? = null,
    val rating: Double? = null,
    val reviewCount: Int = 0,
    val orderCount: Int = 0,
    val storeName: String? = null,
    /** "개당 749원" 같은 단위 가격 문구. 서버가 준 문자열을 그대로 표시한다. */
    val unitPriceLabel: String? = null,
    /** A02 후기 3줄 요약(서버 생성, B 담당). 없으면 카드 숨김. */
    val reviewSummary: ReviewSummaryDto? = null,
    val reviews: List<ReviewDto> = emptyList(),
)

@Serializable
data class ReviewSummaryDto(
    /** 제품 특징 두 문장. 줄바꿈 하나로 나뉘어 온다. */
    val features: String,
    val recommendedFor: String,
    val analyzedCount: Int,
)

@Serializable
data class ReviewDto(
    val id: Long,
    val authorNickname: String,
    val rating: Int,
    val content: String,
    /** 작성 시각(서버 LocalDateTime 문자열, 예: 2026-12-04T12:00:00). 날짜만 잘라 표시한다. */
    val createdAt: String? = null,
)

/**
 * 내가 쓴 상품평 한 건(GET /api/reviews/{reviewId}, 서버 ReviewDto). 수정 화면을 채울 때 읽는다.
 * 고칠 수 있는지는 서버가 정한 [editable] 을 그대로 쓰고 앱은 날짜를 비교하지 않는다.
 */
@Serializable
data class MyReviewDto(
    val id: Long,
    val productId: Long,
    val orderItemId: Long? = null,
    val rating: Int,
    val content: String,
    /** 고칠 수 있는 마지막 날(예: 2027-02-26). 지우기는 기한이 없다. */
    val editableUntil: String? = null,
    /** 지금 고칠 수 있는지. 이 값을 주지 않는 옛 서버는 기한이 없으므로 true 로 본다. */
    val editable: Boolean = true,
)

/** POST /api/products/{productId}/reviews 요청. 받은 주문 품목 하나에 하나만 쓸 수 있다(서버 ReviewCreateRequestDto). */
@Serializable
data class ReviewCreateRequest(
    val orderItemId: Long,
    val rating: Int,
    val content: String,
)

/** PUT /api/reviews/{reviewId} 요청. 별점과 본문을 통째로 바꾼다. */
@Serializable
data class ReviewUpdateRequest(
    val rating: Int,
    val content: String,
)

/**
 * 상품평 입력 규칙. 서버 ReviewCreateRequestDto·ReviewContent 와 같다(별점 1~5, 본문 1~1000자·20줄).
 * 본문은 줄바꿈만 되는 글이다. 서버는 탭·보이지 않는 글자가 있으면 받지 않으므로 입력할 때 [clean] 으로 걸러 둔다.
 */
object ReviewRule {
    const val MAX_RATING = 5
    const val MAX_CONTENT = 1_000
    /** 줄을 정리한 뒤의 최대 줄 수(서버 ReviewContent.MAX_LINES). 문단 사이의 빈 줄도 한 줄로 센다. */
    const val MAX_LINES = 20

    private const val ZERO_WIDTH_JOINER = 0x200D

    /**
     * 입력칸에 들어온 글에서 서버가 받지 않는 글자를 걸러 낸다(붙여 넣은 글에 섞여 오는 경우가 많다).
     * 윈도우 줄바꿈과 줄 구분 문자는 줄바꿈으로, 탭은 공백으로 바꾸고, 그 밖의 제어 문자와 보이지 않는 서식 문자는 지운다.
     * 그림 글자를 잇는 결합자(U+200D)는 남긴다. 그것이 놓인 자리가 맞는지는 서버가 본다.
     */
    fun clean(input: String): String {
        val text = input.replace("\r\n", "\n")
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            when (Character.getType(cp).toByte()) {
                Character.CONTROL -> when (cp) {
                    '\n'.code, '\r'.code -> sb.append('\n')
                    '\t'.code -> sb.append(' ')
                }
                Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> sb.append('\n')
                Character.FORMAT -> if (cp == ZERO_WIDTH_JOINER) sb.appendCodePoint(cp)
                Character.SURROGATE -> Unit
                else -> sb.appendCodePoint(cp)
            }
        }
        return sb.toString()
    }

    /**
     * 보내기 전에 줄을 정리한다(서버 ReviewContent.normalize 와 같은 결과): 줄 끝 공백을 지우고,
     * 이어진 빈 줄은 하나만 남기고, 맨 앞과 맨 뒤의 빈 줄·공백을 지운다.
     */
    fun normalize(content: String): String {
        val lines = mutableListOf<String>()
        var previousBlank = true
        for (line in clean(content).split('\n')) {
            val trimmed = line.trimEnd()
            val blank = trimmed.isBlank()
            if (blank && previousBlank) continue
            lines += if (blank) "" else trimmed
            previousBlank = blank
        }
        return lines.joinToString("\n").trim()
    }

    /** 정리한 본문의 줄 수. */
    fun lineCount(normalized: String): Int = normalized.count { it == '\n' } + 1

    /** "2026-12-28" → "12월 28일". 서버가 준 기한 날짜를 화면 문구로 바꾼다. 형식이 다르면 null. */
    fun dayLabel(date: String?): String? {
        val parts = date?.split('-') ?: return null
        if (parts.size != 3) return null
        val month = parts[1].toIntOrNull()?.takeIf { it in 1..12 } ?: return null
        val day = parts[2].toIntOrNull()?.takeIf { it in 1..31 } ?: return null
        return "${month}월 ${day}일"
    }

    /** 서버가 AI 후기 요약(A02)을 만드는 최소 후기 수(서버 ReviewSummaryServiceImpl.MIN_REVIEWS). 안내 문구에만 쓴다. */
    const val SUMMARY_MIN_REVIEWS = 5
}

/** GET /api/products/{productId}/reviews 의 sort 값(서버 ReviewSort). */
enum class ReviewSort(val label: String) {
    LATEST("최신순"),
    HIGHEST("별점 높은 순"),
    LOWEST("별점 낮은 순"),
}

@Serializable
data class PageResponse<T>(
    val content: List<T>,
    val page: Int,
    val size: Int,
    val totalElements: Long,
    val last: Boolean,
)
