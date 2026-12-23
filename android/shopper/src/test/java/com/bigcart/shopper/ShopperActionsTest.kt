package com.bigcart.shopper

import com.bigcart.shopper.ui.order.needsPickConfirm
import com.bigcart.shopper.data.fake.FakeShopperData
import androidx.lifecycle.SavedStateHandle
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.ReceiptSummaryRequest
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.shopper.data.fake.FakeShopperRepository
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.device.sampleSize
import com.bigcart.shopper.ui.common.formatDayTime
import com.bigcart.shopper.ui.home.ShopperHomeViewModel
import com.bigcart.shopper.ui.order.ShopperOrderViewModel
import com.bigcart.shopper.ui.receipt.ReceiptCheck
import com.bigcart.shopper.ui.receipt.ReceiptLine
import com.bigcart.shopper.ui.receipt.ReceiptStep
import com.bigcart.shopper.ui.receipt.ReceiptViewModel
import com.bigcart.shopper.ui.receipt.receiptPhotoLabel
import com.bigcart.shopper.ui.receipt.toSummaryRequest
import com.bigcart.shopper.receipt.OcrFragment
import com.bigcart.shopper.receipt.ReceiptReader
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
import java.time.LocalDate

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
    private fun receiptVm(id: Long, reader: ReceiptReader = FakeReader(), server: ShopperRepository = repo) =
        ReceiptViewModel(SavedStateHandle(mapOf("orderId" to id)), server, reader)

    /** 영수증 요약 저장만 실패하는 서버. 나머지는 가짜 서버에 맡긴다. */
    private class SummaryFails(delegate: FakeShopperRepository) : ShopperRepository by delegate {
        override suspend fun saveReceiptSummary(orderId: Long, summary: ReceiptSummaryRequest) =
            Result.failure<ShopperOrderDetailDto>(ApiException(ApiErrorCode.INTERNAL_ERROR))
    }

    /** 가짜 서버에 저장된 품목별 영수증 금액(orderItemId → 금액). */
    private suspend fun storedPrices(orderId: Long) = repo.getOrder(orderId).getOrThrow().items.associate { it.orderItemId to it.receiptPrice }

    /**
     * 기기 OCR 대역. 사진 바이트의 첫 값으로 페이지를 고른다(1: 윗부분, 2: 아랫부분+합계). 없는 페이지는 글자 없음.
     * [fail] 이면 OCR 오류를 흉내 낸다.
     */
    private class FakeReader(private val fail: Boolean = false) : ReceiptReader {
        override suspend fun read(image: ByteArray): List<OcrFragment> {
            if (fail) error("ocr failed")
            return pages[image.firstOrNull()?.toInt()].orEmpty()
        }

        companion object {
            private fun row(y: Int, vararg parts: String) = parts.mapIndexed { i, t -> OcrFragment(t, i * 200, y, i * 200 + 150, y + 30) }
            val pages = mapOf(
                1 to row(20, "코스트코 대구점") + row(70, "회원번호 1234567") +
                    row(120, "112233 무항생제 특란30구", "1", "9,490") + row(170, "445566 그릭요거트 1KG", "1", "7,980"),
                2 to row(10, "445566 그릭요거트 1KG", "1", "7,980") + row(60, "778899 우유 2.3L", "2", "7,980") +
                    row(110, "합계", "25,450") + row(160, "카드번호 1234-****-****"),
            )
        }
    }

    /** 결과 화면의 불일치 품목을 모두 직접 확인한다. */
    private fun ReceiptViewModel.confirmAll() {
        (step.value as ReceiptStep.Result).check.lines.filter { !it.matched }.forEach {
            editAmount((step.value as ReceiptStep.Result).check.lines.first { l -> l.orderItemId == it.orderItemId })
            applyAmount(it.orderAmount)
        }
    }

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
        // OCR 이 실패해도 막히지 않는다: 모든 품목을 직접 확인하고 결제한다(영수증은 결제 조건이 아님).
        val receipt = receiptVm(1025, FakeReader(fail = true))
        advanceUntilIdle()
        receipt.onCaptured(ByteArray(1))
        receipt.recognize(); advanceUntilIdle()
        assertTrue((receipt.step.value as ReceiptStep.Result).check.lines.none { it.found })
        receipt.confirmAll()
        receipt.pay(); advanceUntilIdle()
        assertEquals(ReceiptStep.Paid, receipt.step.value)

        vm.load(); advanceUntilIdle()
        assertEquals(OrderStatus.PAID, vm.order().status)
        vm.depart(); advanceUntilIdle()
        assertEquals(OrderStatus.DELIVERING, vm.order().status)
        vm.doorDelivered(ByteArray(8)); advanceUntilIdle()
        assertEquals(OrderStatus.COMPLETED, vm.order().status)
    }

    @Test fun `담음은 일반 주문에서 2개 이상일 때만 수량을 묻는다`() {
        val item = FakeShopperData.myOrders.first { it.id == 1024L }.items.first()
        assertFalse(item.copy(quantity = 1).needsPickConfirm(null))
        assertTrue(item.copy(quantity = 2).needsPickConfirm(null))
        val room = FakeShopperData.splitOrder(OrderStatus.SHOPPING).splitRoom
        assertFalse(item.copy(quantity = 2).needsPickConfirm(room)) // 소분 구매는 1묶음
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

    @Test fun `탭 화면은 진행 중인 주문과 마지막 완료 배달의 상세를 함께 받는다`() = runTest(dispatcher) {
        val home = ShopperHomeViewModel(repo)
        home.load(); advanceUntilIdle()
        val data = (home.state.value as UiState.Success).data
        // 매장 이동(1027)은 탭 카드에 상세가 필요 없어 받지 않는다.
        assertEquals(setOf(1024L, 1021L, 1019L, 1018L, 1012L), data.details.keys)
        assertEquals(1012L, data.recentDelivery?.id)
    }

    @Test fun `완료한 배달 시각은 오늘이면 오늘, 아니면 날짜로 보인다`() {
        val iso = "2026-12-12T18:00:00"
        assertEquals("오늘 오후 6:00", formatDayTime(iso, LocalDate.of(2026, 12, 12)))
        assertEquals("12월 12일 오후 6:00", formatDayTime(iso, LocalDate.of(2026, 12, 13)))
        assertEquals("", formatDayTime(null))
    }

    // ---------------- 영수증 ----------------

    @Test fun `대기 품목이 남은 채 결제 완료를 누르면 서버 오류 문구를 띄운다`() = runTest(dispatcher) {
        val vm = receiptVm(1024)
        val messages = collectMessages(vm.messages)
        advanceUntilIdle()
        vm.onCaptured(byteArrayOf(1)); vm.onPicked(listOf(byteArrayOf(2))); vm.addSelected()
        vm.recognize(); advanceUntilIdle()
        vm.confirmAll()
        vm.pay(); advanceUntilIdle()
        assertTrue(ApiErrorCode.ITEMS_PENDING.message in messages)
        assertTrue(vm.step.value is ReceiptStep.Result)
    }

    @Test fun `영수증을 기기에서 대조하고 불일치 품목을 직접 확인한 뒤 요약을 저장하고 결제 완료까지 간다`() = runTest(dispatcher) {
        // 1024 는 장보는 중. 남은 품목을 담아 둔다.
        val order = orderVm(1024)
        order.load(); advanceUntilIdle()
        order.order().items.filter { it.status == ItemStatus.PENDING }.forEach { order.pick(it.orderItemId); advanceUntilIdle() }

        val reader = FakeReader()
        val vm = receiptVm(1024, reader)
        advanceUntilIdle()
        assertEquals(ReceiptStep.Capture(continued = false), vm.step.value)

        vm.onCaptured(byteArrayOf(1))
        assertEquals(listOf(receiptPhotoLabel(1)), (vm.step.value as ReceiptStep.Queue).photos.map { it.label })

        // 윗부분 한 장에는 합계 줄이 없다 → 일부 누락 화면
        vm.recognize(); advanceUntilIdle()
        assertEquals(ReceiptStep.MissingPart, vm.step.value)

        // 갤러리에서 2장 골라 1장만 추가
        vm.onPicked(listOf(byteArrayOf(2), byteArrayOf(3)))
        val gallery = vm.step.value as ReceiptStep.Gallery
        assertTrue(gallery.appending)
        assertTrue(gallery.photos.all { it.selected })
        vm.togglePhoto(1)
        vm.addSelected()
        val queue = vm.step.value as ReceiptStep.Queue
        assertEquals(listOf("1 · 윗부분", "2 · 아랫부분"), queue.photos.map { it.label })

        vm.recognize(); advanceUntilIdle()
        val result = vm.step.value as ReceiptStep.Result
        assertEquals("겹친 줄은 한 번만 대조하고 수량이 다른 우유만 불일치", 2, result.check.matchedCount)
        assertEquals(25_450, result.check.recognizedTotal)
        assertTrue(result.check.totalFound)
        assertFalse(result.check.allChecked)
        // 대조 금액 기준은 서버 값(상품 금액 − 품절 환불)
        assertEquals(34_440 - 8_990, result.check.orderTotal)

        val wrong = result.check.lines.single { !it.matched }
        assertTrue(wrong.found)
        vm.editAmount(wrong)
        assertEquals(wrong, (vm.step.value as ReceiptStep.Result).editing)
        // 쇼퍼가 영수증을 보고 읽힌 값(7,980)과 다른 금액을 적는다.
        vm.applyAmount(7_380)
        val fixed = vm.step.value as ReceiptStep.Result
        assertTrue(fixed.check.allChecked)
        assertTrue(fixed.check.lines.single { it.orderItemId == wrong.orderItemId }.confirmed)
        assertEquals("직접 확인은 기기 대조 일치 수를 바꾸지 않는다", 2, fixed.check.matchedCount)
        assertNull(fixed.editing)

        vm.pay(); advanceUntilIdle()
        assertEquals(ReceiptStep.Paid, vm.step.value)
        val paid = (vm.order.value as UiState.Success).data
        assertEquals(OrderStatus.PAID, paid.status)
        val stored = repo.getOrder(1024).getOrThrow()
        assertEquals(2, stored.receiptMatchCount)
        assertEquals(25_450, stored.receiptTotal)
        // 특란·요거트는 영수증에서 읽은 금액, 우유는 쇼퍼가 적은 금액. 품절된 베이글(4)은 금액이 없다.
        assertEquals(mapOf(1L to 9_490, 2L to 7_980, 3L to 7_380, 4L to null), storedPrices(1024))

        var departed = false
        vm.depart { departed = true }; advanceUntilIdle()
        assertTrue(departed)
    }

    @Test fun `합계 줄을 못 읽어도 합계 없이 품목 대조로 넘어가 결제할 수 있다`() = runTest(dispatcher) {
        val order = orderVm(1024)
        order.load(); advanceUntilIdle()
        order.order().items.filter { it.status == ItemStatus.PENDING }.forEach { order.pick(it.orderItemId); advanceUntilIdle() }

        val vm = receiptVm(1024)
        advanceUntilIdle()
        vm.onCaptured(byteArrayOf(1))
        vm.recognize(); advanceUntilIdle()
        assertEquals(ReceiptStep.MissingPart, vm.step.value)
        vm.skipTotal()
        val check = (vm.step.value as ReceiptStep.Result).check
        assertFalse(check.totalFound)
        assertEquals("합계가 없으면 읽은 품목 금액을 더한다", 9_490 + 7_980, check.recognizedTotal)
        // 윗부분에 없는 우유는 영수증에서 금액을 못 찾아 0 으로 확인한다.
        val milk = check.lines.single { !it.found }
        vm.editAmount(milk)
        vm.applyAmount(0)
        vm.pay(); advanceUntilIdle()
        assertEquals(ReceiptStep.Paid, vm.step.value)
        val stored = repo.getOrder(1024).getOrThrow()
        assertNull("합계를 못 읽었으면 인식 합계는 보내지 않는다", stored.receiptTotal)
        assertEquals(2, stored.receiptMatchCount)
        assertEquals("못 읽은 우유(3)는 금액 없이 저장한다", mapOf(1L to 9_490, 2L to 7_980, 3L to null, 4L to null), storedPrices(1024))
    }

    @Test fun `영수증 요약 저장이 실패해도 안내만 띄우고 결제 완료까지 간다`() = runTest(dispatcher) {
        val order = orderVm(1024)
        order.load(); advanceUntilIdle()
        order.order().items.filter { it.status == ItemStatus.PENDING }.forEach { order.pick(it.orderItemId); advanceUntilIdle() }

        val vm = receiptVm(1024, server = SummaryFails(repo))
        val messages = collectMessages(vm.messages)
        advanceUntilIdle()
        vm.onCaptured(byteArrayOf(1)); vm.onPicked(listOf(byteArrayOf(2))); vm.addSelected()
        vm.recognize(); advanceUntilIdle()
        vm.confirmAll()
        vm.pay(); advanceUntilIdle()

        assertEquals(ReceiptStep.Paid, vm.step.value)
        assertEquals(listOf("영수증 확인 결과를 저장하지 못했어요. 결제는 그대로 진행해요."), messages)
        val stored = repo.getOrder(1024).getOrThrow()
        assertEquals(OrderStatus.PAID, stored.status)
        assertNull(stored.receiptMatchCount)
    }

    /** 1024 의 요거트(2)만 [quantity] 개 주문한 것으로 바꾼 서버. */
    private class YogurtOrdered(private val delegate: FakeShopperRepository, private val quantity: Int) : ShopperRepository by delegate {
        override suspend fun getOrder(orderId: Long) = delegate.getOrder(orderId).map { o ->
            o.copy(items = o.items.map { if (it.orderItemId == 2L) it.copy(quantity = quantity, status = ItemStatus.PICKED) else it })
        }
    }

    private fun TestScope.recognized(quantity: Int): ReceiptViewModel {
        val vm = receiptVm(1024, server = YogurtOrdered(repo, quantity))
        advanceUntilIdle()
        vm.onCaptured(byteArrayOf(1)); vm.onPicked(listOf(byteArrayOf(2))); vm.addSelected()
        vm.recognize(); advanceUntilIdle()
        return vm
    }

    @Test fun `주문은 2개인데 영수증에 1개면 수량 부족으로 표시하고 결제를 막는다`() = runTest(dispatcher) {
        val check = (recognized(quantity = 2).step.value as ReceiptStep.Result).check
        val short = check.lines.single { it.short }
        assertEquals(2L, short.orderItemId)
        assertEquals(2, short.orderQuantity)
        assertEquals(1, short.quantity)
        assertFalse(check.allChecked)
    }

    @Test fun `수량이 같거나 영수증이 더 많거나 못 찾은 품목은 수량 부족이 아니다`() = runTest(dispatcher) {
        // 우유는 주문 1개, 영수증 2개라 불일치지만 부족은 아니다.
        val check = (recognized(quantity = 1).step.value as ReceiptStep.Result).check
        assertTrue(check.lines.none { it.short })

        // 윗부분만 찍으면 우유를 못 찾는다. 개수를 모르므로 부족으로 보지 않는다.
        val vm = receiptVm(1024, server = YogurtOrdered(repo, 2))
        advanceUntilIdle()
        vm.onCaptured(byteArrayOf(1))
        vm.recognize(); advanceUntilIdle()
        vm.skipTotal()
        assertEquals(listOf(2L), (vm.step.value as ReceiptStep.Result).check.lines.filter { it.short }.map { it.orderItemId })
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

    // ---------------- 순수 함수 ----------------

    private fun receiptCheck(vararg lines: ReceiptLine, matchedCount: Int, total: Int, totalFound: Boolean) =
        ReceiptCheck(lines.toList(), matchedCount, total, orderTotal = 25_450, soldOutText = null, totalFound = totalFound)

    @Test fun `영수증 요약에는 읽은 금액과 직접 적은 금액만 품목별로 담는다`() {
        val summary = receiptCheck(
            ReceiptLine("특란", 9_490, 9_490, matched = true, orderItemId = 1),
            ReceiptLine("요거트", 0, 7_980, matched = false, orderItemId = 2, found = false),
            ReceiptLine("우유", 7_380, 7_980, matched = false, orderItemId = 3, found = false, confirmed = true),
            matchedCount = 1, total = 25_450, totalFound = true,
        ).toSummaryRequest()
        assertEquals(ReceiptSummaryRequest(matchedCount = 1, recognizedTotal = 25_450, itemPrices = mapOf(1L to 9_490, 3L to 7_380)), summary)
    }

    @Test fun `합계 줄을 못 읽었으면 영수증 요약에 합계를 넣지 않는다`() {
        val summary = receiptCheck(
            ReceiptLine("특란", 9_490, 9_490, matched = true, orderItemId = 1),
            matchedCount = 1, total = 9_490, totalFound = false,
        ).toSummaryRequest()
        assertNull(summary.recognizedTotal)
        assertEquals(mapOf(1L to 9_490), summary.itemPrices)
    }

    @Test fun `영수증을 하나도 못 읽어도 일치 0 개로 요약을 만든다`() {
        val summary = receiptCheck(
            ReceiptLine("특란", 0, 9_490, matched = false, orderItemId = 1, found = false),
            ReceiptLine("요거트", 0, 7_980, matched = false, orderItemId = 2, found = false),
            matchedCount = 0, total = 0, totalFound = false,
        ).toSummaryRequest()
        assertEquals(ReceiptSummaryRequest(matchedCount = 0), summary)
    }

    @Test fun `업로드 사진은 긴 변이 기준의 2배를 넘지 않게 줄여 읽는다`() {
        assertEquals(1, sampleSize(1200, 900, 1600))
        assertEquals(1, sampleSize(3199, 2000, 1600))
        assertEquals(2, sampleSize(4000, 3000, 1600))
        assertEquals(4, sampleSize(3000, 8000, 1600))
    }
}
