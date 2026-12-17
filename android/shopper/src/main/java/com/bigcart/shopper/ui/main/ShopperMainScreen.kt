package com.bigcart.shopper.ui.main

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import com.bigcart.core.designsystem.IconBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigcart.core.designsystem.BcBottomSheet
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcCard
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.ContentStateCard
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.designsystem.SectionHeader
import com.bigcart.core.designsystem.ShopperBottomNavigation
import com.bigcart.core.designsystem.ShopperTab
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.core.util.NameMasker
import com.bigcart.shopper.data.fake.FakeShopperData
import com.bigcart.shopper.device.dial
import com.bigcart.shopper.ui.common.ShopperTopBar
import com.bigcart.shopper.ui.home.OrderCard
import com.bigcart.shopper.ui.home.ShopperHomeContent
import com.bigcart.shopper.ui.home.ShopperHomeData
import com.bigcart.shopper.ui.home.ShopperHomeViewModel

/*
 * 쇼퍼 메인: 피그마 BottomNavigation Role=Shopper(오늘 주문 · 피킹 · 배달 · 마이).
 * 고객 CustomerMainScreen 과 같은 구조. 주문 상세·영수증은 NavHost 로 위에 쌓이고, 피그마처럼 탭 바가 보이지 않는다.
 * 탭별 목록은 서버가 준 status 로 나눠 보여 주기만 한다(상태를 판단·변경하지 않음).
 */

/** 피킹 탭: 매장에서 장보는 중인 내 주문. */
private val pickingStatuses = setOf(OrderStatus.SHOPPING)

/** 배달 탭: 결제를 마치고 배송 출발 전이거나 배송 중인 내 주문(문 앞 배송). */
private val deliveryStatuses = setOf(OrderStatus.PAID, OrderStatus.DELIVERING)

/** 마이 탭 버튼. ShopperMainScreen 이 기기 설정·전화에 연결한다. */
data class ShopperMyActions(
    val onLogout: () -> Unit = {},
    val onNotificationSettings: () -> Unit = {},
    val onSupport: () -> Unit = {},
)

/** 고객센터 전화번호. TODO: 운영 번호가 정해지면 넣는다(지금은 null 이라 안내 토스트만 띄운다). */
private val SUPPORT_PHONE: String? = null

@Composable
fun ShopperMainScreen(onOrder: (Long) -> Unit, onLogout: () -> Unit, vm: ShopperHomeViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val s by vm.state.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.load() } // 탭 화면 재진입 시 재조회
    LaunchedEffect(Unit) { vm.loadProfile() }
    var tab by rememberSaveable { mutableStateOf(ShopperTab.Today) }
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
        onSupport = {
            if (SUPPORT_PHONE == null) Toast.makeText(context, "고객센터 번호를 준비하고 있어요.", Toast.LENGTH_SHORT).show()
            else dial(context, SUPPORT_PHONE)
        },
    )
    ShopperMainContent(
        tab, s, onTab = { tab = it }, onOrder = onOrder, onLogout = onLogout, onRetry = { vm.load() }, profile = profile, myActions = my,
        refreshing = refreshing, onRefresh = { vm.refresh() },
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
    myActions: ShopperMyActions = ShopperMyActions(onLogout = onLogout),
    initialSettlementOpen: Boolean = false,
    refreshing: Boolean = false,
    onRefresh: () -> Unit = onRetry,
) {
    var settlementOpen by rememberSaveable { mutableStateOf(initialSettlementOpen) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                when (tab) {
                    ShopperTab.Today -> ShopperHomeContent(state, onOrder, onRetry, refreshing, onRefresh)
                    ShopperTab.Picking -> FilteredOrdersTab(
                        title = "피킹", state = state, statuses = pickingStatuses, onOrder = onOrder, onRetry = onRetry,
                        refreshing = refreshing, onRefresh = onRefresh,
                        header = "장보는 중인 주문",
                        emptyIcon = BcIcons.inventory, emptyTitle = "장보는 중인 주문이 없어요",
                        emptyBody = "매장에 도착해 장보기를 시작하면 여기에 보여요.",
                    )
                    ShopperTab.Delivery -> FilteredOrdersTab(
                        title = "배달", state = state, statuses = deliveryStatuses, onOrder = onOrder, onRetry = onRetry,
                        refreshing = refreshing, onRefresh = onRefresh,
                        header = "배달할 주문",
                        emptyIcon = BcIcons.truck, emptyTitle = "배달할 주문이 없어요",
                        emptyBody = "결제를 마친 주문이 여기에 보여요.",
                    )
                    ShopperTab.My -> ShopperMyTab(profile, myActions, onSettlement = { settlementOpen = true })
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilteredOrdersTab(
    title: String,
    state: UiState<ShopperHomeData>,
    statuses: Set<OrderStatus>,
    onOrder: (Long) -> Unit,
    onRetry: () -> Unit,
    header: String,
    emptyIcon: ImageVector,
    emptyTitle: String,
    emptyBody: String,
    refreshing: Boolean = false,
    onRefresh: () -> Unit = onRetry,
) {
    Column(Modifier.fillMaxSize().background(BcColor.Surface)) {
        ShopperTopBar(title, onBack = null) { IconBox(BcIcons.refresh, "새로고침", onRefresh, tint = BcColor.Navy) }
        when (state) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "주문을 불러오지 못했어요", state.message, "다시 시도", onRetry)
            is UiState.Success -> PullToRefreshBox(refreshing, onRefresh, Modifier.fillMaxSize()) {
                val orders: List<ShopperOrderSummaryDto> = state.data.myOrders.filter { it.status in statuses }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(BcSpace.lg.dp), verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
                    item { SectionHeader(header, trailing = "${orders.size}건") }
                    if (orders.isEmpty()) {
                        item { ContentStateCard(emptyIcon, emptyTitle, emptyBody) }
                    } else {
                        items(orders, key = { it.id }) { OrderCard(it, onClick = { onOrder(it.id) }) }
                    }
                }
            }
        }
    }
}

/** 마이 탭: 피그마에 화면이 없어 디자인 시스템 컴포넌트로 구성. */
@Composable
private fun ShopperMyTab(profile: MemberDto?, actions: ShopperMyActions, onSettlement: () -> Unit) {
    Column(Modifier.fillMaxSize().background(BcColor.Surface)) {
        ShopperTopBar("마이", onBack = null)
        Column(Modifier.padding(BcSpace.lg.dp), verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
            BcCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(BcRadius.thumbnail.dp)).background(BcColor.InfoSurface),
                        contentAlignment = Alignment.Center,
                    ) { Icon(BcIcons.shield, null, tint = BcColor.Primary) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(profile?.let { "${NameMasker.mask(it.name)} 쇼퍼님" } ?: "인증 쇼퍼", style = BcType.title18, color = BcColor.Navy)
                        Text(profile?.email ?: "인증 완료", style = BcType.caption12, color = BcColor.Sub)
                        // TODO(B-서버): 활동 매장·인증 일자는 /api/members/me 응답에 없어서 고정 문구. 필드가 생기면 서버 값으로.
                        Text("코스트코 대구점 · 대구혁신도시점", style = BcType.caption12, color = BcColor.Sub)
                    }
                }
            }
            BcCard(Modifier.fillMaxWidth()) {
                Column {
                    MenuRow(BcIcons.receipt, "정산 내역", onSettlement)
                    HorizontalDivider(color = BcColor.Line)
                    MenuRow(BcIcons.notifications, "알림 설정", actions.onNotificationSettings)
                    HorizontalDivider(color = BcColor.Line)
                    MenuRow(BcIcons.phone, "고객센터", actions.onSupport)
                }
            }
            BcButton("로그아웃", actions.onLogout, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
        }
    }
}
@Composable
private fun MenuRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = BcSpace.md.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Icon(icon, null, tint = BcColor.Navy, modifier = Modifier.size(20.dp))
        Text(label, style = BcType.body15Regular, color = BcColor.Text, modifier = Modifier.weight(1f))
        Icon(BcIcons.arrow, null, tint = BcColor.Sub, modifier = Modifier.size(20.dp))
    }
}

// ---------------- 미리보기 ----------------

private val previewData get() = UiState.Success(
    ShopperHomeData(FakeShopperData.myOrders.map(FakeShopperData::summary), FakeShopperData.available.map(FakeShopperData::summary)),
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

@Preview(showBackground = true, heightDp = 860, name = "마이")
@Composable
private fun MyPreview() = BigCartTheme { ShopperMainContent(ShopperTab.My, previewData, {}, {}, {}) }
