package com.bigcart.customer

import com.bigcart.core.fcm.FcmEvent
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.fake.FakeGroupBuyData
import com.bigcart.customer.data.fake.FakeGroupBuyRepository
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.groupbuy.SplitOrderViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 참여한 소분 구매가 다 모이면 접수되고, 일반 주문과 같은 단계마다 알림이 온다. */
@OptIn(ExperimentalCoroutinesApi::class)
class SplitOrderTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private object NoProducts : ProductRepository {
        override suspend fun getStores(): Result<List<StoreDto>> = error("쓰지 않음")
        override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int): Result<PageResponse<ProductDto>> = error("쓰지 않음")
        override suspend fun getProduct(productId: Long): Result<ProductDetailDto> = error("쓰지 않음")
    }

    private fun ramen(quantity: Int) = mapOf(FakeGroupBuyData.ramen.id to quantity)
    private val pushed = mutableListOf<FcmEvent>()
    private fun TestScope.repo() = FakeGroupBuyRepository(NoProducts, { pushed += it }).also { it.serverScope = backgroundScope }

    private suspend fun FakeGroupBuyRepository.join(quantity: Int) {
        putSmallCart(1, ramen(quantity)).getOrThrow()
        placeSmallOrder("대구", LatLng(35.9, 128.6)).getOrThrow()
    }

    private fun TestScope.step() { advanceTimeBy(FakeGroupBuyData.STEP_MS); runCurrent() }

    @Test fun fullRoomIsPlacedThenNotifiesEveryStep() = runTest(dispatcher) {
        val repo = repo()
        repo.join(8) // 4 + 8 = 12
        assertTrue(pushed.isEmpty())
        assertTrue(repo.splitOrder(1).isFailure)
        step()
        assertEquals("소분 구매가 접수됐어요", pushed.single().title)
        assertEquals(1L, pushed.single().roomId)
        assertEquals(OrderStatus.PLACED, repo.room(1).getOrThrow().orderStatus)
        // 접수된 뒤에는 수량을 바꿀 수 없다.
        assertTrue(repo.changeMyQuantity(1, ramen(2)).isFailure)

        val vm = SplitOrderViewModel(1, repo)
        vm.load(); runCurrent()
        assertEquals(OrderStatus.PLACED, (vm.state.value as UiState.Success).data.status)

        repeat(5) { step() }
        assertEquals(OrderStatus.progressSteps.size, pushed.size)
        repo.splitOrder(1).getOrThrow().let {
            assertEquals(OrderStatus.COMPLETED, it.status)
            assertEquals(ItemStatus.PICKED, it.items.single().status)
            assertEquals(8, it.items.single().quantity)
            assertEquals(repo.quote(1, ramen(8)).getOrThrow().total, it.totalAmount)
        }
        repeat(3) { step() }
        assertEquals(6, pushed.size)
    }

    @Test fun notFullRoomIsNotPlaced() = runTest(dispatcher) {
        val repo = repo()
        repo.join(3)
        repeat(3) { step() }
        assertTrue(pushed.isEmpty())
        assertNull(repo.room(1).getOrThrow().orderStatus)
    }

    /** 다 모이면 바로 모집이 끝나 수량을 줄일 수 없고, 접수는 한 번만 된다. */
    @Test fun fullRoomCannotBeReducedAndIsPlacedOnce() = runTest(dispatcher) {
        val repo = repo()
        repo.join(5)
        repo.changeMyQuantity(1, ramen(8)).getOrThrow()
        assertTrue(repo.changeMyQuantity(1, ramen(5)).isFailure)
        repeat(8) { step() }
        assertEquals(6, pushed.size)
    }
}
