package com.bigcart.customer.data.remote

import com.bigcart.core.datastore.Session
import com.bigcart.core.datastore.TokenStore
import com.bigcart.core.fcm.AccountNotifier
import com.bigcart.core.network.TokenOwner
import com.bigcart.core.network.api.AddressApi
import com.bigcart.core.network.api.AuthApi
import com.bigcart.core.network.api.CartApi
import com.bigcart.core.network.api.MemberApi
import com.bigcart.core.network.api.OrderApi
import com.bigcart.core.network.api.ProductApi
import com.bigcart.core.network.api.ReviewApi
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.apiCall
import com.bigcart.core.network.dto.AddressRequest
import com.bigcart.core.network.dto.CartQuantityRequest
import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.FcmTokenRequest
import com.bigcart.core.network.dto.FindEmailRequest
import com.bigcart.core.network.dto.LoginRequest
import com.bigcart.core.network.dto.LogoutRequest
import com.bigcart.core.network.dto.MemberUpdateRequest
import com.bigcart.core.network.dto.NicknameRequest
import com.bigcart.core.network.dto.PasswordResetCodeRequest
import com.bigcart.core.network.dto.PasswordResetRequest
import com.bigcart.core.network.dto.PasswordResetVerifyRequest
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.ReviewCreateRequest
import com.bigcart.core.network.dto.ReviewDto
import com.bigcart.core.network.dto.ReviewSort
import com.bigcart.core.network.dto.ReviewUpdateRequest
import com.bigcart.core.network.dto.Role
import com.bigcart.core.network.dto.SignupRequest
import com.bigcart.core.network.dto.WithdrawRequest
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.repository.AddressRepository
import com.bigcart.customer.data.repository.AuthRepository
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.data.repository.ORDER_PAGE_SIZE
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.data.repository.ReviewRepository
import com.bigcart.customer.data.repository.RoleMismatchException
import com.bigcart.customer.data.repository.ServerCartRepository
import com.bigcart.core.util.profileImagePart
import dagger.Lazy
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** 실제 서버 구현. 서버(B)가 API 를 열면 RepositoryModule 바인딩을 여기로 바꾼다. */

class RemoteAuthRepository @Inject constructor(
    private val api: AuthApi,
    private val memberApi: MemberApi,
    private val tokenStore: TokenStore,
    private val notifier: AccountNotifier,
    /** 탈퇴할 때만 쓴다. 그 전에는 만들지 않는다(만들어지면 로그인한 회원의 장바구니를 서버와 맞추기 시작한다). */
    private val cart: Lazy<CartRepository>,
) : AuthRepository {
    override suspend fun signup(request: SignupRequest) = apiCall { api.signup(request) }

    override suspend fun isEmailAvailable(email: String) = apiCall { api.checkEmail(email).available }

    override suspend fun isNicknameAvailable(nickname: String) = apiCall { api.checkNickname(nickname).available }

    override suspend fun login(email: String, password: String, autoLogin: Boolean, expectedRole: Role?) = apiCall {
        api.login(LoginRequest(email, password))
    }.mapCatching { res ->
        // 고른 탭과 계정 역할이 다르면 토큰을 저장하지 않는다(서버 판단 role 은 그대로 신뢰).
        if (expectedRole != null && res.role != expectedRole) throw RoleMismatchException(res.role)
        res
    }.onSuccess { res ->
        tokenStore.saveSession(Session(res.accessToken, res.role, res.approved), autoLogin)
        tokenStore.fcmToken()?.let { apiCall { memberApi.updateFcmToken(FcmTokenRequest(it)) } }
        if (res.role == Role.CUSTOMER) showUnread() // 쇼퍼의 새 주문 푸시는 서버가 알림함에 저장하지 않아 수를 셀 수 없다
    }

    /** 이 계정의 안 읽은 알림을 소리 없이 다시 띄워, 앱 아이콘 숫자가 로그인한 계정의 것이 되게 한다. */
    private suspend fun showUnread() {
        val unread = apiCall { memberApi.getNotifications() }.getOrDefault(emptyList()).filterNot { it.read }
        val latest = unread.firstOrNull() ?: return // 서버가 최신순으로 준다
        notifier.show(latest.title, latest.body, latest.orderId, unread.size, silent = true, roomId = latest.roomId)
    }

    override suspend fun logout(): Result<Unit> {
        // 이 기기의 FCM 토큰을 보내 서버가 이 기기로 가던 푸시만 끊게 한다(같은 계정의 다른 기기는 그대로).
        val result = apiCall { api.logout(LogoutRequest(tokenStore.fcmToken())) }
        tokenStore.clear() // 서버 실패와 상관없이 로컬 세션은 지운다
        return result
    }

    /**
     * 탈퇴에 성공하면 이 기기에 남은 그 회원의 것을 지운다: 세션(토큰·자동 로그인)과 장바구니 사본.
     * 화면을 나가 취소돼도 보낸 요청과 그 뒤의 정리는 끝까지 한다.
     */
    override suspend fun withdraw(password: String): Result<Unit> = withContext(NonCancellable) {
        val member = tokenStore.memberId.value
        apiCall { api.withdraw(WithdrawRequest(password)) }.onSuccess {
            tokenStore.clear() // 세션을 먼저 지워 장바구니 동기화가 지운 사본을 다시 채우지 않게 한다
            if (member != null) cart.get().deleteLocalCopy(member)
        }
    }

    // 아이디·비밀번호 찾기: 서버 Swagger 의 경로·필드와 같다(2026-12-17 대조).
    override suspend fun findEmail(name: String, phone: String) = apiCall { api.findEmail(FindEmailRequest(name, phone)) }
    override suspend fun requestPasswordResetCode(email: String, name: String) =
        apiCall { api.requestPasswordResetCode(PasswordResetCodeRequest(email, name)).expiresInSeconds }
    override suspend fun verifyPasswordResetCode(email: String, code: String) =
        apiCall { api.verifyPasswordResetCode(PasswordResetVerifyRequest(email, code)).resetToken }
    override suspend fun resetPassword(resetToken: String, newPassword: String) =
        apiCall { api.resetPassword(PasswordResetRequest(resetToken, newPassword)) }
}

class RemoteProductRepository @Inject constructor(private val api: ProductApi) : ProductRepository {
    override suspend fun getStores() = apiCall { api.getStores() }
    override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int) =
        apiCall { api.getProducts(storeId, category, keyword, page) }
    override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int, sort: String?) =
        apiCall { api.getProducts(storeId, category, keyword, page, sort = sort) }
    override suspend fun getProduct(productId: Long) = apiCall { api.getProduct(productId) }
}

class RemoteServerCartRepository @Inject constructor(private val api: CartApi) : ServerCartRepository {
    override suspend fun getCart(memberId: Long) = apiCall { api.getCart(TokenOwner(memberId)) }
    override suspend fun setQuantity(memberId: Long, productId: Long, quantity: Int) =
        apiCall { api.setQuantity(TokenOwner(memberId), productId, CartQuantityRequest(quantity)) }
    override suspend fun remove(memberId: Long, productId: Long) = apiCall { api.remove(TokenOwner(memberId), productId) }
}

class RemoteAddressRepository @Inject constructor(private val api: AddressApi) : AddressRepository {
    override suspend fun getAddresses() = apiCall { api.getAddresses() }
    override suspend fun add(request: AddressRequest) = apiCall { api.add(request) }
    override suspend fun update(addressId: Long, request: AddressRequest) = apiCall { api.update(addressId, request) }
    override suspend fun delete(addressId: Long) = apiCall { api.delete(addressId) }
    override suspend fun setDefault(addressId: Long) = apiCall { api.setDefault(addressId) }
}

class RemoteOrderRepository @Inject constructor(private val api: OrderApi) : OrderRepository {
    override suspend fun quote(request: QuoteRequest) = apiCall { api.quote(request) }
    override suspend fun createOrder(request: CreateOrderRequest) = apiCall { api.createOrder(request).orderId }
    override suspend fun getMyOrders() = apiCall { api.getMyOrders(size = ORDER_PAGE_SIZE) }
    override suspend fun getMyOrdersBefore(beforeId: Long) = apiCall { api.getMyOrders(size = ORDER_PAGE_SIZE, beforeId = beforeId) }
    override suspend fun getOrder(orderId: Long) = apiCall { api.getOrder(orderId) }
    // 취소 뒤 화면은 getOrder 로 다시 읽는다(서버가 준 주문을 표시). 응답 본문은 여기서 쓰지 않는다.
    override suspend fun cancelOrder(orderId: Long): Result<Unit> = apiCall { api.cancelOrder(orderId) }.map { }
}

class RemoteReviewRepository @Inject constructor(private val api: ReviewApi) : ReviewRepository {
    override suspend fun getReviews(productId: Long, sort: ReviewSort, page: Int) =
        apiCall { api.getReviews(productId, sort = sort.name, page = page, size = REVIEW_PAGE_SIZE) }
    override suspend fun getReview(productId: Long, reviewId: Long): Result<ReviewDto> {
        var page = 0
        while (true) {
            val res = apiCall { api.getReviews(productId, page = page) }.getOrElse { return Result.failure(it) }
            res.content.firstOrNull { it.id == reviewId }?.let { return Result.success(it) }
            if (res.last || res.content.isEmpty()) return Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
            page++
        }
    }
    override suspend fun createReview(productId: Long, orderItemId: Long, rating: Int, content: String) =
        apiCall { api.createReview(productId, ReviewCreateRequest(orderItemId, rating, content)) }
    override suspend fun updateReview(reviewId: Long, rating: Int, content: String) =
        apiCall { api.updateReview(reviewId, ReviewUpdateRequest(rating, content)) }
    override suspend fun deleteReview(reviewId: Long) = apiCall { api.deleteReview(reviewId) }
}

class RemoteMemberRepository @Inject constructor(
    private val api: MemberApi,
    private val notifier: AccountNotifier,
) : MemberRepository {
    override suspend fun getMe() = apiCall { api.getMe() }
    override suspend fun updateMe(name: String, phone: String) = apiCall { api.updateMe(MemberUpdateRequest(name, phone)) }
    override suspend fun updateNickname(nickname: String) = apiCall { api.updateNickname(NicknameRequest(nickname)) }
    override suspend fun updateProfileImage(jpeg: ByteArray) = apiCall { api.updateProfileImage(profileImagePart(jpeg)) }
    override suspend fun getNotifications() = apiCall { api.getNotifications() }
    override suspend fun markAllNotificationsRead() =
        apiCall { api.markAllNotificationsRead() }.onSuccess { notifier.clear() } // 다 읽었으니 앱 아이콘 숫자도 없앤다
    override suspend fun deleteNotification(notificationId: Long) = apiCall { api.deleteNotification(notificationId) }
    override suspend fun registerFcmToken(token: String) = apiCall { api.updateFcmToken(FcmTokenRequest(token)) }
}

/** 상품 상세에서 한 번에 불러오는 상품평 수. 더 보기를 누르면 다음 쪽을 읽는다. */
private const val REVIEW_PAGE_SIZE = 10
