package com.bigcart.core.network.dto

import kotlinx.serialization.Serializable

/**
 * GET /api/catalog?version= 응답. A01 이 서버에 기대는 유일한 API.
 * 304 Not Modified 면 본문이 없고 로컬 캐시를 그대로 쓴다.
 */
@Serializable
data class CatalogResponse(
    val version: Long,
    val items: List<CatalogItemDto>,
)

@Serializable
data class CatalogItemDto(
    val id: Long,
    val name: String,
    val category: String,
    val price: Int,
    /** 포장 용량(예: "1.13kg"). 서버 CatalogItemDto.unitDesc. */
    val unitDesc: String? = null,
    /** 인기 점수(판매량 등). 규칙 기반 추천 정렬에 쓴다. */
    val popularity: Int = 0,
    val keywords: List<String> = emptyList(),
    /** 상품 사진 주소(서버 product.image). 없으면 null. AI 후보 화면은 아직 쓰지 않는다(Room catalog_cache 에 칸 없음). */
    val imageUrl: String? = null,
)
