package com.bigcart.customer.ui.order

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.bigcart.core.designsystem.AmountLine
import com.bigcart.core.designsystem.BadgeState
import com.bigcart.core.designsystem.BcBottomSheet
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcCard
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.DeliveryProgressCard
import com.bigcart.core.designsystem.DeliveryTimeLine
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.designsystem.NotificationAction
import com.bigcart.core.designsystem.SectionHeader
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.ItemRow
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.OrderStepper
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.designsystem.StatusBadge
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.fcm.FcmEventBus
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.navigation.Route
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.OrderDeliveryDto
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderSummaryDto
import com.bigcart.core.util.NameMasker
import com.bigcart.core.util.openDialer
import com.bigcart.core.util.openMapSearch
import com.bigcart.customer.data.Reorder
import com.bigcart.customer.data.repository.ORDER_PAGE_SIZE
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.ui.common.badge
import com.bigcart.customer.ui.groupbuy.SplitOrderContent
import com.bigcart.customer.ui.common.headline
import com.bigcart.customer.ui.common.stepperLabels
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import javax.inject.Inject

// ---------------- 주문내역 (탭) ----------------

/** 주문내역 끝에서 더 오래된 주문을 불러오는 상태. */
enum class OrderListMore {
    /** 더 받을 주문이 없다. */
    End,
    /** 목록 끝까지 내려가면 다음 묶음을 불러온다. */
    HasMore,
    Loading,
    /** 다음 묶음을 못 받았다. [주문 더 보기]로 다시 시도한다. */
    Failed,
}

@HiltViewModel
class OrderListViewModel @Inject constructor(private val repo: OrderRepository, private val reorder: Reorder) : ViewModel() {
    val reorderState = ReorderState()
    private val _state = MutableStateFlow<UiState<List<OrderSummaryDto>>>(UiState.Loading)
    val state = _state.asStateFlow()
    private val _more = MutableStateFlow(OrderListMore.End)
    val more = _more.asStateFlow()

    init {
        viewModelScope.launch { FcmEventBus.events.collect { load() } }
    }

    /**
     * 최근 주문 묶음을 다시 읽는다(화면 복귀·알림). 이미 더 불러온 오래된 주문은 그 뒤에 남겨 둔다.
     * 목록이 첫 묶음으로 줄어들면 내려가 있던 화면이 튄다. 남겨 둔 주문은 지난 주문이라 상태가 바뀌지 않는다.
     */
    fun load() = viewModelScope.launch {
        repo.getMyOrders()
            .onSuccess { recent ->
                val ids = recent.mapTo(HashSet()) { it.id }
                val older = (_state.value as? UiState.Success)?.data.orEmpty().filter { it.id !in ids }
                _state.value = UiState.Success(recent + older)
                if (older.isEmpty() && _more.value != OrderListMore.Loading) {
                    _more.value = if (recent.size < ORDER_PAGE_SIZE) OrderListMore.End else OrderListMore.HasMore
                }
            }
            .onFailure { _state.value = UiState.Error(it.message ?: "주문내역을 불러오지 못했어요.") }
    }

    /** 지금 목록의 마지막 주문보다 오래된 주문 묶음을 이어 붙인다. */
    fun loadMore() {
        val last = (_state.value as? UiState.Success)?.data?.lastOrNull() ?: return
        if (_more.value != OrderListMore.HasMore && _more.value != OrderListMore.Failed) return
        _more.value = OrderListMore.Loading
        viewModelScope.launch {
            repo.getMyOrdersBefore(last.id)
                .onSuccess { page ->
                    val loaded = (_state.value as? UiState.Success)?.data.orEmpty()
                    val ids = loaded.mapTo(HashSet()) { it.id }
                    // 나눠 주지 않는 이전 서버는 전체를 다시 준다. 이미 있는 주문은 빼고, 새로 온 것이 없으면 끝으로 본다.
                    val added = page.filter { it.id !in ids }
                    if (_state.value is UiState.Success) _state.value = UiState.Success(loaded + added)
                    _more.value = if (added.isEmpty() || page.size < ORDER_PAGE_SIZE) OrderListMore.End else OrderListMore.HasMore
                }
                .onFailure { _more.value = OrderListMore.Failed }
        }
    }

    fun reorder(orderId: Long) = viewModelScope.launch { reorderState.run(orderId, reorder) }
}

@Composable
fun OrderListScreen(
    onOrder: (Long) -> Unit,
    vm: OrderListViewModel = hiltViewModel(),
    onCart: () -> Unit = {},
    /** 시안 12-21 [다시 담기] → 장바구니에 다시 담기 확인 화면. null 이면 바로 담는다(이전 동작). */
    onReorder: ((Long) -> Unit)? = null,
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val more by vm.more.collectAsStateWithLifecycle()
    val reordering by vm.reorderState.running.collectAsStateWithLifecycle()
    ReorderEffect(vm.reorderState, onCart)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.load() }
    Column(Modifier.fillMaxSize().background(BcColor.Surface)) {
        DetailTopAppBar("주문내역", onBack = null)
        when (val d = s) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "주문내역을 불러오지 못했어요", d.message, "다시 시도", { vm.load() })
            is UiState.Success -> if (d.data.isEmpty()) {
                ContentState(BcIcons.orders, "아직 주문한 내역이 없어요", "AI 장보기로 1분 만에 주문해 보세요")
            } else {
                // 시안 12-21 customerOrderHistoryScreen: "진행 중인 주문" / "지난 주문 N건" 으로 나눠 카드로 보여 준다.
                val (past, active) = d.data.partition { it.status.isPast }
                LazyColumn(
                    contentPadding = PaddingValues(BcSpace.lg.dp),
                    verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
                ) {
                    if (active.isNotEmpty()) {
                        item { SectionHeader("진행 중인 주문", trailing = "${active.size}건") }
                        items(active, key = { it.id }) { o -> OrderHistoryCard(o, { onOrder(o.id) }) }
                    }
                    if (past.isNotEmpty()) {
                        // 아직 다 불러오지 않았으면 지금까지 받은 건수다.
                        item { SectionHeader("지난 주문", trailing = if (more == OrderListMore.End) "${past.size}건" else "${past.size}건 이상") }
                        items(past, key = { it.id }) { o ->
                            // 소분 주문은 묶음의 일부라 장바구니에 다시 담을 수 없다.
                            if (o.splitRoom != null) OrderHistoryCard(o, { onOrder(o.id) })
                            else OrderHistoryCard(o, { onOrder(o.id) }) {
                                BcButton(
                                    if (reordering == o.id) "담는 중..." else "다시 담기", { onReorder?.invoke(o.id) ?: vm.reorder(o.id) },
                                    Modifier.fillMaxWidth(), type = BcButtonType.Secondary, enabled = reordering == null,
                                )
                            }
                        }
                    }
                    when (more) {
                        OrderListMore.End -> Unit
                        OrderListMore.Failed -> item(key = "more") {
                            BcButton("주문 더 보기", { vm.loadMore() }, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
                        }
                        OrderListMore.HasMore, OrderListMore.Loading -> item(key = "more") {
                            // 이 줄이 화면에 들어오면(목록 끝) 다음 묶음을 불러온다. 묶음이 붙은 뒤에도 보이면 또 불러온다.
                            LaunchedEffect(d.data.size) { vm.loadMore() }
                            Box(Modifier.fillMaxWidth().padding(BcSpace.md.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        }
                    }
                }
            }
        }
    }
}

/** 주문내역 카드에 쓰는 상태 이름. 시안은 완료를 "배달 완료" 로 적는다(진행 바 라벨은 그대로 둔다). */
private fun OrderStatus.historyLabel() = if (this == OrderStatus.COMPLETED) "배달 완료" else label

/** 시안 12-21 주문내역 카드: "주문 #1024" + 상태 배지, 매장, 문 앞 배송·주문일, 상품 금액, 아래 버튼. */
@Composable
private fun OrderHistoryCard(o: OrderSummaryDto, onClick: () -> Unit, bottom: (@Composable () -> Unit)? = null) {
    val shape = RoundedCornerShape(BcRadius.card.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(BcColor.Background).border(1.dp, BcColor.Line, shape)
            .clickable(onClickLabel = "주문 상세 보기", onClick = onClick).padding(BcSpace.lg.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("주문 #${o.id}", style = BcType.title18, color = BcColor.Navy, modifier = Modifier.weight(1f))
            val done = o.status == OrderStatus.COMPLETED
            val canceled = o.status == OrderStatus.CANCELED
            Text(
                o.status.historyLabel(), style = BcType.label12,
                color = if (done) BcColor.SuccessText else if (canceled) BcColor.ErrorText else BcColor.Primary,
                modifier = Modifier.clip(RoundedCornerShape(BcRadius.button.dp))
                    .background(if (done) BcColor.SuccessSurface else if (canceled) BcColor.ErrorSurface else BcColor.InfoSurface)
                    .padding(horizontal = BcSpace.md.dp, vertical = BcSpace.xs.dp),
            )
        }
        Text(if (o.splitRoom != null) "소분 구매 · ${o.storeName}" else o.storeName, style = BcType.body15Medium, color = BcColor.Text)
        DeliveryTimeLine(o.deliveryDate, o.deliveryTime)
        // TODO(B-서버): 목록 응답에 품목 이름이 없어 "상품 N개" 로 보여 준다(시안: 품목 3줄).
        Text("문 앞 배송 · ${o.createdAt.take(10).replace('-', '.')} 주문", style = BcType.caption12, color = BcColor.Sub)
        Text("상품 ${o.itemCount}개", style = BcType.body14Regular, color = BcColor.Text)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("상품 금액", style = BcType.caption12, color = BcColor.Sub, modifier = Modifier.weight(1f))
            Text(o.totalAmount.toWon(), style = BcType.price, color = BcColor.Navy)
        }
        bottom?.invoke()
    }
}

// ---------------- 주문 상세 (기획서 ③ 실시간 주문 현황) ----------------

@HiltViewModel
class OrderDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: OrderRepository,
    private val reorder: Reorder,
) : ViewModel() {
    val reorderState = ReorderState()
    val orderId = savedStateHandle.toRoute<Route.OrderDetail>().orderId
    private val _state = MutableStateFlow<UiState<OrderDetailDto>>(UiState.Loading)
    val state = _state.asStateFlow()
    val error = MutableStateFlow<String?>(null)

    init {
        // 이 주문의 FCM 이벤트가 오면 바로 재조회한다.
        viewModelScope.launch { FcmEventBus.events.filter { it.orderId == orderId }.collect { load() } }
    }

    fun load() = viewModelScope.launch { fetch() }

    private suspend fun fetch() {
        repo.getOrder(orderId)
            .onSuccess { _state.value = UiState.Success(it) }
            .onFailure { if (_state.value !is UiState.Success) _state.value = UiState.Error(it.message ?: "주문을 불러오지 못했어요.") }
    }

    /**
     * SCRUM-95: 화면이 보이는 동안 [intervalMs] 마다 재조회한다. FCM 이 늦거나 오지 않아도
     * 쇼퍼가 담은 품목·상태가 화면을 나갔다 오지 않고 바뀌게 한다.
     * 수령 완료·취소가 되면 더 바뀔 것이 없어 끝난다. 화면이 가려지면 호출한 쪽이 취소한다.
     */
    suspend fun pollWhileVisible(intervalMs: Long = POLL_INTERVAL_MS) {
        while (true) {
            delay(intervalMs)
            if ((_state.value as? UiState.Success)?.data?.status?.isFinal == true) return
            fetch()
        }
    }

    fun reorder() = viewModelScope.launch { reorderState.run(orderId, reorder) }

    fun cancel() = viewModelScope.launch {
        repo.cancelOrder(orderId)
            .onSuccess { load() }
            .onFailure { e -> error.value = (e as? ApiException)?.code?.message ?: "취소하지 못했어요." }
    }

    companion object {
        const val POLL_INTERVAL_MS = 10_000L
    }
}

/** 더 바뀌지 않는 상태. 이때는 주기 재조회를 멈춘다. */
internal val OrderStatus.isFinal get() = this == OrderStatus.COMPLETED || this == OrderStatus.CANCELED

/**
 * 주문 상세 (피그마 orderReceivedScreen · orderDetailScreen · orderAllOutOfStockScreen).
 * 상태 배너 → "주문 #id · 수령 방식" → 스테퍼 카드 → 품목 카드 → 금액 → 하단 버튼 1개.
 */
@Composable
fun OrderDetailScreen(
    onBack: () -> Unit,
    onNotifications: () -> Unit = {},
    onOrderList: () -> Unit = onBack,
    vm: OrderDetailViewModel = hiltViewModel(),
    onCart: () -> Unit = {},
    onReview: (Route.ReviewEdit) -> Unit = {},
    /** 배달 완료 화면(받은 상품·상품평 버튼)을 연다. */
    onDeliveryCompleted: (Long) -> Unit = {},
) {
    val reordering by vm.reorderState.running.collectAsStateWithLifecycle()
    ReorderEffect(vm.reorderState, onCart)
    val s by vm.state.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.load() } // 재진입 시 재조회
    // 화면이 보이는 동안만 주기 재조회(SCRUM-95). 다른 화면·백그라운드로 가면 멈추고 돌아오면 다시 시작한다.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(vm, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) { vm.pollWhileVisible() }
    }
    // 소분 주문은 알림(주문 번호만 있음)이나 주문내역에서 이 화면으로 들어온다. 한 명만 취소하거나 다시 담을 수 없어 배달 과정으로 보여 준다.
    if ((s as? UiState.Success)?.data?.splitRoom != null) {
        SplitOrderContent(s, onBack, onRetry = { vm.load() }, onReview = onReview)
        return
    }
    val context = LocalContext.current
    // 취소는 되돌릴 수 없어 한 번 더 묻는다(실기기 확인 2026-12-18: 버튼 한 번에 바로 취소됐다).
    var confirmCancel by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("주문 상세", onBack, actions = { NotificationAction(onNotifications) })
        when (val d = s) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "주문을 불러오지 못했어요", d.message, "다시 시도", { vm.load() })
            is UiState.Success -> {
                val o = d.data
                OrderDetailBody(o, error, Modifier.weight(1f), onReview, onDeliveryCompleted = { onDeliveryCompleted(o.id) })
                // 서버는 쇼퍼가 맡아 일하는 동안에만 전화번호를 준다(2026-12-28). 번호가 없으면 전화 버튼을 숨긴다.
                val barHasButton = o.status == OrderStatus.PLACED || o.status.isPast || o.shopperPhone != null
                if (barHasButton) BottomActionBar {
                    when {
                        // 고객 취소는 PLACED 에서만 노출. 실제 허용 여부는 서버가 판단한다.
                        o.status == OrderStatus.PLACED ->
                            BcButton("주문 취소", { confirmCancel = true }, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
                        o.status == OrderStatus.CANCELED ->
                            Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                                BcButton("주문내역 보기", onOrderList, Modifier.weight(1f), type = BcButtonType.Secondary)
                                ReorderButton(reordering != null, { vm.reorder() }, Modifier.weight(1f))
                            }
                        // F18: 받은 뒤에도 매장 위치를 쓸 수 있게 둔다. 쇼퍼 전화는 번호를 주던 이전 서버에서만 보인다.
                        o.status == OrderStatus.COMPLETED -> Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                                BcButton("매장 길 찾기", { openMapSearch(context, o.storeName) }, Modifier.weight(1f), type = BcButtonType.Secondary)
                                if (o.shopperPhone != null) BcButton(
                                    "쇼퍼에게 전화", { openDialer(context, o.shopperPhone) },
                                    Modifier.weight(1f), type = BcButtonType.Secondary,
                                )
                            }
                            ReorderButton(reordering != null, { vm.reorder() }, Modifier.fillMaxWidth())
                        }
                        else -> BcButton(
                            "쇼퍼에게 문의",
                            { openDialer(context, o.shopperPhone) },
                            Modifier.fillMaxWidth(), type = BcButtonType.Secondary,
                        )
                    }
                }
            }
        }
    }
        // 화면이 다시 불러와져 PLACED 가 아니게 되면(쇼퍼 배정 등) 시트도 닫힌다.
        if (confirmCancel && (s as? UiState.Success)?.data?.status == OrderStatus.PLACED) {
            CancelConfirmSheet(
                onConfirm = { confirmCancel = false; vm.cancel() },
                onDismiss = { confirmCancel = false },
            )
        }
    }
}

/** 주문 취소 확인. 확인 전까지 서버에 아무것도 보내지 않는다. */
@Composable
private fun CancelConfirmSheet(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    BcBottomSheet(onDismiss) {
        Text("주문을 취소할까요?", style = BcType.title20, color = BcColor.Navy)
        Text("취소한 주문은 되돌릴 수 없어요. 결제된 금액은 자동 환불돼요.", style = BcType.body14Regular, color = BcColor.Text)
        BcButton("주문 취소", onConfirm, Modifier.fillMaxWidth())
        BcButton("계속 주문하기", onDismiss, Modifier.fillMaxWidth(), type = BcButtonType.Text)
    }
}

/** 진행 바·품목·금액. 소분 구매 배달 과정(SplitOrderScreen)도 같은 것을 쓴다. */
@Composable
internal fun OrderDetailBody(
    o: OrderDetailDto,
    error: String?,
    modifier: Modifier,
    onReview: (Route.ReviewEdit) -> Unit,
    /** null 이면 "받은 상품·상품평 보기" 를 숨긴다(소분 구매). */
    onDeliveryCompleted: (() -> Unit)? = {},
    placedMessage: String = "인증된 쇼퍼를 배정하고 있어요. 배정 전에 주문을 취소할 수 있어요.",
) {
    val canceled = o.status == OrderStatus.CANCELED
    val allSoldOut = o.items.isNotEmpty() && o.items.all { it.status == ItemStatus.SOLD_OUT }
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        when {
            o.status == OrderStatus.PLACED -> NoticeCard(
                "주문을 접수했어요", placedMessage, NoticeTone.Info, large = true,
            )
            canceled && allSoldOut -> NoticeCard(
                "품절로 주문이 취소됐어요", "모든 상품이 품절됐어요. 상품 금액과 수수료·배송비를 포함해 전액 환불돼요.", NoticeTone.Error, large = true,
            )
            canceled -> NoticeCard("주문이 취소됐어요", "결제된 금액은 자동 환불돼요.", NoticeTone.Neutral, large = true)
            o.status == OrderStatus.COMPLETED && onDeliveryCompleted == null ->
                NoticeCard("배달을 완료했어요", "문 앞에 도착한 상품을 확인해 주세요.", NoticeTone.Success, large = true)
            o.status == OrderStatus.COMPLETED && onDeliveryCompleted != null -> NoticeCard(
                "배달을 완료했어요", "받은 상품을 확인하고 상품평을 남겨 주세요.", NoticeTone.Success, large = true,
            ) { BcButton("받은 상품·상품평 보기", onDeliveryCompleted, type = BcButtonType.Text) }
            else -> Unit // 진행 중 안내는 FCM 푸시(시스템 알림)로 받는다.
        }
        Text("주문 #${o.id} · 문 앞 배송", style = BcType.body14Medium, color = BcColor.Text)
        // 고객이 고른 희망 시간이다. TODO(명세 9장): 피그마의 "오늘 오후 6시 예정" 같은 예상 시각은 API 에 없다.
        DeliveryTimeLine(o.deliveryDate, o.deliveryTime)
        if (!canceled) OrderStepper(stepperLabels, o.status.step)
        // 배송 중일 때만 서버가 준다. 쇼퍼가 나에게 다가오는 막대(소분 구매에서도 쇼퍼와 나만 보인다).
        o.delivery?.let { DeliveryProgress(it) }

        val picked = o.items.count { it.status == ItemStatus.PICKED }
        when {
            // 고객이 취소한 주문은 담은 수가 의미 없으니 접수 때와 같은 제목만 둔다.
            o.status == OrderStatus.PLACED || (canceled && !allSoldOut) -> SectionHeader("주문한 상품")
            canceled -> SectionHeader("품절 상품")
            else -> SectionHeader("품목별 진행 현황", trailing = "${o.items.size}개 중 ${picked}개 담음")
        }
        Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
            o.items.forEach { item ->
                ItemRow(
                    name = item.name,
                    detail = "${item.quantity}개 · ${item.price.toWon()}",
                    art = ProductVisual.art(item.name),
                    badge = item.status.badge(o.status),
                    imageUrl = item.imageUrl,
                    actions = reviewActions(o.status, item, o.id, onReview),
                )
            }
        }
        if (o.status != OrderStatus.PLACED && !canceled) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface).padding(BcSpace.md.dp)) {
                AmountLine("상품 금액", o.itemsAmount.toWon())
                if (o.serviceFee > 0) AmountLine("대행 수수료", o.serviceFee.toWon())
                if (o.deliveryFee > 0) AmountLine("배송비", o.deliveryFee.toWon())
                if (o.refundAmount > 0) {
                    AmountLine("품절 자동 환불", "−${o.refundAmount.toWon()}", valueColor = BcColor.ErrorText, labelColor = BcColor.ErrorText)
                }
                val label = when {
                    o.status.step >= OrderStatus.PAID.step -> "결제 금액"
                    o.refundAmount > 0 -> "환불 반영 상품 금액"
                    else -> "결제 예정 금액"
                }
                AmountLine(label, o.totalAmount.toWon(), emphasize = true)
            }
        }
        error?.let { Text(it, style = BcType.caption12, color = BcColor.ErrorText) }
    }
}

/** 배달 현황. 위치(%)·사진·먼저 들를 배송지 수는 모두 서버가 준 값이고 여기서는 그리기만 한다. */
@Composable
internal fun DeliveryProgress(d: OrderDeliveryDto, modifier: Modifier = Modifier) = DeliveryProgressCard(
    shopperPercent = d.progressPercent,
    estimated = d.estimated,
    shopperImagePath = d.shopperProfileImageUrl,
    myImagePath = d.myProfileImageUrl,
    modifier = modifier,
    remainingStops = d.remainingStopsBeforeMe,
    // 주문 상세를 다시 불러오는 간격과 같게 해서, 다음 값이 올 때까지 쇼퍼가 멈추지 않고 움직인다.
    refreshMs = OrderDetailViewModel.POLL_INTERVAL_MS.toInt(),
)

/** 배송 중인 일반 주문. 쇼퍼 앱이 보낸 위치로 절반쯤 왔다. */
internal val previewDeliveringOrder = previewDeliveredOrder.copy(
    status = OrderStatus.DELIVERING, shopperName = "박도형", shopperPhone = "010-0000-0000", history = emptyList(),
    delivery = OrderDeliveryDto(progressPercent = 45, estimated = false),
)

@Preview(showBackground = true, widthDp = 360, heightDp = 1100, name = "배달 완료 · 상품평 쓰기 기한 안내")
@Composable
private fun OrderReviewDeadlinePreview() = BigCartTheme {
    OrderDetailBody(previewReviewWindowOrder(open = true), error = null, modifier = Modifier, onReview = {})
}

@Preview(showBackground = true, widthDp = 360, heightDp = 1100, name = "배달 완료 · 상품평 쓰기 기한이 지남")
@Composable
private fun OrderReviewExpiredPreview() = BigCartTheme {
    OrderDetailBody(previewReviewWindowOrder(open = false), error = null, modifier = Modifier, onReview = {})
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800, name = "배송 중 · 배달 현황")
@Composable
private fun OrderDeliveringPreview() = BigCartTheme { OrderDetailBody(previewDeliveringOrder, error = null, modifier = Modifier, onReview = {}) }

@Preview(showBackground = true, widthDp = 360, heightDp = 800, name = "배송 중 · 쇼퍼 위치를 못 받아 추정")
@Composable
private fun OrderDeliveringEstimatedPreview() = BigCartTheme {
    OrderDetailBody(
        previewDeliveringOrder.copy(delivery = OrderDeliveryDto(progressPercent = 20, estimated = true)),
        error = null, modifier = Modifier, onReview = {},
    )
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800, name = "배송 중 · 배달 현황을 주지 않는 이전 서버")
@Composable
private fun OrderDeliveringWithoutProgressPreview() = BigCartTheme {
    OrderDetailBody(previewDeliveringOrder.copy(delivery = null), error = null, modifier = Modifier, onReview = {})
}