package com.bigcart.customer.data

import com.bigcart.core.network.dto.AddressDto

/** 저장된 배송지 한 곳. [recipient] 는 "민지 · 010-0000-4829" 처럼 받는 사람 줄(없으면 숨김). */
data class SavedAddress(
    val id: Long,
    val label: String,
    val zonecode: String,
    val roadAddress: String,
    val detail: String,
    val recipient: String? = null,
    val isDefault: Boolean = false,
) {
    /** "서울 마포구 월드컵북로 21 · 302호" */
    val display: String get() = if (detail.isBlank()) roadAddress else "$roadAddress · $detail"
    /** 좌표·견적에 쓰는 주소(상세 주소 포함). */
    val full: String get() = if (detail.isBlank()) roadAddress else "$roadAddress $detail"
}

fun AddressDto.toSavedAddress() = SavedAddress(
    id, label, zonecode, roadAddress, detail,
    recipient = listOfNotNull(recipientName, recipientPhone).joinToString(" · ").ifBlank { null },
    isDefault = isDefault,
)
