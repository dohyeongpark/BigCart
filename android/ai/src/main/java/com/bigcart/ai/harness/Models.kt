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
)

enum class RecommendationSource { MODEL, RULE_BASED }
