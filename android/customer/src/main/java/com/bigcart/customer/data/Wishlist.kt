package com.bigcart.customer.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** 찜한 상품 한 개(표시용 값만). 가격은 찜할 때 서버가 준 값. */
data class WishItem(
    val productId: Long,
    val name: String,
    val category: String,
    val price: Int,
    val imageUrl: String? = null,
)

/**
 * 찜 내역(시안 2026-12-21 05_찜_내역). 상품 상세의 하트로 넣고 빼며, 찜 내역에서 해제하면 [undo] 로 직전 한 개를 되살린다.
 * 앱 메모리에만 둔다(앱을 다시 켜면 비어 있음).
 * TODO(B-서버): 찜 API 가 없다. 생기면 서버 값으로 바꾼다(가짜 ↔ 실제 교체는 이 클래스만). TODO(명세 9장)
 */
@Singleton
class Wishlist @Inject constructor() {
    private val _items = MutableStateFlow<List<WishItem>>(emptyList())
    val items: StateFlow<List<WishItem>> = _items.asStateFlow()

    /** 직전에 해제한 상품과 원래 자리(실행 취소용). */
    private val _lastRemoved = MutableStateFlow<Pair<Int, WishItem>?>(null)
    val canUndo: StateFlow<Pair<Int, WishItem>?> = _lastRemoved.asStateFlow()

    fun contains(productId: Long): Boolean = _items.value.any { it.productId == productId }

    /** 상품 상세 하트: 있으면 빼고 없으면 넣는다. 넣은 뒤면 true. */
    fun toggle(item: WishItem): Boolean {
        if (contains(item.productId)) {
            remove(item.productId)
            return false
        }
        _items.update { it + item }
        _lastRemoved.value = null
        return true
    }

    /** 찜 해제. 실행 취소를 위해 자리를 기억한다. */
    fun remove(productId: Long) {
        val list = _items.value
        val index = list.indexOfFirst { it.productId == productId }
        if (index < 0) return
        _lastRemoved.value = index to list[index]
        _items.value = list.filterIndexed { i, _ -> i != index }
    }

    /** 직전에 해제한 상품을 원래 자리에 되살린다. */
    fun undo() {
        val (index, item) = _lastRemoved.value ?: return
        _items.update { list -> if (list.any { it.productId == item.productId }) list else list.toMutableList().apply { add(index.coerceAtMost(size), item) } }
        _lastRemoved.value = null
    }
}
