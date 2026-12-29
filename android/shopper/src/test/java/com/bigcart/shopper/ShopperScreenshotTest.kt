package com.bigcart.shopper

import androidx.compose.runtime.Composable
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.UiState
import com.bigcart.shopper.data.fake.FakeShopperData
import com.bigcart.shopper.data.fake.FakeSplitDeliveryData
import com.bigcart.shopper.data.repository.SplitDelivery
import com.bigcart.shopper.device.arrivalInfo
import com.bigcart.shopper.ui.main.DeliveryPurchaseTab
import com.bigcart.shopper.ui.main.ShopperMainContent
import com.bigcart.shopper.ui.main.SplitDeliveryUi
import com.bigcart.core.designsystem.ShopperTab
import com.bigcart.shopper.ui.home.ShopperBell
import com.bigcart.shopper.ui.home.ShopperHomeData
import com.bigcart.shopper.ui.order.ShopperOrderContent
import com.bigcart.shopper.ui.pending.ShopperApproval
import com.bigcart.shopper.ui.pending.ShopperPendingContent
import com.bigcart.shopper.ui.receipt.FakeReceiptData
import com.bigcart.shopper.ui.receipt.ReceiptContent
import com.bigcart.shopper.ui.receipt.ReceiptStep
import com.bigcart.shopper.ui.settlement.SettlementContent
import com.bigcart.shopper.ui.completed.CompletedDeliveriesContent
import com.bigcart.core.network.dto.SettlementPeriod
import com.bigcart.core.network.dto.ShopperSettlementDto
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.MembershipRenewalDto
import com.bigcart.core.network.dto.MembershipRevocationDto
import com.bigcart.core.network.dto.MembershipStatusDto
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
        details = FakeShopperData.details,
    )

    @Test fun home() = shot("home") { ShopperMainContent(ShopperTab.Today, UiState.Success(homeData), {}, {}, {}) }
    @Test fun home_empty() = shot("home_empty") { ShopperMainContent(ShopperTab.Today, UiState.Success(ShopperHomeData(emptyList(), emptyList())), {}, {}, {}) }
    @Test fun home_loading() = shot("home_loading") { ShopperMainContent(ShopperTab.Today, UiState.Loading, {}, {}, {}) }
    @Test fun home_error() = shot("home_error") { ShopperMainContent(ShopperTab.Today, UiState.Error("네트워크 연결을 확인해 주세요."), {}, {}, {}) }

    @Test fun tab_new() = shot("tab_new") { ShopperMainContent(ShopperTab.NewDelivery, UiState.Success(homeData), {}, {}, {}, bell = ShopperBell(hasUnread = true)) }
    /** 일반 구매와 소분 구매가 섞인 새 배송. 소분 방은 참여자 수와 상관없이 카드 한 장이다. */
    @Test fun tab_new_kinds() = shot("tab_new_kinds") {
        val split = listOf(5001L, 5002L).map { FakeShopperData.summary(FakeShopperData.splitOrder(OrderStatus.PLACED, it)) }
        ShopperMainContent(ShopperTab.NewDelivery, UiState.Success(homeData.copy(available = homeData.available.take(1) + split)), {}, {}, {})
    }
    @Test fun tab_new_loading() = shot("tab_new_loading") { ShopperMainContent(ShopperTab.NewDelivery, UiState.Loading, {}, {}, {}) }
    @Test fun tab_new_error() = shot("tab_new_error") { ShopperMainContent(ShopperTab.NewDelivery, UiState.Error("네트워크 연결을 확인해 주세요."), {}, {}, {}) }
    @Test fun tab_new_empty() = shot("tab_new_empty") { ShopperMainContent(ShopperTab.NewDelivery, UiState.Success(ShopperHomeData(emptyList(), emptyList())), {}, {}, {}) }
    @Test fun tab_delivery() = shot("tab_delivery") { ShopperMainContent(ShopperTab.Delivery, UiState.Success(homeData), {}, {}, {}) }
    @Test fun tab_delivery_empty() = shot("tab_delivery_empty") { ShopperMainContent(ShopperTab.Delivery, UiState.Success(ShopperHomeData(emptyList(), emptyList())), {}, {}, {}) }

    /** 배달 탭 "소분 구매" 세부 탭. */
    @Composable
    private fun splitDelivery(state: UiState<List<SplitDelivery>>) = ShopperMainContent(
        ShopperTab.Delivery, UiState.Success(homeData), {}, {}, {}, split = SplitDeliveryUi(state), initialDeliveryTab = DeliveryPurchaseTab.Split,
    )
    @Test fun tab_delivery_split() = shot("tab_delivery_split") { splitDelivery(UiState.Success(FakeSplitDeliveryData.deliveries)) }
    /** [배송 출발하러 가기]를 누른 뒤: 가까운 순 번호와 지금 배달할 곳. */
    @Test fun tab_delivery_split_departed() = shot("tab_delivery_split_departed") {
        splitDelivery(UiState.Success(FakeSplitDeliveryData.deliveries.take(1).map(FakeSplitDeliveryData::departed)))
    }
    @Test fun tab_delivery_split_second() = shot("tab_delivery_split_second") { splitDelivery(UiState.Success(FakeSplitDeliveryData.deliveries.drop(1))) }
    /** 소분 구매 주문: 오늘 주문의 한 줄, 배달 탭의 장볼 주문, 주문 화면. */
    private val splitHome get() = FakeShopperData.splitOrder(OrderStatus.SHOPPING).let {
        UiState.Success(ShopperHomeData(listOf(FakeShopperData.summary(it)), emptyList(), mapOf(it.id to it)))
    }
    @Test fun home_split() = shot("home_split") { ShopperMainContent(ShopperTab.Today, splitHome, {}, {}, {}) }
    @Test fun tab_delivery_split_shopping() = shot("tab_delivery_split_shopping") {
        ShopperMainContent(ShopperTab.Delivery, splitHome, {}, {}, {}, initialDeliveryTab = DeliveryPurchaseTab.Split)
    }
    @Test fun order_split_shopping() = shot("order_split_shopping") { ShopperOrderContent(FakeShopperData.splitOrder(OrderStatus.SHOPPING), onBack = {}) }
    @Test fun order_split_soldOut() = shot("order_split_soldOut") {
        ShopperOrderContent(FakeShopperData.splitOrder(OrderStatus.SHOPPING), onBack = {}, initialSoldOutConfirm = 50_010)
    }
    /** 상품이 두 개인 방. */
    private fun duoOrder(status: OrderStatus) = FakeShopperData.splitOrder(status, 5006, FakeSplitDeliveryData.duo)
    @Test fun order_split_duo() = shot("order_split_duo") { ShopperOrderContent(duoOrder(OrderStatus.SHOPPING), onBack = {}) }
    @Test fun order_split_duo_soldOut() = shot("order_split_duo_soldOut") {
        ShopperOrderContent(duoOrder(OrderStatus.SHOPPING), onBack = {}, initialSoldOutConfirm = 50_061)
    }
    @Test fun tab_delivery_split_duo() = shot("tab_delivery_split_duo") { splitDelivery(UiState.Success(listOf(FakeSplitDeliveryData.duo))) }
    @Test fun order_split_delivering() = shot("order_split_delivering") {
        ShopperOrderContent(FakeShopperData.splitOrder(OrderStatus.DELIVERING).copy(status = OrderStatus.DELIVERING), onBack = {})
    }
    @Test fun tab_delivery_split_empty() = shot("tab_delivery_split_empty") { splitDelivery(UiState.Success(emptyList())) }
    @Test fun tab_delivery_split_loading() = shot("tab_delivery_split_loading") { splitDelivery(UiState.Loading) }
    @Test fun tab_delivery_split_error() = shot("tab_delivery_split_error") { splitDelivery(UiState.Error("네트워크 연결을 확인해 주세요.")) }

    @Test fun tab_my() = shot("tab_my") { my(homeData) }
    @Test fun tab_my_empty() = shot("tab_my_empty") { my(ShopperHomeData(emptyList(), emptyList()), membership = null) }

    // 회원권 만료 전 갱신과 승인 취소 예정 안내
    private val approvedUntil = MembershipStatusDto("APPROVED", validUntil = "2027-01-20", renewableFrom = "2026-12-21")
    @Test fun tab_my_renewal() = shot("tab_my_renewal") { my(homeData, approvedUntil.copy(canSubmit = true)) }
    @Test fun tab_my_renewalPending() = shot("tab_my_renewalPending") { my(homeData, approvedUntil.copy(renewal = MembershipRenewalDto("PENDING"))) }
    @Test fun tab_my_renewalRejected() = shot("tab_my_renewalRejected") {
        my(homeData, approvedUntil.copy(canSubmit = true, renewal = MembershipRenewalDto("REJECTED", "사진이 흐려 회원번호가 보이지 않아요")))
    }
    @Test fun tab_my_revocation() = shot("tab_my_revocation") {
        my(homeData, approvedUntil.copy(canSubmit = true, revocation = MembershipRevocationDto("카드의 이름이 가입한 이름과 달라요", "2027-01-06")))
    }

    /** 시안처럼 주문이 한 건일 때. */
    private fun only(vararg ids: Long) = UiState.Success(homeData.copy(myOrders = homeData.myOrders.filter { it.id in ids }))
    @Test fun tab_delivery_shopping() = shot("tab_delivery_shopping") { ShopperMainContent(ShopperTab.Delivery, only(1024), {}, {}, {}) }
    /** 막 수락해 매장으로 가는 주문. */
    @Test fun tab_delivery_assigned() = shot("tab_delivery_assigned") { ShopperMainContent(ShopperTab.Delivery, only(1027), {}, {}, {}) }
    @Test fun tab_delivery_one() = shot("tab_delivery_one") { ShopperMainContent(ShopperTab.Delivery, only(1019), {}, {}, {}) }

    /** 상세를 못 받아도 목록 값으로 카드를 그린다. */
    @Test fun tab_delivery_noDetail() = shot("tab_delivery_noDetail") {
        ShopperMainContent(ShopperTab.Delivery, UiState.Success(only(1024).data.copy(details = emptyMap())), {}, {}, {})
    }

    @Composable
    private fun my(data: ShopperHomeData, membership: MembershipStatusDto? = MembershipStatusDto("APPROVED")) =
        ShopperMainContent(
            ShopperTab.My, UiState.Success(data), {}, {}, {}, profile = FakeShopperData.profile, membership = membership,
        )

    @Test fun order_placed() = shot("order_placed") { ShopperOrderContent(order(1025), onBack = {}) }
    @Test fun order_assigned() = shot("order_assigned") { ShopperOrderContent(order(1027), onBack = {}) }
    @Test fun order_shopping() = shot("order_shopping") { ShopperOrderContent(order(1024), onBack = {}) }
    @Test fun order_paid() = shot("order_paid") { ShopperOrderContent(order(1021), onBack = {}) }
    @Test fun order_delivering_door() = shot("order_delivering_door") { ShopperOrderContent(order(1018), onBack = {}) }
    @Test fun order_completed() = shot("order_completed") { ShopperOrderContent(order(1012), onBack = {}) }

    @Test fun pending() = shot("pending") { ShopperPendingContent(ShopperApproval.Pending, onLogout = {}) }
    @Test fun pending_notSubmitted() = shot("pending_notSubmitted") { ShopperPendingContent(ShopperApproval.NotSubmitted, onLogout = {}) }
    @Test fun pending_rejected() = shot("pending_rejected") { ShopperPendingContent(ShopperApproval.Rejected("사진이 흐려 회원번호가 보이지 않아요"), onLogout = {}) }
    @Test fun pending_expired() = shot("pending_expired") { ShopperPendingContent(ShopperApproval.Expired("2026-12-16"), onLogout = {}) }
    @Test fun pending_revoked() = shot("pending_revoked") { ShopperPendingContent(ShopperApproval.Revoked("카드의 이름이 가입한 이름과 달라요"), onLogout = {}) }

    // ---------------- 피그마 picking · receipt 화면 ----------------

    /** 피그마 pickingReadyScreen: 남은 품목 없음 → "영수증 사진 추가". 표시만 확인하려고 우유를 담음으로 바꾼 가짜 주문. */
    private val readyOrder get() = order(1024).let { o ->
        o.copy(items = o.items.map { if (it.status == ItemStatus.PENDING) it.copy(status = ItemStatus.PICKED) else it })
    }

    @Test fun picking_ready() = shot("picking_ready") { ShopperOrderContent(readyOrder, onBack = {}) }
    /** 2개 이상 담을 때 수량을 묻는 팝업. */
    @Test fun picking_pickConfirm() = shot("picking_pickConfirm") {
        val o = order(1024)
        ShopperOrderContent(o.copy(items = o.items.map { if (it.orderItemId == 3L) it.copy(quantity = 3) else it }), onBack = {}, initialPickConfirm = 3)
    }
    @Test fun picking_soldOutConfirm() = shot("picking_soldOutConfirm") { ShopperOrderContent(order(1024), onBack = {}, initialSoldOutConfirm = 3) }

    private val done = homeData.myOrders.filter { it.status == OrderStatus.COMPLETED }
    private val doneSplit = FakeShopperData.splitOrder(OrderStatus.COMPLETED).copy(createdAt = "2026-12-12T09:00:00")
    @Test fun completed() = shot("completed") {
        CompletedDeliveriesContent(UiState.Success(done + FakeShopperData.summary(doneSplit)), {}, {}, {})
    }
    @Test fun completed_empty() = shot("completed_empty") { CompletedDeliveriesContent(UiState.Success(emptyList()), {}, {}, {}) }
    @Test fun completed_loading() = shot("completed_loading") { CompletedDeliveriesContent(UiState.Loading, {}, {}, {}) }
    @Test fun completed_error() = shot("completed_error") { CompletedDeliveriesContent(UiState.Error("네트워크 연결을 확인해 주세요."), {}, {}, {}) }
    private fun settlement(name: String, period: SettlementPeriod, state: UiState<ShopperSettlementDto> = UiState.Success(FakeShopperData.sampleSettlement(period))) =
        shot(name) { SettlementContent(period, state) }
    @Test fun settlement_day() = settlement("settlement_day", SettlementPeriod.DAY)
    @Test fun settlement_week() = settlement("settlement_week", SettlementPeriod.WEEK)
    @Test fun settlement_month() = settlement("settlement_month", SettlementPeriod.MONTH)
    @Test fun settlement_empty() = settlement(
        "settlement_empty", SettlementPeriod.DAY, UiState.Success(ShopperSettlementDto(SettlementPeriod.DAY, "2026-12-19", "2026-12-19", 0, 0)),
    )
    @Test fun settlement_loading() = settlement("settlement_loading", SettlementPeriod.WEEK, UiState.Loading)
    @Test fun settlement_error() = settlement("settlement_error", SettlementPeriod.DAY, UiState.Error("네트워크 연결을 확인해 주세요."))
    @Test fun order_busy() = shot("order_busy") { ShopperOrderContent(order(1027), onBack = {}, busy = true) }

    // S02 매장 도착 안내(50m 앞) · 위치 권한 없음 · 1km 밖
    @Test fun order_assigned_near() = shot("order_assigned_near") {
        ShopperOrderContent(order(1027), onBack = {}, arrival = arrivalInfo("코스트코 대구점", 35.91105, 128.6110, locationAllowed = true))
    }
    @Test fun order_assigned_noPermission() = shot("order_assigned_noPermission") {
        ShopperOrderContent(order(1027), onBack = {}, arrival = arrivalInfo("코스트코 대구점", null, null, locationAllowed = false))
    }
    @Test fun order_assigned_far() = shot("order_assigned_far") {
        ShopperOrderContent(order(1027), onBack = {}, arrival = arrivalInfo("코스트코 대구점", 35.9206, 128.6110, locationAllowed = true))
    }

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
    @Test fun receipt_shortage() = receipt("receipt_shortage", ReceiptStep.Result(r.shortage))
    @Test fun receipt_amountEdit() = receipt("receipt_amountEdit", ReceiptStep.Result(r.mismatch, editing = r.mismatch.lines.last()))
    @Test fun receipt_missingPart() = receipt("receipt_missingPart", ReceiptStep.MissingPart)
    /** 서버가 PAID 로 바꾼 뒤라고 가정한 가짜 주문(금액은 피그마 예시 값). */
    @Test fun receipt_paid() = receipt(
        "receipt_paid", ReceiptStep.Paid,
        readyOrder.copy(status = OrderStatus.PAID, paidAmount = 25_450),
    )
}
