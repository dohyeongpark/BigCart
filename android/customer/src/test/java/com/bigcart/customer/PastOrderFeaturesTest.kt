package com.bigcart.customer

import androidx.lifecycle.SavedStateHandle
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.FindEmailResponse
import com.bigcart.core.network.dto.LoginResponse
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.NotificationDto
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderItemDto
import com.bigcart.core.network.dto.OrderSummaryDto
import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.core.network.dto.ReviewDto
import com.bigcart.core.network.dto.Role
import com.bigcart.core.network.dto.SignupRequest
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.Reorder
import com.bigcart.customer.data.ReorderResult
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartDao
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.repository.AuthRepository
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.data.repository.ReviewRepository
import com.bigcart.customer.ui.mypage.NicknameEditViewModel
import com.bigcart.customer.ui.order.reviewRoute
import com.bigcart.customer.ui.review.ReviewEditViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 지난 주문 동작(재주문 F22 · 상품평 F10~F13)과 닉네임 변경(SCRUM-64). */
@OptIn(ExperimentalCoroutinesApi::class)
class PastOrderFeaturesTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    // ---------- 재주문 ----------

    private val dao = MapCartDao()
    private val cart = CartRepository(dao)
    private fun item(id: Long, qty: Int, status: ItemStatus = ItemStatus.PICKED, orderItemId: Long? = id * 10, reviewId: Long? = null) =
        OrderItemDto(id, "주문 때 이름$id", qty, 1_000, status, orderItemId = orderItemId, reviewId = reviewId)

    private fun reorder(items: List<OrderItemDto>, failure: Map<Long, ApiErrorCode> = emptyMap()) =
        Reorder(OneOrder(items), CurrentProducts(failure), cart, StoreSelection())

    @Test fun `재주문하면 지금 가격으로 담고 이미 있는 상품은 수량만 늘린다`() = runTest(dispatcher) {
        cart.add(1, 1, "지금 이름1", 2_000, 1)
        val r = reorder(listOf(item(1, 2), item(2, 1, ItemStatus.SOLD_OUT)))(7).getOrThrow()
        assertEquals(ReorderResult(added = 2, unavailable = 0), r)
        assertEquals(3, dao.items.value[1]?.quantity)
        assertEquals(1, dao.items.value[2]?.quantity)
        assertEquals(2_000, dao.items.value[2]?.price)
        assertEquals("지금 이름2", dao.items.value[2]?.name)
    }

    @Test fun `지금 팔지 않는 상품은 건너뛰고 알려 준다`() = runTest(dispatcher) {
        val r = reorder(listOf(item(1, 1), item(2, 1)), mapOf(2L to ApiErrorCode.NOT_FOUND))(7).getOrThrow()
        assertEquals(ReorderResult(added = 1, unavailable = 1), r)
        assertNull(dao.items.value[2])
    }

    @Test fun `중간에 네트워크가 끊기면 아무것도 담지 않는다`() = runTest(dispatcher) {
        val r = reorder(listOf(item(1, 1), item(2, 1)), mapOf(2L to ApiErrorCode.NETWORK))(7)
        assertTrue(r.isFailure)
        assertTrue(dao.items.value.isEmpty())
    }

    // ---------- 상품평 ----------

    @Test fun `배달 완료 주문의 담은 품목에만 상품평 버튼이 나온다`() {
        assertNotNull(reviewRoute(OrderStatus.COMPLETED, item(1, 1)))
        assertEquals(5L, reviewRoute(OrderStatus.COMPLETED, item(1, 1, reviewId = 5))?.reviewId)
        assertNull(reviewRoute(OrderStatus.DELIVERING, item(1, 1)))
        assertNull(reviewRoute(OrderStatus.COMPLETED, item(1, 1, ItemStatus.SOLD_OUT)))
        assertNull(reviewRoute(OrderStatus.COMPLETED, item(1, 1, orderItemId = null)))
    }

    private val reviews = RecordingReviews()
    private fun reviewVm(reviewId: Long? = null) = ReviewEditViewModel(
        SavedStateHandle(buildMap { put("productId", 1L); put("productName", "베이글"); put("orderItemId", 10L); put("reviewId", reviewId) }), reviews,
    )

    @Test fun `별점과 내용이 있어야 상품평을 보낸다`() = runTest(dispatcher) {
        val vm = reviewVm()
        vm.save(); advanceUntilIdle()
        assertNotNull(vm.state.value.error)
        vm.onRating(4); vm.onContent("   "); vm.save(); advanceUntilIdle()
        assertNotNull(vm.state.value.error)
        assertTrue(reviews.calls.isEmpty())
        vm.onContent(" 맛있어요 "); vm.save(); advanceUntilIdle()
        assertEquals(listOf("create 1 10 4 맛있어요"), reviews.calls)
        assertTrue(vm.state.value.done)
    }

    @Test fun `수정은 쓴 글을 채워 주고 삭제할 수 있다`() = runTest(dispatcher) {
        val vm = reviewVm(reviewId = 5); advanceUntilIdle()
        assertEquals("예전 글", vm.state.value.content)
        vm.onRating(2); vm.save(); advanceUntilIdle()
        assertEquals("update 5 2 예전 글", reviews.calls.last())
        val vm2 = reviewVm(reviewId = 5); advanceUntilIdle()
        vm2.delete(); advanceUntilIdle()
        assertEquals("delete 5", reviews.calls.last())
    }

    @Test fun `서버가 거절하면 이유를 보여 주고 화면에 남는다`() = runTest(dispatcher) {
        reviews.failure = ApiErrorCode.REVIEW_ALREADY_WRITTEN
        val vm = reviewVm()
        vm.onRating(5); vm.onContent("좋아요"); vm.save(); advanceUntilIdle()
        assertEquals(ApiErrorCode.REVIEW_ALREADY_WRITTEN.message, vm.state.value.error)
        assertFalse(vm.state.value.done)
    }

    // ---------- 닉네임 변경 ----------

    private val members = NicknameMembers("BigMom")
    private val auth = NicknameAuth()

    @Test fun `새 닉네임은 중복 확인을 해야 저장한다`() = runTest(dispatcher) {
        val vm = NicknameEditViewModel(members, auth); advanceUntilIdle()
        assertEquals("BigMom", vm.state.value.input)
        vm.onInput(" 장보기왕 "); vm.save(); advanceUntilIdle()
        assertNull(members.saved)
        vm.check(); advanceUntilIdle()
        assertEquals(true, vm.state.value.available)
        vm.save(); advanceUntilIdle()
        assertEquals("장보기왕", members.saved)
        assertTrue(vm.state.value.done)
    }

    @Test fun `대소문자만 바꾸면 확인 없이 바로 저장한다`() = runTest(dispatcher) {
        val vm = NicknameEditViewModel(members, auth); advanceUntilIdle()
        vm.onInput("bigmom"); vm.check(); vm.save(); advanceUntilIdle()
        assertEquals(0, auth.checks)
        assertEquals("bigmom", members.saved)
    }

    @Test fun `쓰는 닉네임과 글자 수 오류를 알려 준다`() = runTest(dispatcher) {
        val vm = NicknameEditViewModel(members, auth); advanceUntilIdle()
        vm.onInput("빅카트"); vm.check(); advanceUntilIdle()
        assertEquals(false, vm.state.value.available)
        vm.onInput("가"); vm.check(); advanceUntilIdle()
        assertNotNull(vm.state.value.error)
        assertEquals(1, auth.checks)
    }

    @Test fun `확인 뒤에 다른 사람이 먼저 쓰면 중복으로 보여 준다`() = runTest(dispatcher) {
        val vm = NicknameEditViewModel(members, auth); advanceUntilIdle()
        vm.onInput("장보기왕"); vm.check(); advanceUntilIdle()
        members.failure = ApiErrorCode.NICKNAME_DUPLICATED
        vm.save(); advanceUntilIdle()
        assertEquals(false, vm.state.value.available)
        assertFalse(vm.state.value.done)
    }

    // ---------- 가짜 ----------

    private class MapCartDao : CartDao {
        val items = MutableStateFlow<Map<Long, CartItemEntity>>(emptyMap())
        override fun observeAll() = MutableStateFlow(items.value.values.toList())
        override suspend fun getAll() = items.value.values.toList()
        override suspend fun find(productId: Long) = items.value[productId]
        override suspend fun upsert(item: CartItemEntity) { items.value += (item.productId to item) }
        override suspend fun delete(productId: Long) { items.value -= productId }
        override suspend fun clear() { items.value = emptyMap() }
    }

    private class OneOrder(private val items: List<OrderItemDto>) : OrderRepository {
        override suspend fun getOrder(orderId: Long) = Result.success(
            OrderDetailDto(orderId, "코스트코 대구점", OrderStatus.COMPLETED, items = items, itemsAmount = 0, serviceFee = 0, deliveryFee = 0, totalAmount = 0, createdAt = "2026-12-12T10:02:00"),
        )
        override suspend fun quote(request: QuoteRequest): Result<QuoteResponse> = error("안 씀")
        override suspend fun createOrder(request: CreateOrderRequest): Result<Long> = error("안 씀")
        override suspend fun getMyOrders(): Result<List<OrderSummaryDto>> = error("안 씀")
        override suspend fun cancelOrder(orderId: Long): Result<Unit> = error("안 씀")
    }

    private class CurrentProducts(private val failure: Map<Long, ApiErrorCode>) : ProductRepository {
        override suspend fun getProduct(productId: Long): Result<ProductDetailDto> =
            failure[productId]?.let { Result.failure(ApiException(it)) }
                ?: Result.success(ProductDetailDto(productId, "지금 이름$productId", "기타", 2_000))
        override suspend fun getStores(): Result<List<StoreDto>> = error("안 씀")
        override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int): Result<PageResponse<ProductDto>> = error("안 씀")
    }

    private class RecordingReviews : ReviewRepository {
        val calls = mutableListOf<String>()
        var failure: ApiErrorCode? = null
        private fun record(call: String): Result<Unit> {
            calls += call
            return failure?.let { Result.failure(ApiException(it)) } ?: Result.success(Unit)
        }
        override suspend fun getReview(productId: Long, reviewId: Long) = Result.success(ReviewDto(reviewId, "나", 3, "예전 글"))
        override suspend fun createReview(productId: Long, orderItemId: Long, rating: Int, content: String) = record("create $productId $orderItemId $rating $content")
        override suspend fun updateReview(reviewId: Long, rating: Int, content: String) = record("update $reviewId $rating $content")
        override suspend fun deleteReview(reviewId: Long) = record("delete $reviewId")
    }

    private class NicknameMembers(private val current: String?) : MemberRepository {
        var saved: String? = null
        var failure: ApiErrorCode? = null
        override suspend fun getMe() = Result.success(MemberDto(1, "a@b.c", "김민지", "010", Role.CUSTOMER, nickname = current))
        override suspend fun updateNickname(nickname: String): Result<Unit> {
            failure?.let { return Result.failure(ApiException(it)) }
            saved = nickname
            return Result.success(Unit)
        }
        override suspend fun getNotifications(): Result<List<NotificationDto>> = Result.success(emptyList())
        override suspend fun markAllNotificationsRead(): Result<Unit> = Result.success(Unit)
        override suspend fun deleteNotification(notificationId: Long) = Result.success(Unit)
        override suspend fun registerFcmToken(token: String): Result<Unit> = Result.success(Unit)
    }

    private class NicknameAuth : AuthRepository {
        var checks = 0
        override suspend fun isNicknameAvailable(nickname: String): Result<Boolean> { checks++; return Result.success(nickname != "빅카트") }
        override suspend fun signup(request: SignupRequest): Result<Unit> = error("안 씀")
        override suspend fun isEmailAvailable(email: String): Result<Boolean> = error("안 씀")
        override suspend fun login(email: String, password: String, autoLogin: Boolean, expectedRole: Role?): Result<LoginResponse> = error("안 씀")
        override suspend fun logout(): Result<Unit> = error("안 씀")
        override suspend fun findEmail(name: String, phone: String): Result<FindEmailResponse> = error("안 씀")
        override suspend fun requestPasswordResetCode(email: String, name: String): Result<Int> = error("안 씀")
        override suspend fun verifyPasswordResetCode(email: String, code: String): Result<String> = error("안 씀")
        override suspend fun resetPassword(resetToken: String, newPassword: String): Result<Unit> = error("안 씀")
    }
}
