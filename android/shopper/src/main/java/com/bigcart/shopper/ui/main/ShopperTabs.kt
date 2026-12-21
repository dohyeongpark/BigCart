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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcCard
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.ContentStateCard
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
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
import com.bigcart.shopper.ui.common.ShopperModeBadge
import com.bigcart.shopper.ui.common.formatDayTime
import com.bigcart.shopper.ui.common.formatKoreanTime
import com.bigcart.shopper.ui.common.shopperLabel
import com.bigcart.shopper.ui.home.ShopperHomeData

/*
 * 쇼퍼 하단 탭 시안(docs/figma/shopper 의 pickingTabScreen · deliveryTabScreen · myTabScreen, 2026-12-20).
 * 시안의 픽업존·보관함·NFC 문구는 픽업 수령이 빠져서(2026-12-14) 문 앞 배송·사진 인증으로 바꿨다.
 * 시안의 "오후 6시 수령 예정"은 서버에 예정 시각이 없어 표시하지 않는다.
 * 버튼은 주문 화면을 열기만 하고, 상태를 바꾸는 동작은 주문 화면에서 한다.
 */

/** 피킹 탭: 매장에서 장보는 중인 내 주문. */
private val pickingStatuses = setOf(OrderStatus.SHOPPING)

/** 배달 탭: 결제를 마치고 배송 출발 전이거나 배송 중인 내 주문(문 앞 배송). */
private val deliveryStatuses = setOf(OrderStatus.PAID, OrderStatus.DELIVERING)

private val CardShape = RoundedCornerShape(BcRadius.card.dp)
private val ThumbShape = RoundedCornerShape(BcRadius.thumbnail.dp)

// ---------------- 공통 ----------------

/** 시안 탭 상단: 큰 제목 + 쇼퍼 모드 배지 + 아래 선. */
@Composable
private fun TabTopBar(title: String) {
    Column(Modifier.fillMaxWidth().background(BcColor.Background).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.md.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = BcType.title24, color = BcColor.Text, modifier = Modifier.weight(1f))
            ShopperModeBadge()
        }
        HorizontalDivider(color = BcColor.Line)
    }
}

/** 주문 목록 탭의 로딩·오류·당겨서 새로고침 틀. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OrdersTab(
    title: String,
    state: UiState<ShopperHomeData>,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    content: LazyListScope.(ShopperHomeData) -> Unit,
) {
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        TabTopBar(title)
        when (state) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "주문을 불러오지 못했어요", state.message, "다시 시도", onRetry)
            is UiState.Success -> PullToRefreshBox(refreshing, onRefresh, Modifier.fillMaxSize()) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(BcSpace.lg.dp),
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

/** 시안의 연파랑 주문 카드: 주문 번호 + 상태 알약 + 내용 + 큰 버튼. */
@Composable
private fun ActiveOrderCard(o: ShopperOrderSummaryDto, button: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(CardShape).background(BcColor.InfoSurface).padding(BcSpace.lg.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("주문 #${o.id}", style = BcType.title18, color = BcColor.Navy, modifier = Modifier.weight(1f))
            Pill(o.status.shopperLabel, BcColor.Background, BcColor.Primary)
        }
        content()
        BcButton(button, onClick, Modifier.fillMaxWidth())
    }
}

// ---------------- 피킹 탭 (시안 pickingTabScreen) ----------------

@Composable
internal fun ShopperPickingTab(
    state: UiState<ShopperHomeData>,
    onOrder: (Long) -> Unit,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
) = OrdersTab("피킹", state, onRetry, refreshing, onRefresh) { data ->
    val orders = data.myOrders.filter { it.status in pickingStatuses }
    val details = orders.mapNotNull { data.details[it.id] }
    // 같은 매장에서 여러 주문을 보면 안내는 한 번만 보여 준다.
    items(details.filter { it.arrivedAt != null }.distinctBy { it.storeName }, key = { "store-${it.storeName}" }) {
        NoticeCard(
            "${it.storeName}에 도착했어요", "매장 도착 확인 · ${formatKoreanTime(it.arrivedAt)} 장보기 시작",
            NoticeTone.Success, icon = BcIcons.location,
        )
    }
    item { SectionHeader("진행 중인 주문", trailing = "${orders.size}건") }
    if (orders.isEmpty()) {
        item { ContentStateCard(BcIcons.box, "장보는 중인 주문이 없어요", "매장에 도착해 장보기를 시작하면 여기에 보여요.") }
    }
    items(orders, key = { it.id }) { PickingCard(it, data.details[it.id], onClick = { onOrder(it.id) }) }

    val next = details.mapNotNull { d -> d.items.firstOrNull { it.status == ItemStatus.PENDING }?.let { d.id to it } }
    if (next.isNotEmpty()) {
        item { SectionHeader("다음에 찾을 상품") }
        items(next, key = { (orderId, _) -> "next-$orderId" }) { (orderId, item) ->
            NextItemCard(item, orderId.takeIf { next.size > 1 }, onClick = { onOrder(orderId) })
        }
    }
}

@Composable
private fun PickingCard(o: ShopperOrderSummaryDto, detail: ShopperOrderDetailDto?, onClick: () -> Unit) {
    val pending = detail?.items?.count { it.status == ItemStatus.PENDING }
    ActiveOrderCard(o, if (pending == 0) "영수증 단계로 가기" else "피킹 계속하기", onClick) {
        Text(
            listOfNotNull("문 앞 배송", o.destination ?: detail?.address).joinToString(" · "),
            style = BcType.body14Regular, color = BcColor.NeutralText, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (detail == null || pending == null) {
            Text("상품 ${o.itemCount}개", style = BcType.body14Medium, color = BcColor.Navy)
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
private fun NextItemCard(item: ShopperOrderItemDto, orderId: Long?, onClick: () -> Unit) {
    BcCard(Modifier.fillMaxWidth().clip(CardShape).clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
            ProductThumb(ProductVisual.art(item.name), Modifier.size(48.dp), inCircle = false, imageUrl = item.imageUrl)
            Column(Modifier.weight(1f)) {
                Text(
                    if (item.quantity > 1) "${item.name} · ${item.quantity}개" else item.name,
                    style = BcType.body14Medium, color = BcColor.Text, maxLines = 2, overflow = TextOverflow.Ellipsis,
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

@Composable
internal fun ShopperDeliveryTab(
    state: UiState<ShopperHomeData>,
    onOrder: (Long) -> Unit,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
) = OrdersTab("배달", state, onRetry, refreshing, onRefresh) { data ->
    val orders = data.myOrders.filter { it.status in deliveryStatuses }
    item { SectionHeader("진행 중인 배달", trailing = "${orders.size}건") }
    if (orders.isEmpty()) {
        item { ContentStateCard(BcIcons.truck, "배달할 주문이 없어요", "결제를 마친 주문이 여기에 보여요.") }
    }
    items(orders, key = { it.id }) { DeliveryCard(it, data.details[it.id], onClick = { onOrder(it.id) }) }
    if (orders.isNotEmpty()) {
        item { SectionHeader("배달 전 확인") }
        item { DeliveryCheckCard() }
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
private fun DeliveryCheckCard() {
    Row(
        Modifier.fillMaxWidth().clip(CardShape).background(BcColor.Surface).padding(BcSpace.lg.dp),
        horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Icon(BcIcons.check, null, tint = BcColor.SuccessText, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text("상품을 문 앞에 두고 사진을 찍어 주세요.", style = BcType.body14Medium, color = BcColor.Text)
            Text("주소와 호수가 주문과 같은지 확인해요.", style = BcType.caption12, color = BcColor.NeutralText)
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
    onOrder: (Long) -> Unit,
    onSettlement: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        TabTopBar("마이")
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        ) {
            ProfileCard(profile, membership)
            SectionHeader("쇼퍼 활동", Modifier.padding(top = BcSpace.sm.dp))
            BcCard(Modifier.fillMaxWidth()) {
                Column {
                    RecentDelivery(data, onOrder)
                    // 시안에는 없지만 이미 있던 기능이라 남겨 둔다.
                    HorizontalDivider(color = BcColor.Line)
                    MenuRow(BcIcons.receipt, "정산 내역", onSettlement)
                }
            }
            SectionHeader("설정과 도움", Modifier.padding(top = BcSpace.sm.dp))
            BcCard(Modifier.fillMaxWidth()) {
                Column {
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
private fun ProfileCard(profile: MemberDto?, membership: MembershipStatusDto?) {
    Column(
        Modifier.fillMaxWidth().clip(CardShape).background(BcColor.InfoSurface).padding(BcSpace.lg.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(BcColor.Primary), contentAlignment = Alignment.Center) {
                Icon(BcIcons.person, null, tint = BcColor.OnPrimary, modifier = Modifier.size(24.dp))
            }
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
            Text("회원권 인증", style = BcType.body14Medium, color = BcColor.Text, modifier = Modifier.weight(1f))
            // 서버 status 를 문구로만 바꾼다. 못 받았으면 배지를 그리지 않는다.
            when (membership?.status) {
                "APPROVED" -> Pill("승인 완료", BcColor.SuccessSurface, BcColor.SuccessText)
                "PENDING" -> Pill("심사 중", BcColor.InfoSurface, BcColor.Primary)
                "REJECTED" -> Pill("반려", BcColor.ErrorSurface, BcColor.ErrorText)
                "EXPIRED" -> Pill("만료", BcColor.ErrorSurface, BcColor.ErrorText)
            }
        }
    }
}

@Composable
private fun RecentDelivery(data: ShopperHomeData?, onOrder: (Long) -> Unit) {
    val recent = data?.recentDelivery
    Column(
        Modifier.fillMaxWidth().then(if (recent != null) Modifier.clickable { onOrder(recent.id) } else Modifier).padding(bottom = BcSpace.md.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
            Icon(BcIcons.history, null, tint = BcColor.Primary, modifier = Modifier.size(20.dp))
            Text("최근 배달", style = BcType.body14Medium, color = BcColor.Text, modifier = Modifier.weight(1f))
            recent?.let { data.details[it.id]?.completedAt }?.let {
                Text(formatDayTime(it), style = BcType.caption12, color = BcColor.NeutralText)
            }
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
