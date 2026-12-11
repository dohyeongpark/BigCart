package com.bigcart.customer.data.repository

import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.LockerDto
import com.bigcart.core.network.dto.LoginResponse
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.NotificationDto
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderSummaryDto
import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.core.network.dto.SignupRequest
import com.bigcart.core.network.dto.StoreDto

/*
 * 고객 화면이 쓰는 저장소 인터페이스. 메서드는 명세서 9장 API 와 1:1 로 둔다.
 * 구현은 Fake*(서버 없이 화면 확인) / Remote*(Retrofit) 두 가지이며,
 * di/RepositoryModule 의 바인딩만 바꾸면 교체된다.
 * 모든 메서드는 Result 로 감싸 오류 코드(ApiErrorCode)를 그대로 전달한다.
 */

interface AuthRepository {
    suspend fun signup(request: SignupRequest): Result<Unit>
    suspend fun isEmailAvailable(email: String): Result<Boolean>
    /** 성공 시 토큰·역할 저장까지 끝낸다. */
    suspend fun login(email: String, password: String): Result<LoginResponse>
    suspend fun logout(): Result<Unit>
}

interface ProductRepository {
    suspend fun getStores(): Result<List<StoreDto>>
    suspend fun getLockers(storeId: Long): Result<List<LockerDto>>
    suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int): Result<PageResponse<ProductDto>>
    suspend fun getProduct(productId: Long): Result<ProductDetailDto>
}

interface OrderRepository {
    /** 금액은 서버 계산값. 앱은 표시만 한다. */
    suspend fun quote(request: QuoteRequest): Result<QuoteResponse>
    suspend fun createOrder(request: CreateOrderRequest): Result<Long>
    suspend fun getMyOrders(): Result<List<OrderSummaryDto>>
    suspend fun getOrder(orderId: Long): Result<OrderDetailDto>
    suspend fun cancelOrder(orderId: Long): Result<Unit>
}

interface MemberRepository {
    suspend fun getMe(): Result<MemberDto>
    suspend fun getNotifications(): Result<List<NotificationDto>>
    suspend fun registerFcmToken(token: String): Result<Unit>
}
