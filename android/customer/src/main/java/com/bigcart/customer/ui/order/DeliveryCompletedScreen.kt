package com.bigcart.customer.ui.order

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.ProductThumb
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.designsystem.SectionHeader
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.fcm.FcmEventBus
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.navigation.Route
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderItemDto
import com.bigcart.core.network.dto.OrderStatusHistoryDto
import com.bigcart.customer.data.repository.OrderRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

/*
 * 배달 완료 화면(시안 Customer_deliveryCompletedScreen, 문구는 "수령 완료" 대신 "배달 완료").
 * 받은 상품(PICKED)마다 사진 아래 "상품평" 버튼을 두고 그 상품의 상품평 쓰기 화면으로 보낸다.
 * 주문 정보는 주문 상세와 같은 GET /api/orders/{id} 응답을 표시만 한다.
 */

@HiltViewModel
class DeliveryCompletedViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: OrderRepository,
) : ViewModel() {
    val orderId = savedStateHandle.toRoute<Route.DeliveryCompleted>().orderId
    private val _state = MutableStateFlow<UiState<OrderDetailDto>>(UiState.Loading)
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch { FcmEventBus.events.filter { it.orderId == orderId }.collect { load() } }
    }

    fun load() = viewModelScope.launch {
        repo.getOrder(orderId)
            .onSuccess { _state.value = UiState.Success(it) }
            .onFailure { if (_state.value !is UiState.Success) _state.value = UiState.Error(it.message ?: "주문을 불러오지 못했어요.") }
    }
}

/** 받은 상품: 쇼퍼가 담은 품목만. 품절 품목은 환불돼 받지 않았으니 뺀다. */
internal fun receivedItems(o: OrderDetailDto): List<OrderItemDto> = o.items.filter { it.status == ItemStatus.PICKED }

/** 배달을 끝낸 시각. 서버 상태 이력의 COMPLETED 시각이고, 없으면 null. */
internal fun completedAt(history: List<OrderStatusHistoryDto>): LocalDateTime? =
    history.lastOrNull { it.status == OrderStatus.COMPLETED }?.changedAt
        ?.let { runCatching { LocalDateTime.parse(it.take(19)) }.getOrNull() }

/** "오후 6:00" */
internal fun LocalDateTime.koreanClock(): String {
    val ampm = if (hour < 12) "오전" else "오후"
    val h = (hour % 12).let { if (it == 0) 12 else it }
    return "$ampm $h:${minute.toString().padStart(2, '0')}"
}

/** "토요일 오후 6:00" */
internal fun LocalDateTime.koreanDayClock(): String =
    "${dayOfWeek.getDisplayName(TextStyle.FULL, Locale.KOREAN)} ${koreanClock()}"

@Composable
fun DeliveryCompletedScreen(
    onBack: () -> Unit,
    onReview: (Route.ReviewEdit) -> Unit,
    vm: DeliveryCompletedViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    // 상품평을 쓰고 돌아오면 버튼이 "수정"으로 바뀌도록 다시 읽는다.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.load() }
    DeliveryCompletedContent(s, onBack, onReview, onRetry = { vm.load() })
}

/** 상태 없는 본문(미리보기·스냅샷용). */
@Composable
fun DeliveryCompletedContent(
    s: UiState<OrderDetailDto>,
    onBack: () -> Unit,
    onReview: (Route.ReviewEdit) -> Unit = {},
    onRetry: () -> Unit = {},
) {
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("배달 완료", onBack)
        HorizontalDivider(color = BcColor.Line)
        when (s) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "주문을 불러오지 못했어요", s.message, "다시 시도", onRetry)
            is UiState.Success -> {
                DeliveryCompletedBody(s.data, Modifier.weight(1f), onReview)
                BottomActionBar { BcButton("주문 상세 보기", onBack, Modifier.fillMaxWidth()) }
            }
        }
    }
}

@Composable
private fun DeliveryCompletedBody(o: OrderDetailDto, modifier: Modifier, onReview: (Route.ReviewEdit) -> Unit) {
    val doneAt = completedAt(o.history)
    val items = receivedItems(o)
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(BcSpace.lg.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.lg.dp),
    ) {
        // 헤더: 체크 원 + "문 앞에 배달했어요" + 주문 번호·완료 시각
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(BcColor.SuccessSurface), contentAlignment = Alignment.Center) {
                Icon(BcIcons.check, null, tint = BcColor.SuccessText, modifier = Modifier.size(28.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                Text("문 앞에 배달했어요", style = BcType.title20, color = BcColor.Navy)
                Text(
                    listOfNotNull("주문 #${o.id}", doneAt?.koreanDayClock()).joinToString(" · "),
                    style = BcType.body14Regular, color = BcColor.Sub,
                )
            }
        }

        // 배송한 곳 + 배달 완료 안내
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface).padding(BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
        ) {
            Text("배송한 곳", style = BcType.caption12, color = BcColor.Sub)
            // TODO(B-서버): 주문 상세 응답에 address 가 비어 오면 표시할 주소가 없다.
            Text(o.address ?: "등록한 배송지", style = BcType.title18, color = BcColor.Navy)
            Row(
                Modifier.fillMaxWidth().padding(top = BcSpace.xs.dp).clip(RoundedCornerShape(BcRadius.card.dp))
                    .background(BcColor.InfoSurface).padding(BcSpace.lg.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BcSpace.lg.dp),
            ) {
                DoorArt()
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                    Text("문 앞 배달 완료", style = BcType.body15Medium, color = BcColor.Navy)
                    Text(
                        doneAt?.let { "쇼퍼가 ${it.koreanClock()}에 배달을 마쳤어요." } ?: "쇼퍼가 문 앞에 상품을 두었어요.",
                        style = BcType.caption12, color = BcColor.Sub,
                    )
                }
            }
        }

        // F14: 주문 1건이 COMPLETED 가 되면 서버가 Stamp 1개를 쌓는다(명세 4장). 앱은 안내만 한다.
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.PinkSurface).padding(BcSpace.lg.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        ) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(BcColor.Background), contentAlignment = Alignment.Center) {
                Icon(BcIcons.sparkle, null, tint = BcColor.Accent, modifier = Modifier.size(22.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("스탬프 1개를 적립했어요", style = BcType.body15Medium, color = BcColor.Navy)
                Text("장보기 한 번에 스탬프 하나씩 쌓여요.", style = BcType.caption12, color = BcColor.Sub)
            }
        }

        Column {
            SectionHeader("받은 상품", trailing = "${items.size}개")
            if (items.isEmpty()) {
                Text("받은 상품이 없어요.", style = BcType.body14Regular, color = BcColor.Sub, modifier = Modifier.padding(top = BcSpace.md.dp))
            }
            items.forEachIndexed { i, item ->
                if (i > 0) HorizontalDivider(color = BcColor.Line)
                ReceivedItemRow(item, reviewRoute(o.status, item, o.id), onReview)
            }
        }
    }
}

/** 받은 상품 한 줄: 사진(아래에 "상품평" 버튼) + 이름·금액. */
@Composable
private fun ReceivedItemRow(item: OrderItemDto, route: Route.ReviewEdit?, onReview: (Route.ReviewEdit) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = BcSpace.md.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        ReviewPhoto(item, route, onReview)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.name, style = BcType.body15Medium, color = BcColor.Text)
            Text(
                if (item.quantity > 1) "${item.quantity}개 · ${item.price.toWon()}" else item.price.toWon(),
                style = BcType.body14Regular, color = BcColor.Sub,
            )
            if (route?.reviewId != null) Text("상품평을 남겼어요", style = BcType.caption12, color = BcColor.SuccessText)
            // 배달 완료 화면은 수령 완료 주문에서만 열린다. 아직 안 쓴 품목에 서버가 준 쓰기 기한을 알린다.
            reviewDeadlineNote(OrderStatus.COMPLETED, item)?.let { Text(it, style = BcType.caption12, color = BcColor.Sub) }
        }
    }
}

/**
 * 상품 사진 위에 겹친 "상품평" 버튼. 사진·버튼 어디를 눌러도 상품평 쓰기로 간다.
 * 쓸 수 없는 품목(서버가 orderItemId 를 안 줌)은 사진만 보여 준다.
 */
@Composable
private fun ReviewPhoto(item: OrderItemDto, route: Route.ReviewEdit?, onReview: (Route.ReviewEdit) -> Unit) {
    val label = if (route?.reviewId != null) "수정" else "상품평"
    Box(
        Modifier.width(72.dp).height(80.dp)
            .then(if (route != null) Modifier.clickable(role = Role.Button, onClickLabel = "${item.name} 상품평 ${if (route.reviewId != null) "수정" else "쓰기"}") { onReview(route) } else Modifier),
        contentAlignment = Alignment.TopCenter,
    ) {
        ProductThumb(ProductVisual.art(item.name), Modifier.size(64.dp), iconSize = 26, imageUrl = item.imageUrl)
        if (route != null) {
            Text(
                label,
                style = BcType.label12, maxLines = 1, softWrap = false,
                color = if (route.reviewId != null) BcColor.Primary else BcColor.OnPrimary,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .clip(CircleShape)
                    .background(if (route.reviewId != null) BcColor.Background else BcColor.Primary)
                    .border(1.dp, if (route.reviewId != null) BcColor.Line else BcColor.Primary, CircleShape)
                    .padding(horizontal = BcSpace.sm.dp, vertical = 2.dp),
            )
        }
    }
}

/** 시안의 문·상자 그림 대신 토큰 색으로 그린 단순한 문 앞 그림. */
@Composable
private fun DoorArt() {
    Box(Modifier.width(64.dp).height(72.dp)) {
        Box(
            Modifier.width(44.dp).height(72.dp).clip(RoundedCornerShape(BcSpace.xs.dp)).background(BcColor.Background)
                .border(1.dp, BcColor.Line, RoundedCornerShape(BcSpace.xs.dp)),
        )
        Box(
            Modifier.align(Alignment.BottomEnd).size(34.dp, 26.dp).clip(RoundedCornerShape(BcSpace.xs.dp)).background(BcColor.PeachSurface)
                .border(1.dp, BcColor.Line, RoundedCornerShape(BcSpace.xs.dp)),
            contentAlignment = Alignment.Center,
        ) { Icon(BcIcons.truck, null, tint = BcColor.Navy, modifier = Modifier.size(16.dp)) }
    }
}

internal val previewDeliveredOrder = OrderDetailDto(
    id = 1024, storeName = "코스트코 대구점", status = OrderStatus.COMPLETED,
    items = listOf(
        OrderItemDto(1, "플레인 베이글 12입", 1, 8_990, ItemStatus.SOLD_OUT, orderItemId = 11),
        OrderItemDto(2, "무항생제 특란 30구", 1, 9_490, ItemStatus.PICKED, orderItemId = 12),
        OrderItemDto(3, "그릭요거트 1kg", 1, 7_980, ItemStatus.PICKED, orderItemId = 13, reviewId = 7),
        OrderItemDto(4, "우유 2.3L×2", 1, 7_980, ItemStatus.PICKED, orderItemId = 14),
    ),
    itemsAmount = 25_450, serviceFee = 2_600, deliveryFee = 3_500, refundAmount = 8_990, totalAmount = 31_550,
    address = "대구 수성구 · 101동 1203호", createdAt = "2026-12-19T10:00:00",
    history = listOf(OrderStatusHistoryDto(OrderStatus.COMPLETED, "2026-12-19T18:00:00")),
)

/** 서버가 상품평 쓰기 기한을 내려 준 주문. [open] 이 false 면 기한이 지난 주문이다(쓴 글은 그대로 열 수 있다). */
internal fun previewReviewWindowOrder(open: Boolean) = previewDeliveredOrder.copy(
    items = previewDeliveredOrder.items.map {
        if (it.status != ItemStatus.PICKED) it
        else it.copy(reviewableUntil = "2027-01-18", reviewable = open && it.reviewId == null)
    },
)

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun DeliveryCompletedPreview() = BigCartTheme {
    DeliveryCompletedContent(UiState.Success(previewDeliveredOrder), onBack = {})
}

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun DeliveryCompletedReviewDeadlinePreview() = BigCartTheme {
    DeliveryCompletedContent(UiState.Success(previewReviewWindowOrder(open = true)), onBack = {})
}

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun DeliveryCompletedReviewExpiredPreview() = BigCartTheme {
    DeliveryCompletedContent(UiState.Success(previewReviewWindowOrder(open = false)), onBack = {})
}

@Preview(showBackground = true)
@Composable
private fun DeliveryCompletedLoadingPreview() = BigCartTheme { DeliveryCompletedContent(UiState.Loading, onBack = {}) }

@Preview(showBackground = true)
@Composable
private fun DeliveryCompletedErrorPreview() = BigCartTheme { DeliveryCompletedContent(UiState.Error("네트워크 연결을 확인해 주세요."), onBack = {}) }
