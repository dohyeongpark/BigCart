package com.bigcart.core.network.dto

import kotlinx.serialization.Serializable

@Serializable
data class StoreDto(
    val id: Long,
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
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
    val pros: String,
    val cons: String,
    val recommendedFor: String,
    val analyzedCount: Int,
)

@Serializable
data class ReviewDto(
    val id: Long,
    val authorNickname: String,
    val rating: Int,
    val content: String,
)

@Serializable
data class PageResponse<T>(
    val content: List<T>,
    val page: Int,
    val size: Int,
    val totalElements: Long,
    val last: Boolean,
)

@Serializable
data class LockerDto(
    val id: Long,
    val name: String,
    val available: Boolean,
)
