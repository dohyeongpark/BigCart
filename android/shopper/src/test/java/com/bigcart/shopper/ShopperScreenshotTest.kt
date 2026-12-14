package com.bigcart.shopper

import androidx.compose.runtime.Composable
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.network.dto.PickupVerifyResponse
import com.bigcart.shopper.data.fake.FakeShopperData
import com.bigcart.shopper.device.NfcAvailability
import com.bigcart.shopper.ui.main.ShopperMainContent
import com.bigcart.core.designsystem.ShopperTab
import com.bigcart.shopper.ui.home.ShopperHomeData
import com.bigcart.shopper.ui.order.ShopperOrderContent
import com.bigcart.shopper.ui.pending.ShopperPendingScreen
import com.bigcart.shopper.ui.pickup.PickupNfcContent
import com.bigcart.shopper.ui.receipt.FakeReceiptData
import com.bigcart.shopper.ui.receipt.ReceiptContent
import com.bigcart.shopper.ui.receipt.ReceiptStep
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import org.junit.Rule
import org.junit.Test

/**
 * 쇼퍼 화면 PNG(피그마 비교용). 기능 코드는 건드리지 않고 상태 없는 Content 함수에 가짜 데이터를 넣는다.
 * 실행: ./gradlew :shopper:recordPaparazziDebug → shopper/src/test/snapshots/images
 */
class ShopperScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    private fun shot(name: String, content: @Composable () -> Unit) =
        paparazzi.snapshot(name) { BigCartTheme { content() } }

    private fun order(id: Long) = (FakeShopperData.myOrders + FakeShopperData.available).first { it.id == id }

    private val homeData = ShopperHomeData(
        myOrders = FakeShopperData.myOrders.map(FakeShopperData::summary),
        available = FakeShopperData.available.map(FakeShopperData::summary),
    )

    @Test fun home() = shot("home") { ShopperMainContent(ShopperTab.Today, UiState.Success(homeData), {}, {}, {}) }
    @Test fun home_empty() = shot("home_empty") { ShopperMainContent(ShopperTab.Today, UiState.Success(ShopperHomeData(emptyList(), emptyList())), {}, {}, {}) }
    @Test fun home_loading() = shot("home_loading") { ShopperMainContent(ShopperTab.Today, UiState.Loading, {}, {}, {}) }
    @Test fun home_error() = shot("home_error") { ShopperMainContent(ShopperTab.Today, UiState.Error("네트워크 연결을 확인해 주세요."), {}, {}, {}) }

    @Test fun tab_picking() = shot("tab_picking") { ShopperMainContent(ShopperTab.Picking, UiState.Success(homeData), {}, {}, {}) }
    @Test fun tab_picking_empty() = shot("tab_picking_empty") { ShopperMainContent(ShopperTab.Picking, UiState.Success(ShopperHomeData(emptyList(), emptyList())), {}, {}, {}) }
    @Test fun tab_delivery() = shot("tab_delivery") { ShopperMainContent(ShopperTab.Delivery, UiState.Success(homeData), {}, {}, {}) }
    @Test fun tab_delivery_empty() = shot("tab_delivery_empty") { ShopperMainContent(ShopperTab.Delivery, UiState.Success(ShopperHomeData(emptyList(), emptyList())), {}, {}, {}) }
    @Test fun tab_my() = shot("tab_my") { ShopperMainContent(ShopperTab.My, UiState.Success(homeData), {}, {}, {}) }

    @Test fun order_placed() = shot("order_placed") { ShopperOrderContent(order(1025), onBack = {}) }
    @Test fun order_placed_pickup() = shot("order_placed_pickup") { ShopperOrderContent(order(1026), onBack = {}) }
    @Test fun order_assigned() = shot("order_assigned") { ShopperOrderContent(order(1027), onBack = {}) }
    @Test fun order_shopping() = shot("order_shopping") { ShopperOrderContent(order(1024), onBack = {}) }
    @Test fun order_paid() = shot("order_paid") { ShopperOrderContent(order(1021), onBack = {}) }
    @Test fun order_delivering_pickup() = shot("order_delivering_pickup") { ShopperOrderContent(order(1019), onBack = {}) }
    @Test fun order_delivering_door() = shot("order_delivering_door") { ShopperOrderContent(order(1018), onBack = {}) }
    @Test fun order_completed() = shot("order_completed") { ShopperOrderContent(order(1012), onBack = {}) }

    @Test fun pickupNfc_waiting() = shot("pickupNfc_waiting") { PickupNfcContent(order(1019), null, {}, {}) }
    @Test fun pickupNfc_done() = shot("pickupNfc_done") {
        PickupNfcContent(order(1019), PickupVerifyResponse(1019, "A-03 보관함", "한지우", "2026-12-12T18:02:00"), {}, {})
    }

    @Test fun pending() = shot("pending") { ShopperPendingScreen(onLogout = {}) }

    // ---------------- 피그마 picking · nfc · receipt 화면 ----------------

    /** 피그마 pickingReadyScreen: 남은 품목 없음 → "영수증 사진 추가". 표시만 확인하려고 우유를 담음으로 바꾼 가짜 주문. */
    private val readyOrder get() = order(1024).let { o ->
        o.copy(items = o.items.map { if (it.status == ItemStatus.PENDING) it.copy(status = ItemStatus.PICKED) else it })
    }

    @Test fun picking_ready() = shot("picking_ready") { ShopperOrderContent(readyOrder, onBack = {}) }
    @Test fun picking_soldOutConfirm() = shot("picking_soldOutConfirm") { ShopperOrderContent(order(1024), onBack = {}, initialSoldOutConfirm = 3) }

    @Test fun pickupNfc_mismatch() = shot("pickupNfc_mismatch") { PickupNfcContent(order(1019), null, {}, {}, mismatch = true) }
    @Test fun pickupNfc_nfcOff() = shot("pickupNfc_nfcOff") { PickupNfcContent(order(1019), null, {}, {}, nfc = NfcAvailability.Disabled) }
    @Test fun pickupNfc_verifying() = shot("pickupNfc_verifying") { PickupNfcContent(order(1019), null, {}, {}, verifying = true) }
    @Test fun pickupNfc_debugTags() = shot("pickupNfc_debugTags") {
        PickupNfcContent(order(1019), null, {}, {}, nfc = NfcAvailability.Unsupported, onTestTag = {})
    }
    @Test fun tab_my_settlement() = shot("tab_my_settlement") {
        ShopperMainContent(ShopperTab.My, UiState.Success(homeData), {}, {}, {}, initialSettlementOpen = true)
    }
    @Test fun order_busy() = shot("order_busy") { ShopperOrderContent(order(1027), onBack = {}, busy = true) }

    private fun receipt(name: String, step: ReceiptStep, o: ShopperOrderDetailDto = order(1024)) =
        shot(name) { ReceiptContent(o, step, onBack = {}) }

    private val r = FakeReceiptData
    @Test fun receipt_capture() = receipt("receipt_capture", ReceiptStep.Capture(continued = false))
    @Test fun receipt_captureNext() = receipt("receipt_captureNext", ReceiptStep.Capture(continued = true))
    @Test fun receipt_galleryMulti() = receipt(
        "receipt_galleryMulti", ReceiptStep.Gallery(listOf(r.upper.copy(selected = true), r.lower.copy(selected = true)), appending = false),
    )
    @Test fun receipt_galleryAppend() = receipt(
        "receipt_galleryAppend", ReceiptStep.Gallery(listOf(r.lower.copy(selected = true), r.extra), appending = true),
    )
    @Test fun receipt_queue1() = receipt("receipt_queue1", ReceiptStep.Queue(listOf(r.upper)))
    @Test fun receipt_queue2() = receipt("receipt_queue2", ReceiptStep.Queue(listOf(r.upper, r.lower)))
    @Test fun receipt_queue3() = receipt("receipt_queue3", ReceiptStep.Queue(listOf(r.upper, r.lower, r.extra)))
    @Test fun receipt_result() = receipt("receipt_result", ReceiptStep.Result(r.matched))
    @Test fun receipt_mismatch() = receipt("receipt_mismatch", ReceiptStep.Result(r.mismatch))
    @Test fun receipt_amountEdit() = receipt("receipt_amountEdit", ReceiptStep.Result(r.mismatch, editing = r.mismatch.lines.last()))
    @Test fun receipt_missingPart() = receipt("receipt_missingPart", ReceiptStep.MissingPart)
    /** 서버가 PAID 로 바꾼 뒤라고 가정한 가짜 주문(금액은 피그마 예시 값). */
    @Test fun receipt_paid() = receipt(
        "receipt_paid", ReceiptStep.Paid,
        readyOrder.copy(status = OrderStatus.PAID, paidAmount = 25_450, lockerName = "수성 픽업존 · A-03 보관함"),
    )
}
