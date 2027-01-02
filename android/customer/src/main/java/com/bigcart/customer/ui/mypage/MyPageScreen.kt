package com.bigcart.customer.ui.mypage

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcBottomSheet
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcCard
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.ContentStateCard
import com.bigcart.core.designsystem.CartIconButton
import com.bigcart.core.designsystem.IconBox
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.designsystem.NotificationAction
import com.bigcart.core.designsystem.ProfileAvatar
import com.bigcart.core.designsystem.rememberProfileImagePicker
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.OrderItemDto
import com.bigcart.core.network.dto.OrderSummaryDto
import com.bigcart.core.model.OrderStatus
import com.bigcart.customer.data.repository.OrderRepository
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.outlined.FavoriteBorder
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.core.util.NameMasker
import com.bigcart.core.util.openDialer
import com.bigcart.core.util.openMapSearch
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.repository.AuthRepository
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.data.repository.ProductRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MyPageUiState(
    val member: MemberDto? = null,
    /** 회원 정보를 한 번도 못 읽었을 때만 켠다. 전에 읽은 값이 있으면 그 값을 계속 보여 준다. */
    val memberFailed: Boolean = false,
    val loggedOut: Boolean = false,
    /** 이용 매장 안내 시트용(GET /api/stores). */
    val stores: UiState<List<StoreDto>> = UiState.Loading,
    /** 시안 12-21 "최근 주문" 카드(GET /api/orders/my 의 첫 건). 없으면 카드를 숨긴다. */
    val recentOrder: OrderSummaryDto? = null,
    /** 최근 주문의 "무항생제 특란 30구 외 2종". 아직 모르면 null 이고 화면은 "상품 N개"로 보여 준다. */
    val recentOrderTitle: String? = null,
    /** 종 아이콘 빨간 점(안 읽은 알림이 있을 때만). */
    val hasUnread: Boolean = false,
    /** 프로필 사진을 올리는 중. 그동안 사진을 다시 누를 수 없다. */
    val photoUploading: Boolean = false,
)

/** 주문 품목을 한 줄로 줄인다: 첫 상품 이름 + 나머지 종류 수. 품목이 없으면 null. */
internal fun orderTitle(items: List<OrderItemDto>): String? {
    val first = items.firstOrNull() ?: return null
    return if (items.size == 1) first.name else "${first.name} 외 ${items.size - 1}종"
}

/** 프로필 사진을 못 올렸을 때 문구. 형식·크기 오류(INVALID_INPUT)는 사진 문제로 알려 준다. */
internal fun profileImageError(e: Throwable): String =
    if ((e as? ApiException)?.code == ApiErrorCode.INVALID_INPUT) "이 사진은 올릴 수 없어요. 다른 사진을 골라 주세요."
    else (e as? ApiException)?.message ?: "프로필 사진을 바꾸지 못했어요. 잠시 후 다시 시도해 주세요."

/** 마이 탭에서 띄우는 시트. */
enum class MySheet { Stores, Privacy }

@HiltViewModel
class MyPageViewModel @Inject constructor(
    private val members: MemberRepository,
    private val auth: AuthRepository,
    private val products: ProductRepository,
    cart: CartRepository,
    private val orders: OrderRepository? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(MyPageUiState())
    val state = _state.asStateFlow()

    /** 오른쪽 위 장바구니 버튼 배지(내 장바구니 수량 합). */
    val cartCount = cart.items.map { list -> list.sumOf { it.quantity } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** 화면이 열릴 때와 닉네임을 바꾸고 돌아왔을 때 다시 읽는다. */
    fun loadMember() {
        viewModelScope.launch {
            members.getMe()
                .onSuccess { m -> _state.update { it.copy(member = m, memberFailed = false) } }
                .onFailure { _state.update { it.copy(memberFailed = it.member == null) } }
        }
        viewModelScope.launch { loadRecentOrder() }
        viewModelScope.launch {
            val unread = members.getNotifications().getOrNull()?.any { !it.read } ?: false
            _state.update { it.copy(hasUnread = unread) }
        }
    }

    // TODO(B-서버): 주문 목록 응답에 대표 상품 이름이 생기면 상세를 따로 읽지 않는다.
    private suspend fun loadRecentOrder() {
        val recent = (orders ?: return).getMyOrders().getOrElse { return }.maxByOrNull { it.createdAt }
        _state.update {
            it.copy(recentOrder = recent, recentOrderTitle = it.recentOrderTitle.takeIf { _ -> it.recentOrder?.id == recent?.id })
        }
        if (recent == null) return
        val title = orders.getOrder(recent.id).getOrNull()?.let { orderTitle(it.items) } ?: return
        _state.update { if (it.recentOrder?.id == recent.id) it.copy(recentOrderTitle = title) else it }
    }

    /** 한 번 보여 주고 끝나는 안내(토스트). */
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val messages = _messages.asSharedFlow()

    /** 고른 사진([jpeg])을 올리고 서버가 돌려준 내 정보로 바꾼다. 실패하면 전 사진을 그대로 둔다. */
    fun changeProfileImage(jpeg: ByteArray) {
        if (_state.value.photoUploading) return
        _state.update { it.copy(photoUploading = true) }
        viewModelScope.launch {
            members.updateProfileImage(jpeg)
                .onSuccess { m ->
                    _state.update { it.copy(member = m, memberFailed = false) }
                    _messages.tryEmit("프로필 사진을 바꿨어요.")
                }
                .onFailure { e -> _messages.tryEmit(profileImageError(e)) }
            _state.update { it.copy(photoUploading = false) }
        }
    }

    fun loadStores() = viewModelScope.launch {
        _state.update { it.copy(stores = UiState.Loading) }
        products.getStores()
            .onSuccess { list -> _state.update { it.copy(stores = UiState.Success(list)) } }
            .onFailure { e -> _state.update { it.copy(stores = UiState.Error(e.message ?: "매장 정보를 불러오지 못했어요.")) } }
    }

    fun logout() = viewModelScope.launch {
        auth.logout() // 서버 실패와 관계없이 로컬 세션은 지운다.
        _state.update { it.copy(loggedOut = true) }
    }
}

/** 하단 탭 "마이". 이름은 마스킹해서 보여 준다. */
@Composable
fun MyPageScreen(
    onLoggedOut: () -> Unit,
    onNotifications: () -> Unit,
    onOrders: () -> Unit,
    vm: MyPageViewModel = hiltViewModel(),
    onNickname: () -> Unit = {},
    onCart: () -> Unit = {},
    /** 시안 12-21 "찜 내역". */
    onWishlist: () -> Unit = {},
    /** "최근 주문" 카드 → 주문 상세. */
    onOrder: (Long) -> Unit = {},
    /** "내 정보 수정"(이름·휴대폰 번호, 회원 탈퇴). */
    onProfileEdit: () -> Unit = {},
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val cartCount by vm.cartCount.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.loadMember() }
    LaunchedEffect(s.loggedOut) { if (s.loggedOut) onLoggedOut() }
    var sheet by rememberSaveable { mutableStateOf<MySheet?>(null) }
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
    val pickPhoto = rememberProfileImagePicker(
        onPicked = vm::changeProfileImage,
        onUnreadable = { Toast.makeText(context, "사진을 읽지 못했어요. 다른 사진을 골라 주세요.", Toast.LENGTH_SHORT).show() },
    )
    MyPageContent(
        s, sheet,
        onSheet = { sheet = it; if (it == MySheet.Stores) vm.loadStores() },
        onNotifications = onNotifications, onOrders = onOrders, onLogout = { vm.logout() },
        onRetryStores = { vm.loadStores() },
        onNickname = onNickname,
        cartCount = cartCount,
        onCart = onCart,
        onWishlist = onWishlist,
        onOrder = onOrder,
        onProfilePhoto = pickPhoto,
        onProfileEdit = onProfileEdit,
    )
}

/** 상태 없는 본문(미리보기·스냅샷용). */
@Composable
fun MyPageContent(
    s: MyPageUiState,
    sheet: MySheet?,
    onSheet: (MySheet?) -> Unit,
    onNotifications: () -> Unit,
    onOrders: () -> Unit,
    onLogout: () -> Unit,
    onRetryStores: () -> Unit = {},
    onNickname: () -> Unit = {},
    cartCount: Int = 0,
    onCart: () -> Unit = {},
    onWishlist: () -> Unit = {},
    onOrder: (Long) -> Unit = {},
    /** 프로필 사진을 눌렀을 때. null 이면 누를 수 없다(미리보기·스냅샷). */
    onProfilePhoto: (() -> Unit)? = null,
    onProfileEdit: () -> Unit = {},
) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(BcColor.Background)) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(start = BcSpace.lg.dp, end = BcSpace.xs.dp, top = BcSpace.sm.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("마이", style = BcType.title24, color = BcColor.Text, modifier = Modifier.weight(1f))
                CartIconButton(cartCount, onCart)
                NotificationAction(onNotifications, hasUnread = s.hasUnread)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(BcSpace.lg.dp).padding(bottom = com.bigcart.core.designsystem.LocalBottomNavInset.current), verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
                ProfileCard(s.member, s.memberFailed, s.photoUploading, onProfilePhoto)
                // 시안 12-21 "내 쇼핑": 주문내역 · 찜 내역 카드, 그 아래 "최근 주문".
                Text("내 쇼핑", style = BcType.title20, color = BcColor.Navy, modifier = Modifier.padding(top = BcSpace.sm.dp))
                ShoppingCard(Icons.AutoMirrored.Outlined.ReceiptLong, "주문내역", "지난 주문을 확인하고 다시 담을 수 있어요", onOrders)
                ShoppingCard(Icons.Outlined.FavoriteBorder, "찜 내역", "찜한 상품을 한곳에서 확인해요.", onWishlist)
                s.recentOrder?.let { o ->
                    Text("최근 주문", style = BcType.title20, color = BcColor.Navy, modifier = Modifier.padding(top = BcSpace.sm.dp))
                    RecentOrderCard(o, s.recentOrderTitle) { onOrder(o.id) }
                }
                BcCard {
                    Column {
                        if (s.member != null) {
                            MenuRow(BcIcons.person, if (s.member.nickname == null) "닉네임 설정" else "닉네임 변경", onNickname)
                            MenuRow(Icons.Outlined.ManageAccounts, "내 정보 수정", onProfileEdit)
                        }
                        MenuRow(Icons.Outlined.Notifications, "알림함", onNotifications)
                        MenuRow(Icons.Outlined.Storefront, "이용 매장 안내", { onSheet(MySheet.Stores) })
                        MenuRow(Icons.Outlined.Shield, "개인정보 처리방침", { onSheet(MySheet.Privacy) })
                    }
                }
                Text(
                    "AI 장보기 대화 내용과 주문 이력은 기기 안에서만 처리돼요.",
                    style = BcType.caption12, color = BcColor.Sub, modifier = Modifier.padding(horizontal = BcSpace.xs.dp),
                )
                Spacer(Modifier.height(BcSpace.sm.dp))
                BcButton("로그아웃", onLogout, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
            }
        }
        when (sheet) {
            MySheet.Stores -> StoresSheet(s.stores, onRetryStores, onDismiss = { onSheet(null) })
            MySheet.Privacy -> PrivacySheet(onDismiss = { onSheet(null) })
            null -> Unit
        }
    }
}

/**
 * 프로필 카드: 이름 · 등급 · 내 스탬프(시안 customerMyScreen).
 * 스탬프 수와 등급은 서버가 준 값만 보여 준다. 0개도 "0개"로 보이고, 아직 못 읽었으면 0과 헷갈리지 않게 "-"로 둔다.
 */
@Composable
private fun ProfileCard(member: MemberDto?, failed: Boolean, photoUploading: Boolean, onPhoto: (() -> Unit)?) {
    BcCard(Modifier.fillMaxWidth(), background = BcColor.InfoSurface, bordered = false) {
        Column(verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
                // 내 정보를 읽은 뒤에만 사진을 바꿀 수 있다.
                ProfileAvatar(member?.profileImageUrl, uploading = photoUploading, onClick = onPhoto.takeIf { member != null })
                Column(Modifier.weight(1f)) {
                    // 닉네임이 있으면 닉네임, 없으면 가린 이름(서버 GET /api/members/me 의 nickname).
                    val name = when {
                        member != null -> "${member.nickname ?: NameMasker.mask(member.name)} 님"
                        failed -> "회원 정보를 불러오지 못했어요"
                        else -> "불러오는 중"
                    }
                    Text(name, style = BcType.title20, color = BcColor.Navy)
                    if (member != null) {
                        Text("BigCart ${member.gradeLabel ?: "회원"}", style = BcType.body14Regular, color = BcColor.Sub)
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.button.dp)).background(BcColor.Background).padding(BcSpace.lg.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
            ) {
                Icon(BcIcons.sparkle, null, tint = BcColor.Primary, modifier = Modifier.size(20.dp))
                Text("내 스탬프", style = BcType.body15Medium, color = BcColor.Navy, modifier = Modifier.weight(1f))
                Text(member?.let { "${it.stampCount}개" } ?: "-", style = BcType.title20, color = BcColor.Navy)
            }
        }
    }
}

/** 이용 매장 안내: 서버 매장 목록(이름·주소). 배송은 선택 매장에서 직선 20km 이내만 가능하다는 안내를 함께 둔다. */
@Composable
private fun StoresSheet(stores: UiState<List<StoreDto>>, onRetry: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    BcBottomSheet(onDismiss) {
        Text("이용 매장 안내", style = BcType.title20, color = BcColor.Navy)
        when (stores) {
            UiState.Loading -> LoadingBox(Modifier.fillMaxWidth().height(120.dp))
            is UiState.Error -> ContentStateCard(BcIcons.warning, "매장 정보를 불러오지 못했어요", stores.message, "다시 시도", onRetry)
            is UiState.Success -> stores.data.forEach { st ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
                    Icon(BcIcons.store, null, tint = BcColor.Primary, modifier = Modifier.size(20.dp))
                    Column(Modifier.weight(1f)) {
                        Text(st.name, style = BcType.body15Medium, color = BcColor.Text)
                        Text(st.address, style = BcType.caption12, color = BcColor.Sub)
                    }
                    IconBox(BcIcons.directions, "${st.name} 길 찾기", { openMapSearch(context, st.name, st.address) }, tint = BcColor.Primary)
                    if (st.tel != null) IconBox(BcIcons.phone, "${st.name} 전화", { openDialer(context, st.tel) }, tint = BcColor.Primary)
                }
            }
        }
        NoticeCard("문 앞 배송은 매장에서 20km 이내", "범위 밖이면 더 가까운 매장을 선택해 주세요.", NoticeTone.Info, icon = BcIcons.truck)
        BcButton("닫기", onDismiss, Modifier.fillMaxWidth(), type = BcButtonType.Text)
    }
}

/**
 * 개인정보 처리 요약. 앱이 실제로 하는 처리만 적었다.
 * TODO: 개인정보 처리방침 전문 URL 이 정해지면 "전문 보기" 버튼으로 브라우저를 연다.
 */
@Composable
private fun PrivacySheet(onDismiss: () -> Unit) {
    BcBottomSheet(onDismiss) {
        Text("개인정보 처리방침", style = BcType.title20, color = BcColor.Navy)
        PRIVACY_POINTS.forEach { (title, body) ->
            Column(verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                Text(title, style = BcType.body15Medium, color = BcColor.Text)
                Text(body, style = BcType.caption12, color = BcColor.Sub)
            }
        }
        BcButton("확인", onDismiss, Modifier.fillMaxWidth())
    }
}

private val PRIVACY_POINTS = listOf(
    "AI 장보기" to "대화 내용과 주문 이력은 기기 안에서만 처리하고 서버로 보내지 않아요.",
    "주문 처리" to "이름·연락처·배송지는 주문을 처리하고 쇼퍼가 전달하는 데만 써요.",
    "쇼퍼에게 보이는 정보" to "이름은 가려서 보여 주고, 연락처는 주문을 맡은 쇼퍼에게만 보여요.",
)

@Composable
private fun MenuRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = BcSpace.md.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Icon(icon, null, tint = BcColor.Sub, modifier = Modifier.size(20.dp))
        Text(label, style = BcType.body15Medium, color = BcColor.Text, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = BcColor.Disabled)
    }
}

/** 시안 12-21 "내 쇼핑" 카드: 파란 아이콘 · 제목 · 설명 · ›, 흰 바탕 + 테두리. */
@Composable
private fun ShoppingCard(icon: ImageVector, title: String, body: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(BcRadius.card.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(BcColor.Background).border(1.dp, BcColor.Line, shape)
            .clickable(onClick = onClick).padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.lg.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Icon(icon, null, tint = BcColor.Primary, modifier = Modifier.size(28.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
            Text(title, style = BcType.title18, color = BcColor.Navy)
            Text(body, style = BcType.caption12, color = BcColor.Sub)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = BcColor.Sub)
    }
}

/** 시안 12-21 "최근 주문" 카드: 매장 · 상태 배지 · 상품 요약 · 주문 #id. 상품 이름을 못 읽었으면([title] 이 null) "상품 N개"로 대신한다. */
@Composable
private fun RecentOrderCard(o: OrderSummaryDto, title: String?, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface)
            .clickable(onClick = onClick).padding(BcSpace.lg.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(o.storeName, style = BcType.title18, color = BcColor.Navy, modifier = Modifier.weight(1f))
            val done = o.status == OrderStatus.COMPLETED
            val canceled = o.status == OrderStatus.CANCELED
            Box(
                Modifier.clip(RoundedCornerShape(BcRadius.button.dp))
                    .background(if (done) BcColor.SuccessSurface else if (canceled) BcColor.ErrorSurface else BcColor.InfoSurface)
                    .padding(horizontal = BcSpace.md.dp, vertical = BcSpace.xs.dp),
            ) {
                Text(if (done) "배달 완료" else o.status.label, style = BcType.label12, color = if (done) BcColor.SuccessText else if (canceled) BcColor.ErrorText else BcColor.Primary)
            }
        }
        Text(title ?: "상품 ${o.itemCount}개", style = BcType.body15Regular, color = BcColor.Text)
        Text("주문 #${o.id}", style = BcType.caption12, color = BcColor.Sub)
    }
}
