package com.bigcart.ai.harness

/**
 * 하네스 순수 로직(이 패키지)은 Android 의존성이 없다. JVM 단위 테스트로 검증한다.
 */

/** 로컬 카탈로그 캐시의 상품 한 건. 이름·가격의 "정답"은 항상 이 값이다. */
data class CatalogItem(
    val id: Long,
    val name: String,
    val category: String,
    val price: Int,
    val popularity: Int = 0,
    val keywords: List<String> = emptyList(),
    /** 용량 표시(예: "30구", "2kg"). 수량 판단용으로 후보표에 넣는다. */
    val unitDesc: String = "",
    /** 상품 사진 주소(서버 imageUrl). 화면·장바구니 썸네일 표시용이고 모델에는 넘기지 않는다. */
    val imageUrl: String? = null,
)

/** 입력에서 정규식으로 먼저 뽑은 제약. 모델에게도 그대로 전달한다. */
data class Constraints(
    val budget: Int? = null,
    val days: Int? = null,
    val people: Int? = null,
) {
    /** 후속 요청: 새로 말한 값만 덮어쓴다. */
    fun mergedWith(newer: Constraints) = Constraints(
        budget = newer.budget ?: budget,
        days = newer.days ?: days,
        people = newer.people ?: people,
    )
}

/** 모델이 addCandidate 로 낸 후보(검증 전). 숫자·이름은 믿지 않는다. */
data class RawCandidate(
    val productId: Long,
    val quantity: Int,
    val reason: String,
)

/** 출력 검증을 통과한 후보. name/unitPrice 는 카탈로그 값. */
data class Candidate(
    val productId: Long,
    val name: String,
    val category: String,
    val unitPrice: Int,
    val quantity: Int,
    val reason: String,
    /** 카탈로그 사진 주소. 장바구니에 담을 때 같이 넘겨 썸네일을 보여 준다. */
    val imageUrl: String? = null,
)

enum class RecommendationSource { MODEL, RULE_BASED }

/** 슬롯 출처. USER = 사용자가 요청 문장에 쓴 단어, EXPANDED = 상황·어울림 사전이나 LLM 계획이 붙인 것. */
enum class SlotOrigin { USER, EXPANDED }

/**
 * 이번 장보기에서 채울 칸 하나. 예) 캠핑 → 정육, 가공육, 채소, 소스 …
 * [categories] 가 있으면 그 카테고리 상품만, [queries] 는 점수에 쓰는 검색어.
 * [excludeIds] 는 이 슬롯에서 뺄 상품(어울림의 기준 상품, 유사 추천의 기준 상품 등).
 */
data class Slot(
    val label: String,
    val origin: SlotOrigin,
    val categories: Set<String> = emptySet(),
    val queries: List<String> = emptyList(),
    val weight: Int = 1,
    val excludeIds: Set<Long> = emptySet(),
)
