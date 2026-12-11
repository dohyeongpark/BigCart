package com.bigcart.core.navigation

import kotlinx.serialization.Serializable

/**
 * 앱 전체 네비게이션 목적지(type-safe route). 그래프 조립은 app 모듈의 BigCartNavHost.
 * 쇼퍼 화면 경로는 B 담당이 shopper 모듈에서 추가한다.
 */
sealed interface Route {
    // 공통
    @Serializable data object Splash : Route
    @Serializable data object Login : Route
    @Serializable data object Signup : Route
    @Serializable data object ShopperPending : Route
    @Serializable data object ShopperHome : Route

    // 고객
    @Serializable data object CustomerHome : Route
    @Serializable data class ProductList(val category: String? = null) : Route
    @Serializable data class ProductDetail(val productId: Long) : Route
    @Serializable data object Cart : Route
    @Serializable data object Checkout : Route
    @Serializable data object OrderList : Route
    @Serializable data class OrderDetail(val orderId: Long) : Route
    @Serializable data object MyPage : Route
    @Serializable data object Notifications : Route
    @Serializable data object AiShopping : Route
}
