package com.bigcart.core.navigation

import kotlinx.serialization.Serializable

/**
 * 앱 전체 네비게이션 목적지(type-safe route). 그래프 조립은 app 모듈의 BigCartNavHost.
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

    // 쇼퍼 (ShopperHome·ShopperPending 은 위 공통 영역)
    /** 주문 한 건의 쇼퍼 진행 화면. 서버 status 에 따라 수락/장보기/배송 화면을 보여 준다. */
    @Serializable data class ShopperOrder(val orderId: Long) : Route
    /** 기획서 ⑥ 픽업존 NFC 배달 인증. */
    @Serializable data class ShopperPickupNfc(val orderId: Long) : Route
    /** 피그마 receipt 흐름: 영수증 촬영·사진 모음 → 인식 결과(일치/불일치) → 결제 완료 처리. */
    @Serializable data class ShopperReceipt(val orderId: Long) : Route
}
