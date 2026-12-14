package com.bigcart.shopper

import androidx.lifecycle.SavedStateHandle
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.shopper.data.fake.FAKE_LOCKER_TAG
import com.bigcart.shopper.data.fake.FAKE_WRONG_LOCKER_TAG
import com.bigcart.shopper.data.fake.FakeShopperRepository
import com.bigcart.shopper.device.sampleSize
import com.bigcart.shopper.device.toTagUid
import com.bigcart.shopper.ui.home.ShopperHomeViewModel
import com.bigcart.shopper.ui.order.ShopperOrderViewModel
import com.bigcart.shopper.ui.pickup.PickupNfcViewModel
import com.bigcart.shopper.ui.receipt.ReceiptStep
import com.bigcart.shopper.ui.receipt.ReceiptViewModel
import com.bigcart.shopper.ui.receipt.receiptPhotoLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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

/**
 * 쇼퍼 버튼 동작(ViewModel) 테스트. 가짜 서버(FakeShopperRepository)를 상대로
 * "버튼 → API → 서버가 돌려준 주문을 다시 표시" 흐름이 끝까지 이어지는지 본다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShopperActionsTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var repo: FakeShopperRepository

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        repo = FakeShopperRepository()
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private fun orderVm(id: Long) = ShopperOrderViewModel(SavedStateHandle(mapOf("orderId" to id)), repo)
    private fun receiptVm(id: Long) = ReceiptViewModel(SavedStateHandle(mapOf("orderId" to id)), repo)
    private fun nfcVm(id: Long) = PickupNfcViewModel(SavedStateHandle(mapOf("orderId" to id)), repo)

    private fun ShopperOrderViewModel.order(): ShopperOrderDetailDto = (state.value as UiState.Success).data

    /** 실패 안내를 모은다(토스트 자리). 배경 작업은 advanceUntilIdle 이 기다리지 않으므로 바로 받는 디스패처로 모은다. */
    private fun TestScope.collectMessages(flow: kotlinx.coroutines.flow.Flow<String>): MutableList<String> {
        val out = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { flow.collect { out += it } }
        return out
    }

    // ---------------- 주문 화면 ----------------

    @Test fun `수락부터 문 앞 배달 완료까지 서버가 돌려준 상태를 그대로 표시한다`() = runTest(dispatcher) {
        val vm = orderVm(1025)
        vm.load(); advanceUntilIdle()
        assertEquals(OrderStatus.PLACED, vm.order().status)

        vm.accept(); advanceUntilIdle()
        assertEquals(OrderStatus.ASSIGNED, vm.order().status)

        vm.beginLocating()
        assertTrue("위치를 찾는 동안 버튼을 막는다", vm.busy.value)
        vm.arrive(35.9, 128.6); advanceUntilIdle()
        assertEquals(OrderStatus.SHOPPING, vm.order().status)
        assertNotNull(vm.order().arrivedAt)
        assertFalse(vm.busy.value)

        vm.order().items.forEach { vm.pick(it.orderItemId); advanceUntilIdle() }
        assertTrue(vm.order().items.all { it.status == ItemStatus.PICKED })

        // 영수증·결제는 영수증 화면에서. 여기서는 결제된 주문으로 배송을 이어 간다.
        val receipt = receiptVm(1025)
        advanceUntilIdle()
        receipt.onCaptured(ByteArray(1)); receipt.onPicked(listOf(ByteArray(1))); receipt.addSelected()
        receipt.recognize(); advanceUntilIdle()
        val mismatch = (receipt.step.value as ReceiptStep.Result).check.lines.first { !it.matched }
        receipt.editAmount(mismatch); receipt.applyAmount(mismatch.orderAmount); advanceUntilIdle()
        receipt.pay(); advanceUntilIdle()

        vm.load(); advanceUntilIdle()
        assertEquals(OrderStatus.PAID, vm.order().status)
        vm.depart(); advanceUntilIdle()
        assertEquals(OrderStatus.DELIVERING, vm.order().status)
        vm.doorDelivered(ByteArray(8)); advanceUntilIdle()
        assertEquals(OrderStatus.COMPLETED, vm.order().status)
    }

    @Test fun `품절 처리하면 서버가 계산한 환불액을 표시하고 전 품목 품절이면 취소로 바뀐다`() = runTest(dispatcher) {
        val vm = orderVm(1024)
        vm.load(); advanceUntilIdle()
        val pending = vm.order().items.filter { it.status == ItemStatus.PENDING }
        val first = pending.first()
        vm.soldOut(first.orderItemId); advanceUntilIdle()
        assertEquals(ItemStatus.SOLD_OUT, vm.order().items.first { it.orderItemId == first.orderItemId }.status)
        assertTrue(vm.order().refundAmount >= first.price * first.quantity)

        vm.order().items.filter { it.status != ItemStatus.SOLD_OUT }.forEach { vm.soldOut(it.orderItemId); advanceUntilIdle() }
        assertEquals(OrderStatus.CANCELED, vm.order().status)
    }

    @Test fun `지금 상태에서 안 되는 동작은 서버 오류 문구를 띄우고 상태를 바꾸지 않는다`() = runTest(dispatcher) {
        val vm = orderVm(1025)
        val messages = collectMessages(vm.messages)
        vm.load(); advanceUntilIdle()
        vm.depart(); advanceUntilIdle()
        assertEquals(OrderStatus.PLACED, vm.order().status)
        assertEquals(listOf(ApiErrorCode.INVALID_STATUS.message), messages)
        assertFalse(vm.busy.value)
    }

    @Test fun `요청 중에는 같은 버튼을 다시 눌러도 한 번만 보낸다`() = runTest(dispatcher) {
        val vm = orderVm(1024)
        vm.load(); advanceUntilIdle()
        val before = vm.order().refundAmount
        val item = vm.order().items.first { it.status == ItemStatus.PENDING }
        vm.soldOut(item.orderItemId)
        vm.soldOut(item.orderItemId) // busy 라 무시
        advanceUntilIdle()
        assertEquals(before + item.price * item.quantity, vm.order().refundAmount)
    }

    @Test fun `수락한 주문은 새 주문 목록에서 빠지고 내 주문으로 온다`() = runTest(dispatcher) {
        val home = ShopperHomeViewModel(repo)
        orderVm(1026).accept(); advanceUntilIdle()
        home.load(); advanceUntilIdle()
        val data = (home.state.value as UiState.Success).data
        assertTrue(data.available.none { it.id == 1026L })
        assertEquals(OrderStatus.ASSIGNED, data.myOrders.first { it.id == 1026L }.status)
    }

    // ---------------- 영수증 ----------------

    @Test fun `영수증 사진을 모아 인식하고 금액을 고친 뒤 결제 완료까지 간다`() = runTest(dispatcher) {
        // 1024 는 장보는 중. 남은 품목을 담아 둔다.
        val order = orderVm(1024)
        order.load(); advanceUntilIdle()
        order.order().items.filter { it.status == ItemStatus.PENDING }.forEach { order.pick(it.orderItemId); advanceUntilIdle() }

        val vm = receiptVm(1024)
        val messages = collectMessages(vm.messages)
        advanceUntilIdle()
        assertEquals(ReceiptStep.Capture(continued = false), vm.step.value)

        vm.onCaptured(ByteArray(4))
        assertEquals(listOf(receiptPhotoLabel(1)), (vm.step.value as ReceiptStep.Queue).photos.map { it.label })

        // 한 장만으로는 합계가 안 보인다(가짜 서버 규칙) → 일부 누락 화면
        vm.recognize(); advanceUntilIdle()
        assertEquals(ReceiptStep.MissingPart, vm.step.value)

        // 갤러리에서 2장 골라 1장만 추가
        vm.onPicked(listOf(ByteArray(2), ByteArray(3)))
        val gallery = vm.step.value as ReceiptStep.Gallery
        assertTrue(gallery.appending)
        assertTrue(gallery.photos.all { it.selected })
        vm.togglePhoto(1)
        vm.addSelected()
        val queue = vm.step.value as ReceiptStep.Queue
        assertEquals(listOf("1 · 윗부분", "2 · 아랫부분"), queue.photos.map { it.label })

        vm.recognize(); advanceUntilIdle()
        val result = vm.step.value as ReceiptStep.Result
        assertFalse(result.check.allMatched)

        // 불일치 상태에서 결제 완료를 누르면 서버가 거절한다
        vm.pay(); advanceUntilIdle()
        assertEquals(listOf(ApiErrorCode.RECEIPT_MISMATCH.message), messages)
        assertTrue(vm.step.value is ReceiptStep.Result)

        val wrong = result.check.lines.first { !it.matched }
        vm.editAmount(wrong)
        assertEquals(wrong, (vm.step.value as ReceiptStep.Result).editing)
        vm.applyAmount(wrong.orderAmount); advanceUntilIdle()
        val fixed = vm.step.value as ReceiptStep.Result
        assertTrue(fixed.check.allMatched)
        assertNull(fixed.editing)

        vm.pay(); advanceUntilIdle()
        assertEquals(ReceiptStep.Paid, vm.step.value)
        assertEquals(OrderStatus.PAID, (vm.order.value as UiState.Success).data.status)

        var departed = false
        vm.depart { departed = true }; advanceUntilIdle()
        assertTrue(departed)
    }

    @Test fun `영수증 화면의 뒤로 가기는 단계 안에서 먼저 돌아간다`() = runTest(dispatcher) {
        val vm = receiptVm(1024)
        advanceUntilIdle()
        assertFalse("첫 촬영 화면에서는 화면을 닫는다", vm.back())
        vm.onCaptured(ByteArray(1))
        vm.continueCapture()
        assertEquals(ReceiptStep.Capture(continued = true), vm.step.value)
        assertTrue(vm.back())
        assertTrue(vm.step.value is ReceiptStep.Queue)
        vm.onPicked(listOf(ByteArray(1)))
        assertTrue(vm.back())
        assertEquals(1, (vm.step.value as ReceiptStep.Queue).photos.size)
        vm.retake()
        assertEquals(ReceiptStep.Capture(continued = false), vm.step.value)
        assertEquals(0, vm.photoCount)
    }

    // ---------------- NFC ----------------

    @Test fun `다른 보관함 태그면 불일치로 멈추고 다시 태그하면 인증된다`() = runTest(dispatcher) {
        val vm = nfcVm(1019)
        advanceUntilIdle()
        assertTrue(vm.waiting)

        vm.onTag(FAKE_WRONG_LOCKER_TAG); advanceUntilIdle()
        assertTrue(vm.mismatch.value)
        assertFalse("불일치 화면에서는 리더 모드를 끈다", vm.waiting)
        assertNull(vm.result.value)

        vm.retry()
        assertTrue(vm.waiting)
        vm.onTag(FAKE_LOCKER_TAG); advanceUntilIdle()
        val r = vm.result.first { it != null }!!
        assertEquals(1019L, r.orderId)
        assertFalse(vm.waiting)

        val done = orderVm(1019).also { it.load() }
        advanceUntilIdle()
        assertEquals(OrderStatus.COMPLETED, done.order().status)
    }

    @Test fun `인증 중에 또 태그해도 한 번만 보낸다`() = runTest(dispatcher) {
        val vm = nfcVm(1019)
        advanceUntilIdle()
        vm.onTag(FAKE_LOCKER_TAG)
        vm.onTag(FAKE_WRONG_LOCKER_TAG)
        advanceUntilIdle()
        assertNotNull(vm.result.value)
        assertFalse(vm.mismatch.value)
    }

    // ---------------- 순수 함수 ----------------

    @Test fun `NFC 태그 UID 는 16진수 대문자로 보낸다`() {
        assertEquals("04A1FF00", byteArrayOf(0x04, 0xA1.toByte(), 0xFF.toByte(), 0x00).toTagUid())
    }

    @Test fun `업로드 사진은 긴 변이 기준의 2배를 넘지 않게 줄여 읽는다`() {
        assertEquals(1, sampleSize(1200, 900, 1600))
        assertEquals(1, sampleSize(3199, 2000, 1600))
        assertEquals(2, sampleSize(4000, 3000, 1600))
        assertEquals(4, sampleSize(3000, 8000, 1600))
    }
}
