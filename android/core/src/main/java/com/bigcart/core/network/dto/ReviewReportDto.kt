package com.bigcart.core.network.dto

import kotlinx.serialization.Serializable

/**
 * 상품평 신고 사유. 이름은 서버 ReviewReportReason 과 같다(서버에 사유를 더하면 여기도 더한다).
 * [requiresDetail] 이면 설명을 꼭 적어야 한다(서버가 INVALID_INPUT 으로 거절한다).
 */
enum class ReviewReportReason(val label: String, val requiresDetail: Boolean = false) {
    SPAM("광고·도배"),
    ABUSE("욕설·비방"),
    PRIVACY("개인정보 노출"),
    IRRELEVANT("상품과 관계없는 내용"),
    FALSE_INFO("사실과 다른 내용"),
    OTHER("기타", requiresDetail = true),
}

/** POST /api/reviews/{reviewId}/reports 요청(서버 ReviewReportRequestDto). detail 은 한 줄 200자까지. */
@Serializable
data class ReviewReportRequest(
    val reason: String,
    val detail: String? = null,
)

/** 상품평 신고 입력 규칙. 서버 ReviewReportRequestDto 와 같다. */
object ReviewReportRule {
    const val MAX_DETAIL = 200
}
