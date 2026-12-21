package com.bigcart.customer.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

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

/**
 * 주문서 "배송지 변경"의 배송지 목록(시안 CheckoutAddressList). 앱 메모리에만 둔다.
 * TODO(B-서버): 배송지 목록·추가 API 가 없다. 생기면 서버 값으로 바꾼다. TODO(명세 9장)
 * 시안 예시 주소(서울 마포구)는 대구 매장 20km 밖이라 실제 서버 견적에서는 "배송 불가"로 나온다. 대구 주소는 "새 배송지 입력"으로 넣는다.
 */
@Singleton
class SavedAddresses @Inject constructor() {
    private val _items = MutableStateFlow(
        listOf(
            SavedAddress(1, "기본 배송지", "03925", "서울 마포구 월드컵북로 21", "302호", recipient = "민지 · 010-0000-4829", isDefault = true),
            SavedAddress(2, "직장", "04048", "서울 마포구 독막로 18", "1202호"),
        ),
    )
    val items: StateFlow<List<SavedAddress>> = _items.asStateFlow()
    private var nextId = 100L

    /** 새 배송지를 목록 끝에 더하고 돌려준다. */
    fun add(zonecode: String, roadAddress: String, detail: String): SavedAddress {
        val item = SavedAddress(nextId++, "새 배송지", zonecode.trim(), roadAddress.trim(), detail.trim())
        _items.update { it + item }
        return item
    }
}
