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
    /** 아이디(이메일) 찾기: 이름 + 휴대폰 번호. */
    @Serializable data class FindId(val shopper: Boolean = false) : Route
    /** 비밀번호 찾기: 이메일 + 이름 → 인증번호 → 새 비밀번호. */
    @Serializable data class FindPassword(val shopper: Boolean = false) : Route
    /** 쇼퍼 지원 안내(로그인 화면 쇼퍼 회원 탭). */
    @Serializable data object ShopperApply : Route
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
    /** 피그마 receipt 흐름: 영수증 촬영·사진 모음 → 인식 결과(일치/불일치) → 결제 완료 처리. */
    @Serializable data class ShopperReceipt(val orderId: Long) : Route
    /** 회원권 인증(카메라 전용, 뒷면 회원번호·이름 앱 사전 확인 → 사진·추출 글자 서버 제출 → 관리자 승인). */
    @Serializable data object ShopperMembership : Route
}
