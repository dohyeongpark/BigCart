package com.bigcart.customer.data.remote

import com.bigcart.core.datastore.Session
import com.bigcart.core.datastore.TokenStore
import com.bigcart.core.network.api.AuthApi
import com.bigcart.core.network.api.MemberApi
import com.bigcart.core.network.api.OrderApi
import com.bigcart.core.network.api.ProductApi
import com.bigcart.core.network.apiCall
import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.FcmTokenRequest
import com.bigcart.core.network.dto.LoginRequest
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.SignupRequest
import com.bigcart.customer.data.repository.AuthRepository
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import javax.inject.Inject

/** 실제 서버 구현. 서버(B)가 API 를 열면 RepositoryModule 바인딩을 여기로 바꾼다. */

class RemoteAuthRepository @Inject constructor(
    private val api: AuthApi,
    private val memberApi: MemberApi,
    private val tokenStore: TokenStore,
) : AuthRepository {
    override suspend fun signup(request: SignupRequest) = apiCall { api.signup(request) }

    override suspend fun isEmailAvailable(email: String) = apiCall { api.checkEmail(email).available }

    override suspend fun login(email: String, password: String) = apiCall {
        api.login(LoginRequest(email, password))
    }.onSuccess { res ->
        tokenStore.saveSession(Session(res.accessToken, res.role, res.approved))
        tokenStore.fcmToken()?.let { apiCall { memberApi.updateFcmToken(FcmTokenRequest(it)) } }
    }

    override suspend fun logout(): Result<Unit> {
        val result = apiCall { api.logout() }
        tokenStore.clear() // 서버 실패와 상관없이 로컬 세션은 지운다
        return result
    }
}

class RemoteProductRepository @Inject constructor(private val api: ProductApi) : ProductRepository {
    override suspend fun getStores() = apiCall { api.getStores() }
    override suspend fun getLockers(storeId: Long) = apiCall { api.getLockers(storeId) }
    override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int) =
        apiCall { api.getProducts(storeId, category, keyword, page) }
    override suspend fun getProduct(productId: Long) = apiCall { api.getProduct(productId) }
}

class RemoteOrderRepository @Inject constructor(private val api: OrderApi) : OrderRepository {
    override suspend fun quote(request: QuoteRequest) = apiCall { api.quote(request) }
    override suspend fun createOrder(request: CreateOrderRequest) = apiCall { api.createOrder(request).orderId }
    override suspend fun getMyOrders() = apiCall { api.getMyOrders() }
    override suspend fun getOrder(orderId: Long) = apiCall { api.getOrder(orderId) }
    override suspend fun cancelOrder(orderId: Long) = apiCall { api.cancelOrder(orderId) }
}

class RemoteMemberRepository @Inject constructor(private val api: MemberApi) : MemberRepository {
    override suspend fun getMe() = apiCall { api.getMe() }
    override suspend fun getNotifications() = apiCall { api.getNotifications() }
    override suspend fun registerFcmToken(token: String) = apiCall { api.updateFcmToken(FcmTokenRequest(token)) }
}
