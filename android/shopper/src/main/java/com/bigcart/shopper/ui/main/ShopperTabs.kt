package com.bigcart.shopper.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcCard
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcSubTabs
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.ProfileAvatar
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.ContentStateCard
import com.bigcart.core.designsystem.DeliveryTimeLine
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.designsystem.NotificationAction
import com.bigcart.core.designsystem.ProductThumb
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.designsystem.SectionHeader
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.MembershipStatusDto
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperOrderItemDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.shopper.data.repository.SplitDelivery
import com.bigcart.shopper.data.repository.SplitDeliveryStop
import com.bigcart.shopper.device.formatDistance
import com.bigcart.shopper.ui.common.buyText
import com.bigcart.shopper.ui.common.ShopperModeBadge
import com.bigcart.shopper.ui.common.formatDayTime
import com.bigcart.shopper.ui.common.formatKoreanTime
import com.bigcart.shopper.ui.common.shopperLabel
import com.bigcart.shopper.ui.home.ShopperBell
import com.bigcart.shopper.ui.home.ShopperHomeData
import com.bigcart.shopper.ui.common.onePerSplitRoom
import com.bigcart.shopper.ui.common.productsText

/*
 * 쇼퍼 하단 탭 시안(docs/figma/shopper 의 pickingTabScreen · deliveryTabScreen · myTabScreen, 2026-12-20).
 * 시안의 픽업존·보관함·NFC 문구는 픽업 수령이 빠져서(2026-12-14) 문 앞 배송·사진 인증으로 바꿨다.
 * 시안의 "오후 6시 수령 예정"은 서버에 예정 시각이 없어 표시하지 않는다.
 * 버튼은 주문 화면을 열기만 하고, 상태를 바꾸는 동작은 주문 화면에서 한다.
 */

/** 배달 탭의 "장볼 주문": 수락하고 매장으로 가는 중이거나 매장에서 장보는 중인 내 주문. */
private val pickingStatuses = setOf(OrderStatus.ASSIGNED, OrderStatus.SHOPPING)

/** 배달 탭의 "진행 중인 배달": 결제를 마치고 배송 출발 전이거나 배송 중인 내 주문(문 앞 배송). */
private val deliveryStatuses = setOf(OrderStatus.PAID, OrderStatus.DELIVERING)

private val CardShape = RoundedCornerShape(BcRadius.card.dp)
private val ThumbShape = RoundedCornerShape(BcRadius.thumbnail.dp)

// ---------------- 공통 ----------------

/** 시안 탭 상단: 큰 제목 + 쇼퍼 모드 배지 + 종 버튼 + 아래 선. */
@Composable
private fun TabTopBar(title: String, bell: ShopperBell, tabs: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().background(BcColor.Background).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = BcSpace.lg.dp, end = BcSpace.sm.dp, top = BcSpace.xs.dp, bottom = BcSpace.xs.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
        ) {
            Text(title, style = BcType.title24, color = BcColor.Text, modifier = Modifier.weight(1f))
            ShopperModeBadge()
            NotificationAction(bell.onClick, bell.hasUnread)
        }
        tabs?.invoke()
        HorizontalDivider(color = BcColor.Line)
    }
}

/** 주문 목록 탭의 로딩·오류·당겨서 새로고침 틀. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> OrdersTab(
    title: String,
    bell: ShopperBell,
    state: UiState<T>,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    /** 상단 바 아래 세부 탭(없으면 탭 없이). */
    tabs: (@Composable () -> Unit)? = null,
    content: LazyListScope.(T) -> Unit,
) {
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        TabTopBar(title, bell, tabs)
        when (state) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "주문을 불러오지 못했어요", state.message, "다시 시도", onRetry)
            is UiState.Success -> PullToRefreshBox(refreshing, onRefresh, Modifier.fillMaxSize()) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = BcSpace.lg.dp, top = BcSpace.lg.dp, end = BcSpace.lg.dp, bottom = BcSpace.lg.dp + com.bigcart.core.designsystem.LocalBottomNavInset.current),
                    verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
                ) { content(state.data) }
            }
        }
    }
}

@Composable
private fun Pill(text: String, background: Color, color: Color) {
    Text(
        text, style = BcType.label12, color = color, maxLines = 1,
        modifier = Modifier.clip(CircleShape).background(background).padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.xs.dp),
    )
}

@Composable
private fun ActiveOrderCard(o: ShopperOrderSummaryDto, button: String, onClick: () -> Unit, content: @Composable () -> Unit) =
    ActiveCard(o.splitRoom?.title ?: "주문 #${o.id}", o.status, button, onClick, content = content)

/** 시안의 연파랑 주문 카드: 제목(주문 번호) + 상태 알약 + 내용 + 큰 버튼. */
@Composable
private fun ActiveCard(title: String, status: OrderStatus, button: String, onClick: () -> Unit, enabled: Boolean = true, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(CardShape).background(BcColor.InfoSurface).padding(BcSpace.lg.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = BcType.title18, color = BcColor.Navy, modifier = Modifier.weight(1f))
            Pill(status.shopperLabel, BcColor.Background, BcColor.Primary)
        }
        content()
        BcButton(button, onClick, Modifier.fillMaxWidth(), enabled = enabled)
    }
}

// ---------------- 배달 탭의 장보기 카드 (시안 pickingTabScreen) ----------------

@Composable
private fun PickingCard(o: ShopperOrderSummaryDto, detail: ShopperOrderDetailDto?, onClick: () -> Unit) {
    val pending = detail?.items?.count { it.status == ItemStatus.PENDING }
    val button = when {
        o.status == OrderStatus.ASSIGNED -> "매장 도착하러 가기"
        pending == 0 -> "영수증 단계로 가기"
        else -> "장보기 계속하기"
    }
    ActiveOrderCard(o, button, onClick) {
        Text(
            o.splitRoom?.let { "소분 구매 · 배송지 ${it.orders.size}곳" } ?: listOfNotNull("문 앞 배송", o.destination ?: detail?.address).joinToString(" · "),
            style = BcType.body14Regular, color = BcColor.NeutralText, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        DeliveryTimeLine(o.deliveryDate, o.deliveryTime)
        // 매장에 도착하기 전에는 담은 품목이 없어 진행 막대를 그리지 않는다.
        if (detail == null || pending == null || o.status == OrderStatus.ASSIGNED) {
            Text(o.splitRoom?.let { "${it.productsText} · ${it.buyText}" } ?: "상품 ${o.itemCount}개", style = BcType.body14Medium, color = BcColor.Navy)
        } else {
            val picked = detail.items.count { it.status == ItemStatus.PICKED }
            val soldOut = detail.items.count { it.status == ItemStatus.SOLD_OUT }
            Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("품목 처리 현황", style = BcType.body14Medium, color = BcColor.Navy, modifier = Modifier.weight(1f))
                    Text("${picked + soldOut} / ${detail.items.size}개", style = BcType.label12, color = BcColor.Primary)
                }
                TrackBar(if (detail.items.isEmpty()) 0f else (picked + soldOut).toFloat() / detail.items.size)
                Text(
                    listOfNotNull("${picked}개 담음", "${soldOut}개 품절".takeIf { soldOut > 0 }, "${pending}개 남음".takeIf { pending > 0 }).joinToString(" · "),
                    style = BcType.caption12, color = BcColor.NeutralText,
                )
            }
        }
    }
}

@Composable
private fun TrackBar(fraction: Float) {
    Box(Modifier.fillMaxWidth().height(BcSpace.sm.dp).clip(CircleShape).background(BcColor.PrimaryTrack)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(BcSpace.sm.dp).clip(CircleShape).background(BcColor.Primary))
    }
}

/** @param orderId 장보는 주문이 여러 건일 때만 어느 주문 품목인지 보여 준다. */
@Composable
private fun NextItemCard(item: ShopperOrderItemDto, orderId: Long?, split: Boolean, onClick: () -> Unit) {
    BcCard(Modifier.fillMaxWidth().clip(CardShape).clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
            ProductThumb(ProductVisual.art(item.name), Modifier.size(48.dp), inCircle = false, imageUrl = item.imageUrl)
            Column(Modifier.weight(1f)) {
                Text(
                    if (split) "${item.name} · 1묶음" else if (item.quantity > 1) "${item.name} · ${item.quantity}개" else item.name,
                    style = BcType.body14Medium, color = BcColor.Text,
                )
                Text(
                    listOfNotNull(orderId?.let { "주문 #$it" }, item.zone).joinToString(" · "),
                    style = BcType.caption12, color = BcColor.NeutralText,
                )
            }
            Pill("찾는 중", BcColor.InfoSurface, BcColor.Primary)
        }
    }
}

// ---------------- 배달 탭 (시안 deliveryTabScreen) ----------------

/** 배달 탭 안의 세부 탭. 모양은 고객 장바구니의 "일반 구매 | 소액 구매"와 같다. */
enum class DeliveryPurchaseTab(val label: String) { Regular("일반 구매"), Split("소분 구매") }

/** 소분 구매 세부 탭의 상태와 동작. */
data class SplitDeliveryUi(
    val state: UiState<List<SplitDelivery>> = UiState.Success(emptyList()),
    val refreshing: Boolean = false,
    val onRetry: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    /** 서버 요청 중인 방(버튼을 막는다). */
    val busyRoomId: Long? = null,
    /** 배송 출발(방 id). */
    val onDepart: (Long) -> Unit = {},
    /** 문 앞 사진을 찍어 배송지 한 곳을 인증한다(방 id, 주문 id). */
    val onDoorPhoto: (Long, Long) -> Unit = { _, _ -> },
    /** 지도 앱으로 배송지 길 찾기(주소). */
    val onDirections: (String) -> Unit = {},
)

/** 다른 하단 탭에 다녀오면 "일반 구매"부터 보여 준다. */
@Composable
internal fun ShopperDeliveryTab(
    state: UiState<ShopperHomeData>,
    onOrder: (Long) -> Unit,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    bell: ShopperBell,
    split: SplitDeliveryUi = SplitDeliveryUi(),
    initialTab: DeliveryPurchaseTab = DeliveryPurchaseTab.Regular,
) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    val tabs: @Composable () -> Unit = {
        BcSubTabs(DeliveryPurchaseTab.entries.map { it.label }, tab.ordinal, { tab = DeliveryPurchaseTab.entries[it] })
    }
    when (tab) {
        DeliveryPurchaseTab.Regular -> RegularDeliveryList(state, onOrder, onRetry, refreshing, onRefresh, bell, tabs)
        DeliveryPurchaseTab.Split -> SplitDeliveryList(split, (state as? UiState.Success)?.data, onOrder, bell, tabs)
    }
}

@Composable
private fun SplitDeliveryList(split: SplitDeliveryUi, home: ShopperHomeData?, onOrder: (Long) -> Unit, bell: ShopperBell, tabs: @Composable () -> Unit) =
    OrdersTab("배달", bell, split.state, split.onRetry, split.refreshing, split.onRefresh, tabs) { rooms ->
        val picking = home?.myOrders.orEmpty().onePerSplitRoom().filter { it.splitRoom != null && it.status in pickingStatuses }
        if (rooms.isNotEmpty() || picking.isEmpty()) item { SectionHeader("진행 중인 소분 배달", trailing = "${rooms.size}건") }
        if (rooms.isEmpty() && picking.isEmpty()) {
            item { ContentStateCard(BcIcons.truck, "진행 중인 소분 구매가 없어요", "새 배송 탭에서 소분 구매를 수락하면 여기에 보여요.") }
        }
        items(rooms, key = { it.roomId }) { SplitDeliveryCard(it, split) }
        if (rooms.isNotEmpty()) {
            item { SectionHeader("배달 전 확인") }
            item { CheckCard("참여자마다 수량을 나눠 담아 주세요.", "이름과 수량, 배송지가 맞는지 확인해요.") }
        }
        if (picking.isNotEmpty()) pickingSection(picking, home?.details.orEmpty(), onOrder)
    }

/**
 * 소분 구매 방 하나: 상품 + 참여자별 배송지·수량.
 * 출발하면 서버가 매장에서 가까운 순으로 정한 차례대로 번호를 붙이고, 지금 배달할 한 곳만 인증할 수 있다.
 */
@Composable
private fun SplitDeliveryCard(d: SplitDelivery, split: SplitDeliveryUi) {
    val delivering = d.status == OrderStatus.DELIVERING
    val current = d.currentStop
    val busy = split.busyRoomId == d.roomId
    ActiveCard(
        d.title, d.status,
        button = when {
            busy -> "처리하는 중…"
            current != null -> "${d.stops.indexOf(current) + 1}번 배송지 문 앞 사진 인증"
            else -> "배송 출발하러 가기"
        },
        onClick = { if (current != null) split.onDoorPhoto(d.roomId, current.orderId) else split.onDepart(d.roomId) },
        enabled = split.busyRoomId == null,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
            Text(productsText(d.products), style = BcType.body14Medium, color = BcColor.Navy)
            Text(
                "${d.storeName} · " + if (delivering) "${d.stops.count { it.delivered }} / ${d.stops.size}곳 배달" else "배송지 ${d.stops.size}곳",
                style = BcType.caption12, color = BcColor.NeutralText,
            )
            DeliveryTimeLine(d.deliveryDate, time = null)
        }
        Column(
            Modifier.fillMaxWidth().clip(CardShape).background(BcColor.Background).padding(BcSpace.md.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        ) {
            d.stops.forEachIndexed { i, stop ->
                if (i > 0) HorizontalDivider(color = BcColor.Line)
                SplitStopRow(stop, order = (i + 1).takeIf { delivering }, current = stop == current, showNames = d.products.size > 1)
            }
        }
        if (current != null) {
            BcButton(
                "${d.stops.indexOf(current) + 1}번 배송지 길 찾기", { split.onDirections(current.address) }, Modifier.fillMaxWidth(),
                type = BcButtonType.Secondary, leadingIcon = BcIcons.directions,
            )
        } else {
            Text("매장에서 가까운 순으로 배송해요.", style = BcType.caption12, color = BcColor.NeutralText)
        }
    }
}

/**
 * @param order 배송 차례. 출발 전이면 null 이고 번호 대신 위치 아이콘을 그린다.
 * @param showNames 상품이 여러 개인 방이라 무엇을 몇 개 줄지 상품마다 적는다.
 */
@Composable
private fun SplitStopRow(stop: SplitDeliveryStop, order: Int?, current: Boolean, showNames: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
        when {
            stop.delivered -> Icon(BcIcons.checkCircle, "배달 완료", tint = BcColor.SuccessText, modifier = Modifier.size(24.dp))
            order == null -> Icon(BcIcons.location, null, tint = BcColor.Primary, modifier = Modifier.size(24.dp))
            else -> Box(
                Modifier.size(24.dp).clip(CircleShape).background(if (current) BcColor.Primary else BcColor.InfoSurface),
                contentAlignment = Alignment.Center,
            ) { Text("$order", style = BcType.label12, color = if (current) BcColor.OnPrimary else BcColor.Primary) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
            Text(
                "${stop.customerName} 님" + if (showNames) "" else " · ${stop.items.sumOf { it.quantity }}개",
                style = BcType.body14Medium, color = BcColor.Navy,
            )
            if (showNames) stop.items.forEach { Text("${it.productName} · ${it.quantity}개", style = BcType.body14Regular, color = BcColor.Navy) }
            Text(stop.address, style = BcType.body14Regular, color = BcColor.NeutralText)
            stop.distanceFromStoreM?.let {
                Text("매장에서 ${formatDistance(it.toDouble())}", style = BcType.caption12, color = BcColor.NeutralText)
            }
        }
        when {
            stop.delivered -> Pill("완료", BcColor.SuccessSurface, BcColor.SuccessText)
            current -> Pill("지금 배달", BcColor.InfoSurface, BcColor.Primary)
        }
    }
}

@Composable
private fun RegularDeliveryList(
    state: UiState<ShopperHomeData>,
    onOrder: (Long) -> Unit,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    bell: ShopperBell,
    tabs: @Composable () -> Unit,
) = OrdersTab("배달", bell, state, onRetry, refreshing, onRefresh, tabs) { data ->
    // 소분 주문은 옆의 소분 구매 탭에서 방 단위로 보여 준다.
    val regular = data.myOrders.filter { it.splitRoom == null }
    val orders = regular.filter { it.status in deliveryStatuses }
    val picking = regular.filter { it.status in pickingStatuses }
    if (orders.isEmpty() && picking.isEmpty()) {
        item { SectionHeader("진행 중인 배달", trailing = "0건") }
        item { ContentStateCard(BcIcons.truck, "진행 중인 주문이 없어요", "새 배송 탭에서 주문을 수락하면 여기에 보여요.") }
    }
    if (orders.isNotEmpty()) item { SectionHeader("진행 중인 배달", trailing = "${orders.size}건") }
    items(orders, key = { it.id }) { DeliveryCard(it, data.details[it.id], onClick = { onOrder(it.id) }) }
    if (orders.isNotEmpty()) {
        item { SectionHeader("배달 전 확인") }
        item { CheckCard("상품을 문 앞에 두고 사진을 찍어 주세요.", "주소와 호수가 주문과 같은지 확인해요.") }
    }
    if (picking.isNotEmpty()) pickingSection(picking, data.details, onOrder)
}

/** 결제 전 주문: 매장 도착 안내 + 장볼 주문 카드 + 다음에 찾을 상품. */
private fun LazyListScope.pickingSection(orders: List<ShopperOrderSummaryDto>, all: Map<Long, ShopperOrderDetailDto>, onOrder: (Long) -> Unit) {
    // 상세는 직전 값이 남아 있을 수 있어 장보는 중인 주문의 것만 쓴다.
    val details = orders.filter { it.status == OrderStatus.SHOPPING }.mapNotNull { all[it.id] }
    item { SectionHeader("장볼 주문", trailing = "${orders.size}건") }
    // 같은 매장에서 여러 주문을 보면 안내는 한 번만 보여 준다.
    items(details.filter { it.arrivedAt != null }.distinctBy { it.storeName }, key = { "store-${it.storeName}" }) {
        NoticeCard(
            "${it.storeName}에 도착했어요", "매장 도착 확인 · ${formatKoreanTime(it.arrivedAt)} 장보기 시작",
            NoticeTone.Success, icon = BcIcons.location,
        )
    }
    items(orders, key = { it.id }) { PickingCard(it, all[it.id], onClick = { onOrder(it.id) }) }

    val next = details.mapNotNull { d -> d.items.firstOrNull { it.status == ItemStatus.PENDING }?.let { d.id to it } }
    if (next.isNotEmpty()) {
        item { SectionHeader("다음에 찾을 상품") }
        items(next, key = { (orderId, _) -> "next-$orderId" }) { (orderId, item) ->
            NextItemCard(item, orderId.takeIf { next.size > 1 }, split = all[orderId]?.splitRoom != null, onClick = { onOrder(orderId) })
        }
    }
}

@Composable
private fun DeliveryCard(o: ShopperOrderSummaryDto, detail: ShopperOrderDetailDto?, onClick: () -> Unit) {
    val delivering = o.status == OrderStatus.DELIVERING
    ActiveOrderCard(o, if (delivering) "문 앞 사진 인증 열기" else "배송 출발하러 가기", onClick) {
        Column(
            Modifier.fillMaxWidth().clip(CardShape).background(BcColor.Background).padding(BcSpace.md.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
                Box(Modifier.size(48.dp).clip(ThumbShape).background(BcColor.InfoSurface), contentAlignment = Alignment.Center) {
                    Icon(BcIcons.location, null, tint = BcColor.Primary, modifier = Modifier.size(24.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text("문 앞 배송", style = BcType.title18, color = BcColor.Navy)
                    (detail?.address ?: o.destination)?.let { Text(it, style = BcType.body14Regular, color = BcColor.NeutralText) }
                }
            }
            DeliveryTimeLine(o.deliveryDate, o.deliveryTime)
            HorizontalDivider(color = BcColor.Line)
            InfoLine(
                BcIcons.clock,
                listOfNotNull(detail?.paidAt?.let { "${formatKoreanTime(it)} 결제" }, "${o.customerName} 님").joinToString(" · "),
            )
            detail?.requestNote?.takeIf { it.isNotBlank() }?.let { InfoLine(BcIcons.notifications, "요청사항 · $it") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
            Icon(if (delivering) BcIcons.camera else BcIcons.truck, null, tint = BcColor.Primary, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (delivering) "문 앞 사진으로 배달 완료를 인증해요." else "배송을 출발하면 고객에게 알려요.",
                    style = BcType.body14Medium, color = BcColor.Navy,
                )
                Text(
                    if (delivering) "인증하면 고객에게 도착 알림을 보내요." else "주문 화면에서 [배송 출발]을 눌러 주세요.",
                    style = BcType.caption12, color = BcColor.NeutralText,
                )
            }
        }
    }
}

@Composable
private fun InfoLine(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
        Icon(icon, null, tint = BcColor.NeutralText, modifier = Modifier.size(20.dp))
        Text(text, style = BcType.caption12, color = BcColor.NeutralText)
    }
}

@Composable
private fun CheckCard(title: String, body: String) {
    Row(
        Modifier.fillMaxWidth().clip(CardShape).background(BcColor.Surface).padding(BcSpace.lg.dp),
        horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Icon(BcIcons.check, null, tint = BcColor.SuccessText, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = BcType.body14Medium, color = BcColor.Text)
            Text(body, style = BcType.caption12, color = BcColor.NeutralText)
        }
    }
}

// ---------------- 마이 탭 (시안 myTabScreen) ----------------

/** 내 정보 화면이라 이름을 가리지 않는다(SCRUM-83). */
@Composable
internal fun ShopperMyTab(
    data: ShopperHomeData?,
    profile: MemberDto?,
    membership: MembershipStatusDto?,
    actions: ShopperMyActions,
    onCompleted: () -> Unit,
    onSettlement: () -> Unit,
    bell: ShopperBell,
) {
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        TabTopBar("마이", bell)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(BcSpace.lg.dp).padding(bottom = com.bigcart.core.designsystem.LocalBottomNavInset.current),
            verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        ) {
            ProfileCard(profile, membership, actions)
            MembershipNotice.from(membership)?.let { MembershipNoticeCard(it, actions.onMembership) }
            SectionHeader("쇼퍼 활동", Modifier.padding(top = BcSpace.sm.dp))
            BcCard(Modifier.fillMaxWidth()) {
                Column {
                    CompletedDelivery(data, onCompleted)
                    // 시안에는 없지만 이미 있던 기능이라 남겨 둔다.
                    HorizontalDivider(color = BcColor.Line)
                    MenuRow(BcIcons.receipt, "정산 내역", onSettlement)
                }
            }
            SectionHeader("설정과 도움", Modifier.padding(top = BcSpace.sm.dp))
            BcCard(Modifier.fillMaxWidth()) {
                Column {
                    MenuRow(BcIcons.person, "내 정보 수정", actions.onProfileEdit)
                    HorizontalDivider(color = BcColor.Line)
                    MenuRow(BcIcons.notifications, "알림 설정", actions.onNotificationSettings)
                    HorizontalDivider(color = BcColor.Line)
                    MenuRow(BcIcons.help, "도움말", actions.onHelp)
                    HorizontalDivider(color = BcColor.Line)
                    MenuRow(BcIcons.logout, "로그아웃", actions.onLogout)
                }
            }
        }
    }
}

@Composable
private fun ProfileCard(profile: MemberDto?, membership: MembershipStatusDto?, actions: ShopperMyActions) {
    Column(
        Modifier.fillMaxWidth().clip(CardShape).background(BcColor.InfoSurface).padding(BcSpace.lg.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
            // 내 정보를 읽은 뒤에만 사진을 바꿀 수 있다.
            ProfileAvatar(
                profile?.profileImageUrl, size = 52, background = BcColor.Primary, iconTint = BcColor.OnPrimary,
                uploading = actions.photoUploading, onClick = actions.onProfilePhoto.takeIf { profile != null },
            )
            Column(Modifier.weight(1f)) {
                Text(profile?.let { "${it.name} 님" } ?: "쇼퍼님", style = BcType.title20, color = BcColor.Navy)
                Text("BigCart 인증 쇼퍼", style = BcType.caption12, color = BcColor.NeutralText)
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(ThumbShape).background(BcColor.Background).heightIn(min = 56.dp).padding(horizontal = BcSpace.md.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
        ) {
            Icon(BcIcons.shield, null, tint = BcColor.SuccessText, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f)) {
                Text("회원권 인증", style = BcType.body14Medium, color = BcColor.Text)
                // 서버가 준 만료일을 표시만 한다.
                membership?.takeIf { it.status == "APPROVED" }?.validUntil?.let {
                    Text("${dottedDate(it)}까지 유효", style = BcType.caption12, color = BcColor.NeutralText)
                }
            }
            // 서버 status 를 문구로만 바꾼다. 못 받았으면 배지를 그리지 않는다.
            when (membership?.status) {
                "APPROVED" -> Pill("승인 완료", BcColor.SuccessSurface, BcColor.SuccessText)
                "PENDING" -> Pill("심사 중", BcColor.InfoSurface, BcColor.Primary)
                "REJECTED" -> Pill("반려", BcColor.ErrorSurface, BcColor.ErrorText)
                "EXPIRED" -> Pill("만료", BcColor.ErrorSurface, BcColor.ErrorText)
                "REVOKED" -> Pill("승인 취소", BcColor.ErrorSurface, BcColor.ErrorText)
            }
        }
    }
}

/** 만료가 가까울 때의 갱신, 갱신 심사 결과, 승인 취소 예정 안내. 버튼은 회원권 촬영 화면으로 간다. */
@Composable
private fun MembershipNoticeCard(notice: MembershipNotice, onMembership: () -> Unit) {
    NoticeCard(
        notice.title, notice.body, notice.tone, icon = if (notice.tone == NoticeTone.Error) BcIcons.warning else BcIcons.shield,
        content = notice.action?.let { label ->
            { BcButton(label, onMembership, Modifier.fillMaxWidth().padding(top = BcSpace.sm.dp), leadingIcon = BcIcons.camera) }
        },
    )
}

@Composable
private fun CompletedDelivery(data: ShopperHomeData?, onClick: () -> Unit) {
    val recent = data?.recentDelivery
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(bottom = BcSpace.md.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
            Icon(BcIcons.history, null, tint = BcColor.Primary, modifier = Modifier.size(20.dp))
            Text("완료한 배달", style = BcType.body14Medium, color = BcColor.Text, modifier = Modifier.weight(1f))
            recent?.let { data.details[it.id]?.completedAt }?.let {
                Text(formatDayTime(it), style = BcType.caption12, color = BcColor.NeutralText)
            }
            Icon(BcIcons.chevron, null, tint = BcColor.NeutralText, modifier = Modifier.size(20.dp))
        }
        if (recent == null) {
            Text("아직 완료한 배달이 없어요.", style = BcType.caption12, color = BcColor.NeutralText)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                Text(
                    listOfNotNull("주문 #${recent.id}", recent.destination).joinToString(" · "),
                    style = BcType.caption12, color = BcColor.NeutralText, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Pill(recent.status.shopperLabel, BcColor.SuccessSurface, BcColor.SuccessText)
            }
        }
    }
}

@Composable
private fun MenuRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Icon(icon, null, tint = BcColor.NeutralText, modifier = Modifier.size(20.dp))
        Text(label, style = BcType.body14Medium, color = BcColor.Text, modifier = Modifier.weight(1f))
        Icon(BcIcons.chevron, null, tint = BcColor.NeutralText, modifier = Modifier.size(20.dp))
    }
}
