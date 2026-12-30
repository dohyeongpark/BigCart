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
import com.bigcart.core.network.dto.MyReviewDto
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
import com.bigcart.core.network.dto.CartRule
import com.bigcart.customer.data.Reorder
import com.bigcart.customer.data.cart.CART_FULL_MESSAGE
import com.bigcart.customer.data.ReorderResult
import com.bigcart.customer.data.repository.AuthRepository
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.data.repository.ReviewRepository
import com.bigcart.customer.ui.mypage.NicknameEditViewModel
import com.bigcart.customer.ui.order.reviewDeadlineNote
import com.bigcart.customer.ui.order.reviewRoute
import com.bigcart.customer.ui.review.ReviewEditViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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

    private val cart = offlineCart()
    private fun item(id: Long, qty: Int, status: ItemStatus = ItemStatus.PICKED, orderItemId: Long? = id * 10, reviewId: Long? = null) =
        OrderItemDto(id, "주문 때 이름$id", qty, 1_000, status, orderItemId = orderItemId, reviewId = reviewId)

    private fun reorder(items: List<OrderItemDto>, failure: Map<Long, ApiErrorCode> = emptyMap()) =
        Reorder(OneOrder(items), CurrentProducts(failure), cart)

    @Test fun `재주문하면 지금 가격으로 담고 이미 있는 상품은 수량만 늘린다`() = runTest(dispatcher) {
        cart.add(1, "지금 이름1", 2_000, 1)
        val r = reorder(listOf(item(1, 2), item(2, 1, ItemStatus.SOLD_OUT)))(7).getOrThrow()
        assertEquals(ReorderResult(added = 2, unavailable = 0), r)
        assertEquals(mapOf(1L to 3, 2L to 1), cart.quantities())
        val added = cart.items.first().first { it.productId == 2L }
        assertEquals(2_000, added.price)
        assertEquals("지금 이름2", added.name)
    }

    @Test fun `지금 팔지 않는 상품은 건너뛰고 알려 준다`() = runTest(dispatcher) {
        val r = reorder(listOf(item(1, 1), item(2, 1)), mapOf(2L to ApiErrorCode.NOT_FOUND))(7).getOrThrow()
        assertEquals(ReorderResult(added = 1, unavailable = 1), r)
        assertEquals(mapOf(1L to 1), cart.quantities())
    }

    @Test fun `중간에 네트워크가 끊기면 아무것도 담지 않는다`() = runTest(dispatcher) {
        val r = reorder(listOf(item(1, 1), item(2, 1)), mapOf(2L to ApiErrorCode.NETWORK))(7)
        assertTrue(r.isFailure)
        assertTrue(cart.quantities().isEmpty())
    }

    @Test fun `장바구니가 가득 차면 새 상품은 담지 않고 이미 있는 상품의 수량만 늘린 뒤 알려 준다`() = runTest(dispatcher) {
        (1L..CartRule.MAX_KINDS).forEach { cart.add(it, "지금 이름$it", 2_000, 1) }
        val r = reorder(listOf(item(1, 2), item(900, 1), item(901, 1)))(7).getOrThrow()
        assertEquals(ReorderResult(added = 1, unavailable = 0, full = 2), r)
        assertEquals("상품 1개를 담았어요. $CART_FULL_MESSAGE", r.message)
        assertEquals(CartRule.MAX_KINDS, cart.quantities().size)
        assertEquals(3, cart.quantities()[1L])
        assertEquals(CART_FULL_MESSAGE, ReorderResult(added = 0, unavailable = 1, full = 2).message)
    }

    // ---------- 상품평 ----------

    @Test fun `배달 완료 주문의 담은 품목에만 상품평 버튼이 나온다`() {
        assertNotNull(reviewRoute(OrderStatus.COMPLETED, item(1, 1)))
        assertEquals(5L, reviewRoute(OrderStatus.COMPLETED, item(1, 1, reviewId = 5))?.reviewId)
        assertNull(reviewRoute(OrderStatus.DELIVERING, item(1, 1)))
        assertNull(reviewRoute(OrderStatus.COMPLETED, item(1, 1, ItemStatus.SOLD_OUT)))
        assertNull(reviewRoute(OrderStatus.COMPLETED, item(1, 1, orderItemId = null)))
    }

    @Test fun `서버가 쓰기 기한이 지났다고 하면 안 쓴 품목의 버튼을 숨기고 쓴 글은 그대로 연다`() {
        val open = item(1, 1).copy(reviewableUntil = "2026-12-28", reviewable = true)
        val expired = item(1, 1).copy(reviewableUntil = "2026-12-28", reviewable = false)
        assertEquals("2026-12-28", reviewRoute(OrderStatus.COMPLETED, open)?.writableUntil)
        assertNull(reviewRoute(OrderStatus.COMPLETED, expired))
        // 이미 쓴 글은 기한이 지나도 연다(지우기는 기한이 없고, 고칠 수 있는지는 그 화면이 서버에 묻는다)
        assertEquals(5L, reviewRoute(OrderStatus.COMPLETED, expired.copy(reviewId = 5))?.reviewId)
        // 기한을 주지 않는 옛 서버(reviewable 이 없다)에서는 전처럼 버튼을 보여 준다
        assertNotNull(reviewRoute(OrderStatus.COMPLETED, item(1, 1)))
    }

    @Test fun `기한 안내는 서버가 준 날짜와 판단을 문구로만 옮긴다`() {
        val open = item(1, 1).copy(reviewableUntil = "2026-12-28", reviewable = true)
        assertEquals("12월 28일까지 상품평을 쓸 수 있어요", reviewDeadlineNote(OrderStatus.COMPLETED, open))
        assertEquals("상품평을 쓸 수 있는 기간(12월 28일까지)이 지났어요", reviewDeadlineNote(OrderStatus.COMPLETED, open.copy(reviewable = false)))
        assertNull(reviewDeadlineNote(OrderStatus.COMPLETED, open.copy(reviewId = 5)))          // 이미 썼다
        assertNull(reviewDeadlineNote(OrderStatus.DELIVERING, open))                            // 아직 못 받았다
        assertNull(reviewDeadlineNote(OrderStatus.COMPLETED, item(1, 1, ItemStatus.SOLD_OUT)))  // 받지 않은 품목
        assertNull(reviewDeadlineNote(OrderStatus.COMPLETED, item(1, 1)))                       // 서버가 기한을 주지 않음
    }

    private val reviews = RecordingReviews()
    private fun reviewVm(reviewId: Long? = null, writableUntil: String? = null) = ReviewEditViewModel(
        SavedStateHandle(buildMap {
            put("productId", 1L); put("productName", "베이글"); put("orderItemId", 10L); put("reviewId", reviewId)
            put("writableUntil", writableUntil)
        }), reviews,
    )

    @Test fun `쓰기 화면은 서버가 준 마지막 날을 알려 주고 수정 화면은 고칠 수 있는 날을 알려 준다`() = runTest(dispatcher) {
        assertEquals("12월 28일까지 쓸 수 있어요.", reviewVm(writableUntil = "2026-12-28").state.value.deadlineNote)
        assertNull(reviewVm().state.value.deadlineNote)
        val vm = reviewVm(reviewId = 5); advanceUntilIdle()
        assertTrue(vm.state.value.editable)
        assertEquals("2월 26일까지 고칠 수 있어요. 지우기는 언제든 할 수 있어요.", vm.state.value.deadlineNote)
    }

    @Test fun `고치기 기한이 지난 글은 고치지 못하고 지울 수만 있다`() = runTest(dispatcher) {
        reviews.editable = false
        val vm = reviewVm(reviewId = 5); advanceUntilIdle()
        assertFalse(vm.state.value.editable)
        assertFalse(vm.state.value.canSave)
        assertEquals("고칠 수 있는 기간(2월 26일까지)이 지났어요. 지우기만 할 수 있어요.", vm.state.value.deadlineNote)
        vm.onRating(1); vm.onContent("바꾼 글"); vm.save(); advanceUntilIdle()
        assertEquals(3, vm.state.value.rating)
        assertEquals("예전 글", vm.state.value.content)
        assertTrue(reviews.calls.isEmpty())
        vm.delete(); advanceUntilIdle()
        assertEquals(listOf("delete 5"), reviews.calls)
    }

    @Test fun `화면을 연 뒤에 고치기 기한이 지나면 서버 답에 맞춰 입력을 잠근다`() = runTest(dispatcher) {
        val vm = reviewVm(reviewId = 5); advanceUntilIdle()
        reviews.failure = ApiErrorCode.REVIEW_EDIT_EXPIRED
        vm.onRating(2); vm.save(); advanceUntilIdle()
        assertFalse(vm.state.value.editable)
        assertEquals(ApiErrorCode.REVIEW_EDIT_EXPIRED.message, vm.state.value.error)
        assertFalse(vm.state.value.done)
    }

    @Test fun `줄을 정리해 보내고 20줄을 넘으면 보내지 않는다`() = runTest(dispatcher) {
        val vm = reviewVm()
        vm.onRating(5); vm.onContent("첫 줄  \r\n\n\n\n둘째\t줄\u200B\n"); vm.save(); advanceUntilIdle()
        assertEquals(listOf("create 1 10 5 첫 줄\n\n둘째 줄"), reviews.calls)

        val vm2 = reviewVm()
        vm2.onRating(5); vm2.onContent("줄\n".repeat(20) + "줄"); vm2.save(); advanceUntilIdle()
        assertNotNull(vm2.state.value.error)
        assertEquals(1, reviews.calls.size)
    }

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
        /** 서버가 내려 준 "고칠 수 있는지". 기한이 지난 글을 흉내 낼 때 false 로 둔다. */
        var editable = true
        override suspend fun getReview(reviewId: Long) =
            Result.success(MyReviewDto(reviewId, productId = 1, rating = 3, content = "예전 글", editableUntil = "2027-02-26", editable = editable))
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
