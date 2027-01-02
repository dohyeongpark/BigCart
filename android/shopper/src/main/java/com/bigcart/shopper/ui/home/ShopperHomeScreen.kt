package com.bigcart.shopper.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import com.bigcart.core.designsystem.DeliveryTimeLine
import com.bigcart.core.designsystem.IconBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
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
import com.bigcart.core.designsystem.NotificationAction
import com.bigcart.core.designsystem.SectionHeader
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.fcm.FcmEventBus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.MembershipStatusDto
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.shopper.data.fake.FakeShopperData
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.ui.common.MoreOrders
import com.bigcart.shopper.ui.common.ShopperTopBar
import com.bigcart.shopper.ui.common.appendPage
import com.bigcart.shopper.ui.common.completedDeliveries
import com.bigcart.shopper.ui.common.countLabel
import com.bigcart.shopper.ui.common.formatDayTime
import com.bigcart.shopper.ui.common.isFinished
import com.bigcart.shopper.ui.common.lastFinishedId
import com.bigcart.shopper.ui.common.moreAfterFirstPage
import com.bigcart.shopper.ui.common.moreOrdersItem
import com.bigcart.shopper.ui.common.onePerSplitRoom
import com.bigcart.shopper.ui.common.withLoadedOlder
import com.bigcart.shopper.ui.common.shopperLabel
import com.bigcart.shopper.ui.common.productsText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ShopperHomeData(
    val myOrders: List<ShopperOrderSummaryDto>,
    val available: List<ShopperOrderSummaryDto>,
    /**
     * 배달 탭 카드와 마이 탭 "완료한 배달"에 쓰는 주문 상세(주문 id → 상세). 목록 API 에는 품목 진행·전체 주소가 없어서 따로 받는다.
     * 못 받은 주문은 빠져 있고, 화면은 목록 값만으로 그린다.
     */
    val details: Map<Long, ShopperOrderDetailDto> = emptyMap(),
    /** [myOrders] 의 끝난 주문을 더 받을 수 있는지. 진행 중인 주문은 첫 응답에 모두 온다. */
    val myMore: MoreOrders = MoreOrders.End,
    /** [available] 을 더 받을 수 있는지. */
    val availableMore: MoreOrders = MoreOrders.End,
) {
    /** 마이 탭 "완료한 배달"에 미리 보여 주는 한 건: 완료한 주문 중 가장 나중에 들어온 주문. */
    val recentDelivery: ShopperOrderSummaryDto?
        get() = myOrders.completedDeliveries().maxByOrNull { it.createdAt }
}

/** 배달 탭이 상세까지 보여 주는 상태(장보기 = SHOPPING, 배달 = PAID·DELIVERING). */
private val detailStatuses = setOf(OrderStatus.SHOPPING, OrderStatus.PAID, OrderStatus.DELIVERING)

@HiltViewModel
class ShopperHomeViewModel @Inject constructor(private val repo: ShopperRepository) : ViewModel() {
    private val _state = MutableStateFlow<UiState<ShopperHomeData>>(UiState.Loading)
    val state = _state.asStateFlow()

    /** 마이 탭 프로필(GET /api/members/me). 실패하면 null 로 두고 기본 문구를 보여 준다. */
    private val _profile = MutableStateFlow<MemberDto?>(null)
    val profile = _profile.asStateFlow()

    /** 마이 탭 회원권 인증 상태(GET /api/shoppers/membership). 실패하면 null 이고 상태 배지를 그리지 않는다. */
    private val _membership = MutableStateFlow<MembershipStatusDto?>(null)
    val membership = _membership.asStateFlow()

    /** 상단 종 버튼의 안 읽음 점. 못 받으면 이전 값을 둔다. */
    private val _hasUnread = MutableStateFlow(false)
    val hasUnread = _hasUnread.asStateFlow()

    fun loadUnread() = viewModelScope.launch {
        repo.getNotifications().onSuccess { list -> _hasUnread.value = list.any { !it.read } }
    }

    fun loadProfile() = viewModelScope.launch {
        launch { repo.getProfile().onSuccess { _profile.value = it } }
        loadMembership()
    }

    /** 회원권 상태만 다시 읽는다. 갱신 사진을 내고 돌아왔을 때와 심사·승인 취소 알림이 왔을 때 부른다. */
    fun loadMembership() = viewModelScope.launch {
        repo.getMembershipStatus().onSuccess { _membership.value = it }
    }

    /** 프로필 사진을 올리는 중. 그동안 사진을 다시 누를 수 없다. */
    private val _photoUploading = MutableStateFlow(false)
    val photoUploading = _photoUploading.asStateFlow()

    /** 한 번 보여 주고 끝나는 안내(토스트). */
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val messages = _messages.asSharedFlow()

    /** 고른 사진([jpeg])을 올리고 서버가 돌려준 내 정보로 바꾼다. 실패하면 전 사진을 그대로 둔다. */
    fun changeProfileImage(jpeg: ByteArray) {
        if (_photoUploading.value) return
        _photoUploading.value = true
        viewModelScope.launch {
            repo.updateProfileImage(jpeg)
                .onSuccess {
                    _profile.value = it
                    _messages.tryEmit("프로필 사진을 바꿨어요.")
                }
                .onFailure { e ->
                    val invalid = (e as? ApiException)?.code == ApiErrorCode.INVALID_INPUT
                    _messages.tryEmit(
                        if (invalid) "이 사진은 올릴 수 없어요. 다른 사진을 골라 주세요."
                        else (e as? ApiException)?.message ?: "프로필 사진을 바꾸지 못했어요. 잠시 후 다시 시도해 주세요.",
                    )
                }
            _photoUploading.value = false
        }
    }

    /** 당겨서 새로고침 중. 목록은 그대로 두고 위에 표시만 한다. */
    private val _refreshing = MutableStateFlow(false)
    val refreshing = _refreshing.asStateFlow()

    init {
        // 새 주문 요청·고객 취소 등은 FCM 으로 받아 목록을 다시 불러온다(폴링 없음).
        viewModelScope.launch { FcmEventBus.events.collect { load(); loadUnread(); loadMembership() } }
    }

    fun refresh() = viewModelScope.launch {
        _refreshing.value = true
        load().join()
        _refreshing.value = false
    }

    fun load() = viewModelScope.launch {
        val mine = async { repo.getMyOrders() }
        val available = async { repo.getAvailableOrders() }
        val m = mine.await()
        val a = available.await()
        if (m.isFailure || a.isFailure) {
            _state.value = UiState.Error((m.exceptionOrNull() ?: a.exceptionOrNull())?.message ?: "주문을 불러오지 못했어요.")
            return@launch
        }
        // 목록을 먼저 보여 주고(상세는 직전 값 유지), 상세가 오면 채운다.
        val data = firstPages(m.getOrThrow(), a.getOrThrow(), (_state.value as? UiState.Success)?.data)
        _state.value = UiState.Success(data)
        val targets = data.myOrders.onePerSplitRoom().filter { it.status in detailStatuses } + listOfNotNull(data.recentDelivery)
        val details = targets.map { o -> async { repo.getOrder(o.id).getOrNull() } }.awaitAll().filterNotNull().associateBy { it.id }
        // 상세를 받는 동안 이어 붙인 주문이 있을 수 있어, 지금 목록에 상세만 넣는다.
        update { it.copy(details = details) }
    }

    /**
     * 다시 읽은 첫 묶음으로 목록을 바꾼다(화면 복귀·알림·새로고침).
     * 내 주문은 앞서 더 받아 둔 끝난 주문을 뒤에 남겨 둔다([withLoadedOlder]). 수락 대기 주문은 그사이 다른 쇼퍼가
     * 수락했을 수 있어 남겨 두지 않고 첫 묶음부터 다시 보여 준다.
     * 이어 받는 중(Loading)이면 그 상태를 그대로 둔다. 끝나면 [loadMoreMine]·[loadMoreAvailable] 이 정한다.
     */
    private fun firstPages(mine: List<ShopperOrderSummaryDto>, available: List<ShopperOrderSummaryDto>, old: ShopperHomeData?): ShopperHomeData {
        val myOrders = mine.withLoadedOlder(old?.myOrders.orEmpty())
        val myMore = when {
            old?.myMore == MoreOrders.Loading -> MoreOrders.Loading
            old != null && myOrders.size > mine.size -> old.myMore
            else -> moreAfterFirstPage(mine.count { it.isFinished })
        }
        val availableMore = if (old?.availableMore == MoreOrders.Loading) MoreOrders.Loading else moreAfterFirstPage(available.size)
        return ShopperHomeData(myOrders, available, old?.details.orEmpty(), myMore, availableMore)
    }

    /** 지금 받은 것 중 맨 뒤의 끝난 주문보다 오래된 끝난 주문 묶음을 이어 붙인다. */
    fun loadMoreMine() {
        val data = (_state.value as? UiState.Success)?.data ?: return
        val last = data.myOrders.lastFinishedId() ?: return
        if (data.myMore != MoreOrders.HasMore && data.myMore != MoreOrders.Failed) return
        update { it.copy(myMore = MoreOrders.Loading) }
        viewModelScope.launch {
            val page = repo.getMyOrdersBefore(last)
            update { now ->
                when {
                    page.isFailure -> now.copy(myMore = MoreOrders.Failed)
                    // 받는 동안 목록이 첫 묶음으로 바뀌었으면 이 묶음은 이어지지 않는다. 버리고 새 목록 끝에서 다시 받는다.
                    now.myOrders.lastFinishedId() != last -> now.copy(myMore = MoreOrders.HasMore)
                    else -> now.myOrders.appendPage(page.getOrThrow()).let { (orders, more) -> now.copy(myOrders = orders, myMore = more) }
                }
            }
        }
    }

    /** 지금 받은 것 중 마지막 주문보다 나중에 들어온 수락 대기 주문 묶음을 이어 붙인다. */
    fun loadMoreAvailable() {
        val data = (_state.value as? UiState.Success)?.data ?: return
        val last = data.available.lastOrNull()?.id ?: return
        if (data.availableMore != MoreOrders.HasMore && data.availableMore != MoreOrders.Failed) return
        update { it.copy(availableMore = MoreOrders.Loading) }
        viewModelScope.launch {
            val page = repo.getAvailableOrdersAfter(last)
            update { now ->
                when {
                    page.isFailure -> now.copy(availableMore = MoreOrders.Failed)
                    now.available.lastOrNull()?.id != last -> now.copy(availableMore = MoreOrders.HasMore)
                    else -> now.available.appendPage(page.getOrThrow()).let { (orders, more) -> now.copy(available = orders, availableMore = more) }
                }
            }
        }
    }

    /** 목록을 보여 주고 있을 때만 바꾼다. 오류 화면이면 그대로 둔다. */
    private fun update(change: (ShopperHomeData) -> ShopperHomeData) =
        _state.update { s -> if (s is UiState.Success) UiState.Success(change(s.data)) else s }
}

/**
 * "오늘 주문" 탭: 진행 중인 내 주문 + 새 주문 요청 + 완료한 주문.
 * 하단 탭은 [com.bigcart.shopper.ui.main.ShopperMainScreen] 이 붙인다. 로그아웃은 마이 탭으로 옮겼다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShopperHomeContent(
    state: UiState<ShopperHomeData>,
    onOrder: (Long) -> Unit,
    onRetry: () -> Unit = {},
    refreshing: Boolean = false,
    onRefresh: () -> Unit = onRetry,
    bell: ShopperBell = ShopperBell(),
    /** 목록 끝에 닿았을 때 끝난 주문을 더 받는다. */
    onLoadMore: () -> Unit = {},
) {
    Column(Modifier.fillMaxSize().background(BcColor.Surface)) {
        RefreshableTopBar("오늘 주문", bell, onRefresh)
        when (state) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "주문을 불러오지 못했어요", state.message, "다시 시도", onRetry)
            is UiState.Success -> PullToRefreshBox(refreshing, onRefresh, Modifier.fillMaxSize()) {
                val mine = state.data.myOrders.onePerSplitRoom()
                val available = state.data.available.onePerSplitRoom()
                val inProgress = mine.filter { it.status != OrderStatus.COMPLETED && it.status != OrderStatus.CANCELED }
                val finished = mine - inProgress.toSet()
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = BcSpace.lg.dp, top = BcSpace.lg.dp, end = BcSpace.lg.dp, bottom = BcSpace.lg.dp + com.bigcart.core.designsystem.LocalBottomNavInset.current), verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
                    val availableCount = countLabel(available.size, state.data.availableMore)
                    item { GreetingCard(inProgress.size, availableCount) }
                    item { SectionHeader("진행 중인 주문", Modifier.padding(top = BcSpace.sm.dp), trailing = "${inProgress.size}건") }
                    if (inProgress.isEmpty()) item { EmptyLine("진행 중인 주문이 없어요") }
                    items(inProgress, key = { "my-${it.id}" }) { OrderCard(it, onClick = { onOrder(it.id) }) }

                    item { SectionHeader("새 주문 요청", Modifier.padding(top = BcSpace.sm.dp), trailing = availableCount) }
                    if (available.isEmpty()) item { EmptyLine("지금은 새 주문이 없어요") }
                    items(available, key = { "new-${it.id}" }) {
                        OrderCard(it, onClick = { onOrder(it.id) }, showStatus = false)
                    }

                    if (finished.isNotEmpty()) {
                        item { SectionHeader("완료한 주문", Modifier.padding(top = BcSpace.sm.dp)) }
                        // 완료한 주문은 배지 없이, 취소된 주문만 배지로 구분한다.
                        items(finished, key = { "done-${it.id}" }) { OrderCard(it, onClick = { onOrder(it.id) }, showStatus = it.status != OrderStatus.COMPLETED) }
                    }
                    moreOrdersItem(state.data.myMore, onLoadMore)
                }
            }
        }
    }
}

/** 상단 종 버튼: 안 읽음 점과 눌렀을 때 동작(알림함). */
data class ShopperBell(val hasUnread: Boolean = false, val onClick: () -> Unit = {})

/** 오늘 주문·새 배송 탭 상단: 제목 + 쇼퍼 모드 + 종 + 새로고침. 두 탭의 버튼 자리가 같다. */
@Composable
private fun RefreshableTopBar(title: String, bell: ShopperBell, onRefresh: () -> Unit) = ShopperTopBar(title, onBack = null) {
    NotificationAction(bell.onClick, bell.hasUnread)
    IconBox(BcIcons.refresh, "새로고침", onRefresh, tint = BcColor.Navy)
}

/** "새 배송" 탭: 아직 아무도 수락하지 않은 주문. 카드를 눌러 내용을 보고 주문 화면에서 수락한다. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NewDeliveryTab(
    state: UiState<ShopperHomeData>,
    onOrder: (Long) -> Unit,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    bell: ShopperBell,
    /** 목록 끝에 닿았을 때 수락 대기 주문을 더 받는다. */
    onLoadMore: () -> Unit = {},
) {
    Column(Modifier.fillMaxSize().background(BcColor.Surface)) {
        RefreshableTopBar("새 배송", bell, onRefresh)
        when (state) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "주문을 불러오지 못했어요", state.message, "다시 시도", onRetry)
            is UiState.Success -> PullToRefreshBox(refreshing, onRefresh, Modifier.fillMaxSize()) {
                // 새로 들어온 주문이 맨 위. 소분 방은 가장 늦게 들어온 주문의 시각을 따른다.
                // 서버는 오래된 주문부터 나눠 주므로, 이어 받은 주문은 더 최근 것이라 위쪽에 들어간다.
                val orders = state.data.available.sortedByDescending { it.createdAt }.onePerSplitRoom()
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = BcSpace.lg.dp, top = BcSpace.lg.dp, end = BcSpace.lg.dp, bottom = BcSpace.lg.dp + com.bigcart.core.designsystem.LocalBottomNavInset.current), verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
                    item { SectionHeader("받을 수 있는 배송", trailing = countLabel(orders.size, state.data.availableMore)) }
                    if (orders.isEmpty()) {
                        item { ContentStateCard(BcIcons.box, "지금은 새 배송이 없어요", "새 주문이 들어오면 여기에 보여요.") }
                    }
                    items(orders, key = { it.id }) { OrderCard(it, onClick = { onOrder(it.id) }, showStatus = false) }
                    moreOrdersItem(state.data.availableMore, onLoadMore)
                }
            }
        }
    }
}

@Composable
private fun GreetingCard(inProgress: Int, available: String) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Navy).padding(BcSpace.lg.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
    ) {
        Text("오늘도 안전한 장보기 부탁드려요", style = BcType.title18, color = BcColor.OnPrimary)
        Text("진행 중 ${inProgress}건 · 새 요청 $available", style = BcType.caption12, color = BcColor.OnPrimary.copy(alpha = 0.8f))
    }
}

@Composable
internal fun EmptyLine(text: String) {
    Text(text, style = BcType.body14Regular, color = BcColor.Sub, modifier = Modifier.fillMaxWidth().padding(vertical = BcSpace.md.dp))
}

/**
 * 오늘 주문·새 배송·완료한 배달이 함께 쓰는 주문 카드. 카드 전체를 누르면 주문이 열린다.
 * 왼쪽에 구매 종류 아이콘, 오른쪽에 제목(소분은 상품명, 일반은 상품 수와 작은 주문 번호)·매장 → 배송지·배송 시간을 적는다.
 * 제목은 남색, 배송 시간은 파랑, 매장은 회색으로 적어 중요한 순서가 보이게 한다.
 * @param showStatus 진행 상태 배지를 보일지. 같은 상태끼리 묶인 구역(새 주문 요청, 완료한 주문)에서는 숨긴다.
 * @param showDate 지난 주문 목록에서 주문한 날짜와 시각을 적는다.
 */
@Composable
internal fun OrderCard(o: ShopperOrderSummaryDto, onClick: () -> Unit, showStatus: Boolean = true, showDate: Boolean = false) {
    val split = o.splitRoom
    Column(Modifier.clip(RoundedCornerShape(BcRadius.card.dp)).clickable(onClickLabel = "주문 보기", onClick = onClick)) {
        BcCard {
            Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
                PurchaseKindIcon(split = split != null)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                            // 상품이 모두 품절돼 닫힌 방은 상품명이 없다.
                            Text(
                                (split?.let { it.productsText.ifEmpty { "소분 구매" } } ?: "상품 ${o.itemCount}개").breakAtSpacesOnly(),
                                // 긴 상품명이 두 줄이 될 때 마지막 한두 글자만 넘어가지 않게 두 줄을 고르게 나눈다.
                                style = BcType.body15Medium.copy(lineBreak = LineBreak.Heading), color = BcColor.Navy, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                            )
                            // 소분 방은 주문이 여러 개라 번호를 적지 않는다.
                            if (split == null) Text("#${o.id}", style = BcType.caption12, color = BcColor.Sub, modifier = Modifier.alignByBaseline())
                        }
                        if (showStatus) StatusPill(o.status)
                    }
                    // 매장은 거의 같으니 회색으로 낮추고, 카드마다 다른 배송지만 진하게 적는다.
                    val destination = split?.let { "배송지 ${it.orders.size}곳" } ?: o.destination
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = BcColor.Sub)) { append(if (destination != null) "${o.storeName} → " else o.storeName) }
                            if (destination != null) append(destination)
                        },
                        style = BcType.caption12, color = BcColor.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    DeliveryTimeLine(o.deliveryDate, o.deliveryTime)
                    if (showDate) Text("${formatDayTime(o.createdAt)} 주문", style = BcType.caption12, color = BcColor.Sub)
                }
            }
        }
    }
}

/** 낱말 중간에서 줄이 바뀌지 않게 붙어 있는 글자 사이에 폭 없는 붙임 문자(U+2060)를 넣는다. 줄은 띄어쓰기에서만 바뀐다. */
private fun String.breakAtSpacesOnly() = replace(Regex("(?<=\\S)(?=\\S)"), "\u2060")

/** 구매 종류 아이콘 칸: 일반 구매는 연파랑 바탕에 카트, 소분 구매는 연노랑 바탕에 상자. 색만으로 구분하지 않게 그림도 다르다. */
@Composable
private fun PurchaseKindIcon(split: Boolean) {
    Box(
        Modifier.size(40.dp).clip(RoundedCornerShape(BcRadius.thumbnail.dp)).background(if (split) BcColor.AmberSurface else BcColor.InfoSurface),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (split) BcIcons.navGroupBuy else BcIcons.cart, if (split) "소분 구매" else "일반 구매",
            tint = if (split) BcColor.AmberText else BcColor.Primary, modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
internal fun StatusPill(status: OrderStatus) {
    val (bg, fg) = when (status) {
        OrderStatus.PLACED -> BcColor.PinkSurface to BcColor.Accent
        OrderStatus.COMPLETED -> BcColor.SuccessSurface to BcColor.SuccessText
        OrderStatus.CANCELED -> BcColor.ErrorSurface to BcColor.ErrorText
        else -> BcColor.InfoSurface to BcColor.Primary
    }
    Row(
        Modifier.clip(CircleShape).background(bg).padding(horizontal = BcSpace.sm.dp, vertical = BcSpace.xs.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
    ) {
        Spacer(Modifier.size(8.dp).clip(CircleShape).background(fg))
        Text(status.shopperLabel, style = BcType.label12, color = fg)
    }
}

@Preview(showBackground = true, heightDp = 900)
@Composable
private fun ShopperHomePreview() = BigCartTheme {
    ShopperHomeContent(
        UiState.Success(
            ShopperHomeData(
                FakeShopperData.myOrders.map(FakeShopperData::summary),
                FakeShopperData.available.map(FakeShopperData::summary),
            ),
        ),
        onOrder = {},
    )
}
