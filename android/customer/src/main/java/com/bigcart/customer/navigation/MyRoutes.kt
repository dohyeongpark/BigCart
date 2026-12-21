package com.bigcart.customer.navigation

import kotlinx.serialization.Serializable

/** 마이 탭에서 여는 화면 중 core Route 에 없는 것(피그마 2026-12-21). */
sealed interface MyRoute {
    /** 찜 내역(05_찜_내역). */
    @Serializable data object Wishlist : MyRoute
    /** 주문내역 [다시 담기] 확인(12번 customerReorderReviewScreen). */
    @Serializable data class ReorderReview(val orderId: Long) : MyRoute
}
