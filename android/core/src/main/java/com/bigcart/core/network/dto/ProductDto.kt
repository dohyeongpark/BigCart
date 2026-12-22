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

/** 상품평 입력 규칙. 서버 ReviewCreateRequestDto 와 같다(별점 1~5, 본문 1~1000자). */
object ReviewRule {
    const val MAX_RATING = 5
    const val MAX_CONTENT = 1_000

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
