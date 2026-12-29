package com.bigcart.shopper.ui.main

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.BottomNavScaffold
import com.bigcart.core.designsystem.ShopperBottomNavigation
import com.bigcart.core.designsystem.ShopperTab
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.MembershipRevocationDto
import com.bigcart.core.network.dto.MembershipStatusDto
import com.bigcart.shopper.data.fake.FakeShopperData
import com.bigcart.shopper.data.fake.FakeSplitDeliveryData
import com.bigcart.shopper.device.dial
import com.bigcart.shopper.device.openMap
import com.bigcart.shopper.device.rememberPhotoCapture
import com.bigcart.shopper.ui.home.NewDeliveryTab
import com.bigcart.shopper.ui.home.ShopperBell
import com.bigcart.shopper.ui.home.ShopperHomeContent
import com.bigcart.shopper.ui.home.ShopperHomeData
import com.bigcart.core.designsystem.rememberProfileImagePicker
import com.bigcart.shopper.ui.home.ShopperHomeViewModel

/*
 * 쇼퍼 메인: 피그마 BottomNavigation Role=Shopper(오늘 주문 · 새 배송 · 배달 · 마이).
 * 고객 CustomerMainScreen 과 같은 구조. 주문 상세·영수증은 NavHost 로 위에 쌓이고, 피그마처럼 탭 바가 보이지 않는다.
 * 새 배송 탭은 ShopperHomeScreen.kt, 배달·마이 탭은 ShopperTabs.kt, 정산 내역(ui/settlement)과 완료한 배달(ui/completed)은 별도 화면에 있다. 탭별 목록은 서버가 준 status 로 나눠 보여 주기만 한다(상태를 판단·변경하지 않음).
 */

/** 마이 탭 버튼. ShopperMainScreen 이 기기 설정·전화에 연결한다. */
data class ShopperMyActions(
    val onLogout: () -> Unit = {},
    val onNotificationSettings: () -> Unit = {},
    val onHelp: () -> Unit = {},
    /** "내 정보 수정"(이름·휴대폰 번호, 회원 탈퇴). 고객 앱과 같은 화면을 연다. */
    val onProfileEdit: () -> Unit = {},
    /** 프로필 사진을 눌렀을 때. null 이면 누를 수 없다(미리보기·스냅샷). */
    val onProfilePhoto: (() -> Unit)? = null,
    val photoUploading: Boolean = false,
    /** 회원권 안내의 [회원권 갱신하기]·[회원권 다시 인증하기] → 회원권 촬영 화면. */
    val onMembership: () -> Unit = {},
)

/** 고객센터 전화번호. TODO: 운영 번호가 정해지면 넣는다(지금은 null 이라 안내 토스트만 띄운다). */
private val SUPPORT_PHONE: String? = null

@Composable
fun ShopperMainScreen(
    onOrder: (Long) -> Unit,
    onLogout: () -> Unit,
    onNotifications: () -> Unit,
    onSettlement: () -> Unit,
    onCompleted: () -> Unit,
    onMembership: () -> Unit = {},
    vm: ShopperHomeViewModel = hiltViewModel(),
    splitVm: SplitDeliveryViewModel = hiltViewModel(),
    /** 마이 탭 "내 정보 수정". */
    onProfileEdit: () -> Unit = {},
    /** 다른 화면이 열어 달라고 한 탭(시안 12-21 ReceiptPaid [배달 준비 보기] → 배달 탭). 열고 나면 [onTabConsumed]. */
    requestedTab: ShopperTab? = null,
    onTabConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val s by vm.state.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val membership by vm.membership.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.load(); vm.loadUnread(); vm.loadMembership(); splitVm.load() } // 탭 화면 재진입 시 재조회
    val hasUnread by vm.hasUnread.collectAsStateWithLifecycle()
    val splitState by splitVm.state.collectAsStateWithLifecycle()
    val splitRefreshing by splitVm.refreshing.collectAsStateWithLifecycle()
    val splitBusy by splitVm.busyRoomId.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { splitVm.changed.collect { vm.load() } }
    LaunchedEffect(Unit) { splitVm.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
    val photo = rememberPhotoCapture(onDenied = { Toast.makeText(context, "카메라 권한을 허용해야 배달 사진을 찍을 수 있어요.", Toast.LENGTH_SHORT).show() })
    LaunchedEffect(Unit) { vm.loadProfile() }
    val photoUploading by vm.photoUploading.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
    val pickPhoto = rememberProfileImagePicker(
        onPicked = vm::changeProfileImage,
        onUnreadable = { Toast.makeText(context, "사진을 읽지 못했어요. 다른 사진을 골라 주세요.", Toast.LENGTH_SHORT).show() },
    )
    var tab by rememberSaveable { mutableStateOf(ShopperTab.Today) }
    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            tab = requestedTab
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
        onProfileEdit = onProfileEdit,
        onProfilePhoto = pickPhoto,
        photoUploading = photoUploading,
        onMembership = onMembership,
    )
    ShopperMainContent(
        tab, s, onTab = { tab = it }, onOrder = onOrder, onLogout = onLogout, onRetry = { vm.load() }, profile = profile,
        membership = membership, myActions = my, bell = ShopperBell(hasUnread, onNotifications), onSettlement = onSettlement, onCompleted = onCompleted,
        refreshing = refreshing, onRefresh = { vm.refresh() },
        onLoadMoreMine = { vm.loadMoreMine() }, onLoadMoreAvailable = { vm.loadMoreAvailable() },
        split = SplitDeliveryUi(
            splitState, splitRefreshing, onRetry = { splitVm.load() }, onRefresh = { splitVm.refresh(); vm.load() },
            busyRoomId = splitBusy,
            onDepart = { splitVm.depart(it) },
            onDoorPhoto = { roomId, orderId -> photo.take { splitVm.doorDelivered(roomId, orderId, it) } },
            onDirections = { openMap(context, "", it) },
        ),
    )
}

/** 상태 없는 본문(미리보기·스냅샷용). */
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
    bell: ShopperBell = ShopperBell(),
    onSettlement: () -> Unit = {},
    onCompleted: () -> Unit = {},
    refreshing: Boolean = false,
    onRefresh: () -> Unit = onRetry,
    /** 오늘 주문 탭 끝에서 끝난 주문을, 새 배송 탭 끝에서 수락 대기 주문을 더 받는다. */
    onLoadMoreMine: () -> Unit = {},
    onLoadMoreAvailable: () -> Unit = {},
    split: SplitDeliveryUi = SplitDeliveryUi(),
    /** 배달 탭에서 처음 열 세부 탭(미리보기·스냅샷용). */
    initialDeliveryTab: DeliveryPurchaseTab = DeliveryPurchaseTab.Regular,
) {
    BottomNavScaffold(bottomBar = { ShopperBottomNavigation(selected = tab, onSelect = onTab) }, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            when (tab) {
                ShopperTab.Today -> ShopperHomeContent(state, onOrder, onRetry, refreshing, onRefresh, bell, onLoadMoreMine)
                ShopperTab.NewDelivery -> NewDeliveryTab(state, onOrder, onRetry, refreshing, onRefresh, bell, onLoadMoreAvailable)
                ShopperTab.Delivery -> ShopperDeliveryTab(state, onOrder, onRetry, refreshing, onRefresh, bell, split, initialDeliveryTab)
                ShopperTab.My -> ShopperMyTab((state as? UiState.Success)?.data, profile, membership, myActions, onCompleted, onSettlement, bell)
            }
        }
    }
}

// ---------------- 미리보기 ----------------

private val previewData get() = UiState.Success(
    ShopperHomeData(FakeShopperData.myOrders.map(FakeShopperData::summary), FakeShopperData.available.map(FakeShopperData::summary), FakeShopperData.details),
)

@Preview(showBackground = true, heightDp = 860, name = "오늘 주문")
@Composable
private fun TodayPreview() = BigCartTheme { ShopperMainContent(ShopperTab.Today, previewData, {}, {}, {}) }

@Preview(showBackground = true, heightDp = 860, name = "새 배송")
@Composable
private fun NewDeliveryPreview() = BigCartTheme { ShopperMainContent(ShopperTab.NewDelivery, previewData, {}, {}, {}) }

@Preview(showBackground = true, heightDp = 860, name = "배달")
@Composable
private fun DeliveryPreview() = BigCartTheme { ShopperMainContent(ShopperTab.Delivery, previewData, {}, {}, {}) }

@Preview(showBackground = true, heightDp = 860, name = "배달 · 소분 구매")
@Composable
private fun SplitDeliveryPreview() = BigCartTheme { ShopperMainContent(
    ShopperTab.Delivery, previewData, {}, {}, {},
    split = SplitDeliveryUi(UiState.Success(FakeSplitDeliveryData.deliveries)), initialDeliveryTab = DeliveryPurchaseTab.Split,
) }

@Preview(showBackground = true, heightDp = 860, name = "마이")
@Composable
private fun MyPreview() = BigCartTheme { ShopperMainContent(
    ShopperTab.My, previewData, {}, {}, {}, profile = FakeShopperData.profile, membership = MembershipStatusDto("APPROVED"),
) }

@Preview(showBackground = true, heightDp = 860, name = "마이 · 회원권 만료가 가까움")
@Composable
private fun MyRenewalPreview() = BigCartTheme { ShopperMainContent(
    ShopperTab.My, previewData, {}, {}, {}, profile = FakeShopperData.profile,
    membership = MembershipStatusDto("APPROVED", validUntil = "2027-01-20", canSubmit = true, renewableFrom = "2026-12-21"),
) }

@Preview(showBackground = true, heightDp = 860, name = "마이 · 회원권 승인 취소 예정")
@Composable
private fun MyRevocationPreview() = BigCartTheme { ShopperMainContent(
    ShopperTab.My, previewData, {}, {}, {}, profile = FakeShopperData.profile,
    membership = MembershipStatusDto(
        "APPROVED", validUntil = "2027-06-30", canSubmit = true,
        revocation = MembershipRevocationDto("카드의 이름이 가입한 이름과 달라요", "2027-01-06"),
    ),
) }
