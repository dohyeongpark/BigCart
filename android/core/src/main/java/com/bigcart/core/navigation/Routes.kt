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
    /** 쇼퍼 회원가입: 회원 정보 + 멤버십 카드 촬영·확인 → 가입하기(가입·로그인·카드 사진 제출). */
    @Serializable data object ShopperSignup : Route
    @Serializable data object ShopperPending : Route
    @Serializable data object ShopperHome : Route

    // 고객
    @Serializable data object CustomerHome : Route
    @Serializable data class ProductList(val category: String? = null) : Route
    /** 상품 상세. 쇼퍼도 주문 품목에서 같은 화면을 연다([shopper] = true 면 찜·장바구니 담기를 숨긴다). */
    @Serializable data class ProductDetail(val productId: Long, val shopper: Boolean = false) : Route
    @Serializable data object Cart : Route
    @Serializable data object Checkout : Route
    @Serializable data object OrderList : Route
    @Serializable data class OrderDetail(val orderId: Long) : Route
    @Serializable data object MyPage : Route
    /** 닉네임 설정·변경(마이 탭). */
    @Serializable data object NicknameEdit : Route
    /** 내 정보 수정(이름·휴대폰 번호). 고객과 쇼퍼의 마이 탭에서 같은 화면을 연다. */
    @Serializable data object ProfileEdit : Route
    /** 회원 탈퇴(비밀번호 확인). 내 정보 수정 화면에서 연다. 고객과 쇼퍼가 같이 쓴다. */
    @Serializable data object Withdraw : Route
    /** 배달 완료 화면(받은 상품마다 상품평 버튼). 주문 상세의 배달 완료 안내에서 연다. */
    @Serializable data class DeliveryCompleted(val orderId: Long) : Route
    /**
     * 상품평 작성·수정(배달 완료 주문의 담은 품목). [reviewId] 가 있으면 수정.
     * [orderId]·[imageUrl] 은 화면 위 상품 카드("주문 #id · 배달 완료", 사진) 표시용이라 없어도 된다.
     * [writableUntil] 은 서버가 준 "상품평을 쓸 수 있는 마지막 날"(주문 품목의 reviewableUntil)이고 쓰기 화면의 안내에만 쓴다.
     */
    @Serializable data class ReviewEdit(
        val productId: Long,
        val productName: String,
        val orderItemId: Long,
        val reviewId: Long? = null,
        val orderId: Long? = null,
        val imageUrl: String? = null,
        val writableUntil: String? = null,
    ) : Route
    /** 알림함. 쇼퍼도 같은 화면을 연다([shopper] = true 면 주문 알림이 쇼퍼 주문 화면으로 간다). */
    @Serializable data class Notifications(val shopper: Boolean = false) : Route
    @Serializable data object AiShopping : Route

    // 쇼퍼 (ShopperHome·ShopperPending 은 위 공통 영역)
    /** 주문 한 건의 쇼퍼 진행 화면. 서버 status 에 따라 수락/장보기/배송 화면을 보여 준다. */
    @Serializable data class ShopperOrder(val orderId: Long) : Route
    /** 피그마 receipt 흐름: 영수증 촬영·사진 모음 → 인식 결과(일치/불일치) → 결제 완료 처리. */
    @Serializable data class ShopperReceipt(val orderId: Long) : Route
    /** 정산 내역(마이 탭): 배달비 정산 합계와 배달별 금액. */
    @Serializable data object ShopperSettlement : Route
    /** 완료한 배달(마이 탭): 배달을 마친 주문 목록. */
    @Serializable data object ShopperCompletedDeliveries : Route
    /** 회원권 인증(카메라 전용, 뒷면 회원번호·이름 앱 사전 확인 → 사진·추출 글자 서버 제출 → 관리자 승인). */
    @Serializable data object ShopperMembership : Route
}
