package com.bigcart.shopper.ui.main

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigcart.core.designsystem.BcBottomSheet
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.designsystem.SectionHeader
import com.bigcart.core.designsystem.ShopperBottomNavigation
import com.bigcart.core.designsystem.ShopperTab
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.MembershipStatusDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.shopper.data.fake.FakeShopperData
import com.bigcart.shopper.data.fake.FakeSplitDeliveryData
import com.bigcart.shopper.device.dial
import com.bigcart.shopper.device.openMap
import com.bigcart.shopper.device.rememberPhotoCapture
import com.bigcart.shopper.ui.home.OrderCard
import com.bigcart.shopper.ui.home.ShopperHomeContent
import com.bigcart.shopper.ui.home.ShopperHomeData
import com.bigcart.shopper.ui.home.ShopperHomeViewModel

/*
 * 쇼퍼 메인: 피그마 BottomNavigation Role=Shopper(오늘 주문 · 피킹 · 배달 · 마이).
 * 고객 CustomerMainScreen 과 같은 구조. 주문 상세·영수증은 NavHost 로 위에 쌓이고, 피그마처럼 탭 바가 보이지 않는다.
 * 피킹·배달·마이 탭 내용은 ShopperTabs.kt 에 있다. 탭별 목록은 서버가 준 status 로 나눠 보여 주기만 한다(상태를 판단·변경하지 않음).
 */

/** 마이 탭 버튼. ShopperMainScreen 이 기기 설정·전화에 연결한다. */
data class ShopperMyActions(
    val onLogout: () -> Unit = {},
    val onNotificationSettings: () -> Unit = {},
    val onHelp: () -> Unit = {},
)

/** 고객센터 전화번호. TODO: 운영 번호가 정해지면 넣는다(지금은 null 이라 안내 토스트만 띄운다). */
private val SUPPORT_PHONE: String? = null

@Composable
fun ShopperMainScreen(
    onOrder: (Long) -> Unit,
    onLogout: () -> Unit,
    vm: ShopperHomeViewModel = hiltViewModel(),
    splitVm: SplitDeliveryViewModel = hiltViewModel(),
    /** 다른 화면이 열어 달라고 한 탭(시안 12-21 ReceiptPaid [배달 준비 보기] → 배달 탭). 열고 나면 [onTabConsumed]. */
    requestedTab: ShopperTab? = null,
    /** [requestedTab] 이 배달 탭일 때 "소분 구매"를 연다. */
    requestedSplitDelivery: Boolean = false,
    onTabConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val s by vm.state.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val membership by vm.membership.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.load(); splitVm.load() } // 탭 화면 재진입 시 재조회
    val splitState by splitVm.state.collectAsStateWithLifecycle()
    val splitRefreshing by splitVm.refreshing.collectAsStateWithLifecycle()
    val splitBusy by splitVm.busyRoomId.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { splitVm.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
    val photo = rememberPhotoCapture(onDenied = { Toast.makeText(context, "카메라 권한을 허용해야 배달 사진을 찍을 수 있어요.", Toast.LENGTH_SHORT).show() })
    LaunchedEffect(Unit) { vm.loadProfile() }
    var tab by rememberSaveable { mutableStateOf(ShopperTab.Today) }
    var deliveryTab by rememberSaveable { mutableStateOf(DeliveryPurchaseTab.Regular) }
    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            tab = requestedTab
            deliveryTab = if (requestedSplitDelivery) DeliveryPurchaseTab.Split else DeliveryPurchaseTab.Regular
            onTabConsumed()
        }
    }
    // 다른 탭에서 뒤로 가기는 앱을 끄지 않고 오늘 주문 탭으로 돌아온다.
    BackHandler(enabled = tab != ShopperTab.Today) { tab = ShopperTab.Today }
    val my = ShopperMyActions(
        onLogout = onLogout,
        // 앱 알림 설정(시스템 화면). 주문 알림은 FCM 채널로 온다.
        onNotificationSettings = {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            runCatching { context.startActivity(intent) }
                .onFailure { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) }
        },
        // 도움말 화면이 아직 없어 고객센터 전화로 잇는다.
        onHelp = {
            if (SUPPORT_PHONE == null) Toast.makeText(context, "도움말과 고객센터 번호를 준비하고 있어요.", Toast.LENGTH_SHORT).show()
            else dial(context, SUPPORT_PHONE)
        },
    )
    ShopperMainContent(
        // 다른 하단 탭에 다녀오면 배달은 "일반 구매"부터 보여 준다.
        tab, s, onTab = { tab = it; deliveryTab = DeliveryPurchaseTab.Regular }, onOrder = onOrder, onLogout = onLogout, onRetry = { vm.load() }, profile = profile,
        membership = membership, myActions = my,
        refreshing = refreshing, onRefresh = { vm.refresh() },
        split = SplitDeliveryUi(
            splitState, splitRefreshing, onRetry = { splitVm.load() }, onRefresh = { splitVm.refresh() },
            busyRoomId = splitBusy,
            onDepart = { splitVm.depart(it) },
            onDoorPhoto = { roomId, orderId -> photo.take { splitVm.doorDelivered(roomId, orderId, it) } },
            onDirections = { openMap(context, "", it) },
        ),
        deliveryTab = deliveryTab, onDeliveryTab = { deliveryTab = it },
    )
}

/**
 * 상태 없는 본문(미리보기·스냅샷용).
 * @param initialSettlementOpen 정산 내역 시트를 연 채로 그린다(스냅샷용).
 */
@Composable
fun ShopperMainContent(
    tab: ShopperTab,
    state: UiState<ShopperHomeData>,
    onTab: (ShopperTab) -> Unit,
    onOrder: (Long) -> Unit,
    onLogout: () -> Unit,
    onRetry: () -> Unit = {},
    profile: MemberDto? = null,
    membership: MembershipStatusDto? = null,
    myActions: ShopperMyActions = ShopperMyActions(onLogout = onLogout),
    initialSettlementOpen: Boolean = false,
    refreshing: Boolean = false,
    onRefresh: () -> Unit = onRetry,
    split: SplitDeliveryUi = SplitDeliveryUi(),
    /** 배달 탭 안의 세부 탭. */
    deliveryTab: DeliveryPurchaseTab = DeliveryPurchaseTab.Regular,
    onDeliveryTab: (DeliveryPurchaseTab) -> Unit = {},
) {
    var settlementOpen by rememberSaveable { mutableStateOf(initialSettlementOpen) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                when (tab) {
                    ShopperTab.Today -> ShopperHomeContent(state, onOrder, onRetry, refreshing, onRefresh)
                    ShopperTab.Picking -> ShopperPickingTab(state, onOrder, onRetry, refreshing, onRefresh)
                    ShopperTab.Delivery -> ShopperDeliveryTab(state, onOrder, onRetry, refreshing, onRefresh, split, deliveryTab, onDeliveryTab)
                    ShopperTab.My -> ShopperMyTab(
                        (state as? UiState.Success)?.data, profile, membership, myActions,
                        onOrder = onOrder, onSettlement = { settlementOpen = true },
                    )
                }
            }
            ShopperBottomNavigation(selected = tab, onSelect = onTab)
        }
        if (settlementOpen && tab == ShopperTab.My) {
            val done = (state as? UiState.Success)?.data?.myOrders.orEmpty().filter { it.status == OrderStatus.COMPLETED }
            SettlementSheet(done, onOrder = { settlementOpen = false; onOrder(it) }, onDismiss = { settlementOpen = false })
        }
    }
}

/**
 * 정산 내역: 완료한 주문 목록. 정산 금액·지급일은 서버가 계산해 줘야 해서 아직 표시하지 않는다.
 * TODO(B-서버): 쇼퍼 정산 API(기간별 건수·금액·지급 상태)가 열리면 금액을 서버 값으로 표시. TODO(명세 9장)
 */
@Composable
private fun SettlementSheet(done: List<ShopperOrderSummaryDto>, onOrder: (Long) -> Unit, onDismiss: () -> Unit) {
    BcBottomSheet(onDismiss) {
        SectionHeader("정산 내역", trailing = "완료 ${done.size}건", style = BcType.title20)
        NoticeCard("정산 금액은 준비 중이에요", "완료한 주문을 기준으로 서버에서 정산해 알려 드려요.", NoticeTone.Info)
        if (done.isEmpty()) {
            Text("아직 완료한 주문이 없어요.", style = BcType.body14Regular, color = BcColor.Sub)
        } else {
            done.take(SETTLEMENT_PREVIEW).forEach { OrderCard(it, onClick = { onOrder(it.id) }) }
        }
        BcButton("닫기", onDismiss, Modifier.fillMaxWidth(), type = BcButtonType.Text)
    }
}

private const val SETTLEMENT_PREVIEW = 5

// ---------------- 미리보기 ----------------

private val previewData get() = UiState.Success(
    ShopperHomeData(FakeShopperData.myOrders.map(FakeShopperData::summary), FakeShopperData.available.map(FakeShopperData::summary), FakeShopperData.details),
)

@Preview(showBackground = true, heightDp = 860, name = "오늘 주문")
@Composable
private fun TodayPreview() = BigCartTheme { ShopperMainContent(ShopperTab.Today, previewData, {}, {}, {}) }

@Preview(showBackground = true, heightDp = 860, name = "피킹")
@Composable
private fun PickingPreview() = BigCartTheme { ShopperMainContent(ShopperTab.Picking, previewData, {}, {}, {}) }

@Preview(showBackground = true, heightDp = 860, name = "배달")
@Composable
private fun DeliveryPreview() = BigCartTheme { ShopperMainContent(ShopperTab.Delivery, previewData, {}, {}, {}) }

@Preview(showBackground = true, heightDp = 860, name = "배달 · 소분 구매")
@Composable
private fun SplitDeliveryPreview() = BigCartTheme { ShopperMainContent(
    ShopperTab.Delivery, previewData, {}, {}, {},
    split = SplitDeliveryUi(UiState.Success(FakeSplitDeliveryData.deliveries)), deliveryTab = DeliveryPurchaseTab.Split,
) }

@Preview(showBackground = true, heightDp = 860, name = "마이")
@Composable
private fun MyPreview() = BigCartTheme { ShopperMainContent(
    ShopperTab.My, previewData, {}, {}, {}, profile = FakeShopperData.profile, membership = MembershipStatusDto("APPROVED"),
) }
