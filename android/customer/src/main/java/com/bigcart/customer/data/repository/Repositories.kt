package com.bigcart.customer.data.repository

import com.bigcart.core.network.dto.AddressDto
import com.bigcart.core.network.dto.AddressRequest
import com.bigcart.core.network.dto.CartItemDto
import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.FindEmailResponse
import com.bigcart.core.network.dto.LoginResponse
import com.bigcart.core.network.dto.Role
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.MyReviewDto
import com.bigcart.core.network.dto.NotificationDto
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderSummaryDto
import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.core.network.dto.ReviewDto
import com.bigcart.core.network.dto.ReviewReportReason
import com.bigcart.core.network.dto.ReviewSort
import com.bigcart.core.network.dto.SignupRequest
import com.bigcart.core.network.dto.StoreDto

/*
 * 고객 화면이 쓰는 저장소 인터페이스. 메서드는 명세서 9장 API 와 1:1 로 둔다.
 * 구현은 Fake*(서버 없이 화면 확인) / Remote*(Retrofit) 두 가지이며,
 * di/RepositoryModule 의 바인딩만 바꾸면 교체된다.
 * 모든 메서드는 Result 로 감싸 오류 코드(ApiErrorCode)를 그대로 전달한다.
 */

/** 고객 탭에서 쇼퍼 계정으로(또는 반대로) 로그인했다. [actual] 은 서버가 준 실제 역할. */
class RoleMismatchException(val actual: Role) : Exception("role mismatch: $actual")

interface AuthRepository {
    suspend fun signup(request: SignupRequest): Result<Unit>
    suspend fun isEmailAvailable(email: String): Result<Boolean>
    /**
     * GET /api/auth/nickname-check. 다른 회원이 쓰면 false.
     * 2~20자가 아니면 INVALID_INPUT, 비속어가 있으면 NICKNAME_NOT_ALLOWED 로 실패한다.
     */
    suspend fun isNicknameAvailable(nickname: String): Result<Boolean>
    /**
     * 성공 시 토큰·역할 저장까지 끝낸다. [autoLogin] 이 false 면 다음 실행 때는 로그인 화면부터.
     * [expectedRole] 은 로그인 화면에서 고른 탭. 서버가 준 role 이 다르면 저장하지 않고 [RoleMismatchException].
     */
    suspend fun login(email: String, password: String, autoLogin: Boolean = true, expectedRole: Role? = null): Result<LoginResponse>
    suspend fun logout(): Result<Unit>

    /**
     * POST /api/auth/withdraw. 회원 탈퇴. [password] 는 본인 확인용 지금 비밀번호다.
     * 성공하면 이 기기의 세션과 그 회원의 장바구니 사본까지 지운다.
     * 틀리면 INVALID_PASSWORD, 여러 번 틀리면 TOO_MANY_REQUESTS, 끝나지 않은 주문이나 모집 중인 소분 방이 있으면 WITHDRAWAL_BLOCKED.
     * 기본 구현은 이 기능을 쓰지 않는 테스트용 가짜를 위한 것이다.
     */
    suspend fun withdraw(password: String): Result<Unit> = Result.failure(UnsupportedOperationException("withdraw"))

    /** 아이디(이메일) 찾기. 서버가 가린 이메일과 가입일. 같은 접속 주소에서 여러 번 찾으면 TOO_MANY_REQUESTS. */
    suspend fun findEmail(name: String, phone: String): Result<FindEmailResponse>
    /** 비밀번호 재설정 인증번호 요청. 유효 시간(초)을 돌려준다. */
    suspend fun requestPasswordResetCode(email: String, name: String): Result<Int>
    /** 인증번호 확인. 재설정 토큰을 돌려준다. */
    suspend fun verifyPasswordResetCode(email: String, code: String): Result<String>
    suspend fun resetPassword(resetToken: String, newPassword: String): Result<Unit>
}

interface ProductRepository {
    suspend fun getStores(): Result<List<StoreDto>>
    suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int): Result<PageResponse<ProductDto>>

    /** 정렬([sort] = GET /api/products 의 sort 값)을 붙인 목록. 기본은 정렬 없이 부른다(가짜 저장소는 앱에서 정렬). */
    suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int, sort: String?): Result<PageResponse<ProductDto>> =
        getProducts(storeId, category, keyword, page)
    suspend fun getProduct(productId: Long): Result<ProductDetailDto>
}

/**
 * 서버에 저장된 회원별 장바구니(/api/cart). 화면은 이것 대신 로컬 장바구니 CartRepository 를 쓰고, 서버와 맞추는 일은 CartRepository 가 한다.
 * [memberId] 로 로그인해 있을 때만 보낸다. 그사이 다른 회원으로 바뀌었으면 보내지 않고 실패한다.
 */
interface ServerCartRepository {
    /** 고객이 아니면 FORBIDDEN. */
    suspend fun getCart(memberId: Long): Result<List<CartItemDto>>
    /** [quantity] 는 더할 수량이 아니라 최종 수량(1~999). 팔지 않는 상품이면 NOT_FOUND. */
    suspend fun setQuantity(memberId: Long, productId: Long, quantity: Int): Result<Unit>
    /** 담지 않은 상품이어도 성공한다. */
    suspend fun remove(memberId: Long, productId: Long): Result<Unit>
}

/** 서버에 저장된 회원별 배송지(/api/addresses, 최대 10개). 없거나 남의 배송지면 NOT_FOUND. */
interface AddressRepository {
    /** 기본 배송지가 먼저, 나머지는 추가한 순서. */
    suspend fun getAddresses(): Result<List<AddressDto>>
    /** 저장한 배송지를 돌려준다. 10개가 차 있으면 ADDRESS_LIMIT_EXCEEDED. */
    suspend fun add(request: AddressRequest): Result<AddressDto>
    suspend fun update(addressId: Long, request: AddressRequest): Result<AddressDto>
    suspend fun delete(addressId: Long): Result<Unit>
    suspend fun setDefault(addressId: Long): Result<Unit>
}

/** 주문 내역을 한 번에 받는 건수. 이보다 적게 오면 더 받을 주문이 없다. */
const val ORDER_PAGE_SIZE = 50

interface OrderRepository {
    /** 금액은 서버 계산값. 앱은 표시만 한다. */
    suspend fun quote(request: QuoteRequest): Result<QuoteResponse>
    /**
     * 요청의 clientOrderKey 가 같으면 서버는 주문을 새로 만들지 않고 처음 만든 주문 번호를 돌려준다.
     * expectedAmount 가 서버 계산과 다르면 ORDER_AMOUNT_CHANGED.
     */
    suspend fun createOrder(request: CreateOrderRequest): Result<Long>
    /** 최근 주문부터 [ORDER_PAGE_SIZE] 건(GET /api/orders). */
    suspend fun getMyOrders(): Result<List<OrderSummaryDto>>
    /**
     * [beforeId] 주문보다 오래된 주문 [ORDER_PAGE_SIZE] 건(GET /api/orders?beforeId=). 더 없으면 빈 목록.
     * 기본 구현은 주문이 한 묶음뿐인 가짜를 위한 것이다.
     */
    suspend fun getMyOrdersBefore(beforeId: Long): Result<List<OrderSummaryDto>> = Result.success(emptyList())
    suspend fun getOrder(orderId: Long): Result<OrderDetailDto>
    suspend fun cancelOrder(orderId: Long): Result<Unit>
}

/** 상품평(F10~F13). 받은 품목에만 쓸 수 있고, 본인 글만 고치거나 지울 수 있다(판단은 서버). */
interface ReviewRepository {
    /**
     * 상품의 상품평 목록(F11, GET /api/products/{productId}/reviews). 작성자 이름은 서버가 가려서 준다.
     * 기본 구현은 이 기능을 쓰지 않는 테스트용 가짜를 위한 것이다.
     */
    suspend fun getReviews(productId: Long, sort: ReviewSort, page: Int): Result<PageResponse<ReviewDto>> =
        Result.failure(UnsupportedOperationException("getReviews"))
    /**
     * 내가 쓴 상품평 한 건(GET /api/reviews/{reviewId}). 수정 화면을 채우고, 고칠 수 있는지(기한)를 함께 받는다.
     * 없으면 NOT_FOUND, 남의 글이면 FORBIDDEN.
     */
    suspend fun getReview(reviewId: Long): Result<MyReviewDto>
    /** 쓰기 기한이 지났으면 REVIEW_WRITE_EXPIRED, 고치기 기한이 지났으면 REVIEW_EDIT_EXPIRED. 지우기는 기한이 없다. */
    suspend fun createReview(productId: Long, orderItemId: Long, rating: Int, content: String): Result<Unit>
    suspend fun updateReview(reviewId: Long, rating: Int, content: String): Result<Unit>
    suspend fun deleteReview(reviewId: Long): Result<Unit>
    /**
     * 상품평 신고(POST /api/reviews/{reviewId}/reports). 신고해도 글은 그대로 보이고 관리자가 확인한다.
     * 기본 구현은 이 기능을 쓰지 않는 테스트용 가짜를 위한 것이다.
     */
    suspend fun reportReview(reviewId: Long, reason: ReviewReportReason, detail: String?): Result<Unit> =
        Result.failure(UnsupportedOperationException("reportReview"))
}

interface MemberRepository {
    suspend fun getMe(): Result<MemberDto>
    /**
     * PUT /api/members/me. 이름과 휴대폰 번호를 고치고 바뀐 내 정보를 돌려준다. 형식이 맞지 않으면 INVALID_INPUT.
     * 기본 구현은 이 기능을 쓰지 않는 테스트용 가짜를 위한 것이다.
     */
    suspend fun updateMe(name: String, phone: String): Result<MemberDto> =
        Result.failure(UnsupportedOperationException("updateMe"))
    /** PUT /api/members/me/nickname. 겹치면 NICKNAME_DUPLICATED, 비속어면 NICKNAME_NOT_ALLOWED. */
    suspend fun updateNickname(nickname: String): Result<Unit>
    /**
     * PUT /api/members/me/profile-image. [jpeg] 는 줄여 둔 JPEG 이고, 바뀐 내 정보를 돌려준다.
     * 기본 구현은 이 기능을 쓰지 않는 테스트용 가짜를 위한 것이다.
     */
    suspend fun updateProfileImage(jpeg: ByteArray): Result<MemberDto> =
        Result.failure(UnsupportedOperationException("updateProfileImage"))
    suspend fun getNotifications(): Result<List<NotificationDto>>
    suspend fun markAllNotificationsRead(): Result<Unit>
    /** 이미 지워졌거나 남의 알림이면 NOT_FOUND. */
    suspend fun deleteNotification(notificationId: Long): Result<Unit>
    suspend fun registerFcmToken(token: String): Result<Unit>
}
