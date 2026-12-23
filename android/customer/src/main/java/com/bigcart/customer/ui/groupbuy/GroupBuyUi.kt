package com.bigcart.customer.ui.groupbuy

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcSubTabs
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.toWon
import com.bigcart.customer.data.groupbuy.SplitProduct
import com.bigcart.customer.data.groupbuy.SplitQuote

/*
 * 소분 구매·소액 구매 화면이 함께 쓰는 조각. 피그마 컴포넌트 SplitQuantity·CartPurchaseTab 과
 * 화면마다 반복되는 둥근 회색·연파랑 카드.
 */

private val CardShape = RoundedCornerShape(BcRadius.card.dp)

/** 둥근 카드(테두리 없음). [info] 면 연파랑(InfoSurface), 아니면 회색(Surface). */
@Composable
fun SplitCard(modifier: Modifier = Modifier, info: Boolean = false, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(CardShape).background(if (info) BcColor.InfoSurface else BcColor.Surface)
            .padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.lg.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) { content() }
}

/** 왼쪽 라벨 · 오른쪽 값 한 줄. */
@Composable
fun SplitLine(label: String, value: String, modifier: Modifier = Modifier, valueColor: androidx.compose.ui.graphics.Color = BcColor.Sub, bold: Boolean = true) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = if (bold) BcType.label14 else BcType.body14Regular, color = BcColor.Text, modifier = Modifier.weight(1f))
        Text(value, style = BcType.body14Regular, color = valueColor)
    }
}

/** 방 상세·수량 선택 위 카드: 상품명, 묶음 규격·묶음가, 소분 단가, 계산 규칙. */
@Composable
fun SplitPriceCard(product: SplitProduct, modifier: Modifier = Modifier) = SplitCard(modifier, info = true) {
    Text(product.name, style = BcType.title20, color = BcColor.Navy)
    SplitLine(product.spec, product.bundlePrice.toWon())
    SplitLine("소분 단가", "${product.unitPrice.toWon()} / 개", valueColor = BcColor.Primary)
    Text("묶음가 ÷ 묶음 수량 · 100원 단위로 올림", style = BcType.caption12, color = BcColor.Sub)
}

/** 방 관리 화면(내 방 상세·내 수량 수정)의 한 줄: 회색 라벨 · 굵은 값. */
@Composable
fun SplitInfoLine(label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = BcType.body14Regular, color = BcColor.NeutralText, modifier = Modifier.weight(1f))
        Text(value, style = BcType.label14, color = BcColor.Navy)
    }
}

/** 묶음 수량이 다 모인 방에만 보이는 초록 글자. 방은 아직 모집 중인데 상품 하나만 다 모였으면 [text] 를 바꿔 쓴다. */
@Composable
fun SplitFullLabel(text: String = "모집 완료") = Text(text, style = BcType.label14, color = BcColor.SuccessText)

/** 방 카드 오른쪽 위의 모집 상태: 흰 알약 안에 색 점과 글자. 회색 카드 위에서 또렷하게 보인다. */
@Composable
fun SplitRoomBadge(badge: RoomBadge, modifier: Modifier = Modifier) {
    val color = when (badge) {
        RoomBadge.Recruiting -> BcColor.Primary
        RoomBadge.Full -> BcColor.SuccessText
        RoomBadge.Closed -> BcColor.NeutralText
        RoomBadge.Canceled -> BcColor.ErrorText
    }
    Row(
        modifier.clip(CircleShape).background(BcColor.Background).padding(horizontal = BcSpace.md.dp, vertical = BcSpace.xs.dp),
        horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (badge == RoomBadge.Full) Icon(BcIcons.check, null, tint = color, modifier = Modifier.size(BcSpace.md.dp))
        else Box(Modifier.size(BcSpace.sm.dp).clip(CircleShape).background(color))
        Text(badge.label, style = BcType.label12, color = color)
    }
}

/** 내가 속한 방 표시. 방장은 남색, 참여만 한 방은 파란색으로 채운다. */
@Composable
fun SplitMineTag(host: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(CircleShape).background(if (host) BcColor.Navy else BcColor.Primary).padding(horizontal = BcSpace.sm.dp, vertical = (BcSpace.xs / 2).dp),
        horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (host) BcIcons.sparkle else BcIcons.check, null, tint = BcColor.OnPrimary, modifier = Modifier.size(BcSpace.md.dp))
        Text(if (host) "방장" else "참여 중", style = BcType.label12, color = BcColor.OnPrimary)
    }
}

/** 모인 수량 진행 바. 피그마: 파란 바 + 회색 트랙. */
@Composable
fun SplitProgressBar(collected: Int, total: Int, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { if (total == 0) 0f else collected.toFloat() / total },
        modifier = modifier.fillMaxWidth().height(BcSpace.sm.dp).clip(RoundedCornerShape(BcSpace.xs.dp)),
        color = BcColor.Primary,
        trackColor = BcColor.Line,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

/** "집으로 배달 · 참여자 1명당 배달비 3,500원" 안내 카드. */
@Composable
fun SplitDeliveryCard(deliveryFeePerMember: Int, modifier: Modifier = Modifier) =
    SplitNotice("집으로 배달", "참여자 1명당 배달비 ${deliveryFeePerMember.toWon()}", modifier)

/** 연파랑 안내 카드: 남색 굵은 제목 + 작은 설명. */
@Composable
fun SplitNotice(title: String, body: String, modifier: Modifier = Modifier) = SplitCard(modifier, info = true) {
    Column(verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
        Text(title, style = BcType.label14, color = BcColor.Navy)
        Text(body, style = BcType.caption12, color = BcColor.Sub)
    }
}

/** 상품 금액 · 대행 수수료 · 배달비 · 예상 합계 카드(저장소가 준 값만 표시). */
@Composable
fun SplitQuoteCard(quote: SplitQuote, modifier: Modifier = Modifier) = SplitCard(modifier) {
    SplitLine("상품 금액", quote.itemsAmount.toWon())
    SplitLine("대행 수수료 (10%)", quote.serviceFee.toWon())
    SplitLine("배달비", quote.deliveryFee.toWon())
    SplitLine("예상 합계", quote.total.toWon(), valueColor = BcColor.Primary)
}

/** 피그마 SplitQuantity: "수량"  [−] n [+]. [min]·[max] 에 닿으면 그쪽 버튼이 비활성화된다. */
@Composable
fun SplitQuantityStepper(quantity: Int, min: Int, max: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier, label: String = "수량") {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = BcType.label14, color = BcColor.Navy, modifier = Modifier.weight(1f))
        StepButton("−", enabled = quantity > min) { onChange(quantity - 1) }
        QuantityInput(quantity, min, max, onChange, Modifier.padding(horizontal = BcSpace.sm.dp))
        StepButton("+", enabled = quantity < max) { onChange(quantity + 1) }
    }
}

/** 내 수량 수정의 넓은 수량 조절: 왼쪽 끝 [−] · 가운데 "2개" · 오른쪽 끝 [+]. */
@Composable
fun SplitWideStepper(quantity: Int, min: Int, max: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StepButton("−", enabled = quantity > min) { onChange(quantity - 1) }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            QuantityInput(quantity, min, max, onChange)
            Text("개", style = BcType.title18, color = BcColor.Navy)
        }
        StepButton("+", enabled = quantity < max) { onChange(quantity + 1) }
    }
}

/** 수량 칸에 적을 수 있는 가장 긴 숫자. */
private const val QUANTITY_DIGITS = 3

/**
 * 수량 칸에 적은 글자 [typed] 를 수량으로 바꾼다. 숫자가 아닌 글자는 버리고 [min]..[max] 안으로 맞춘다.
 * 아무 숫자도 없으면(칸을 지우는 중) null.
 */
fun typedQuantity(typed: String, min: Int, max: Int): Int? =
    typed.filter { it.isDigit() }.take(QUANTITY_DIGITS).toIntOrNull()?.coerceIn(min, maxOf(min, max))

/**
 * −, + 사이의 수량 칸. 눌러서 숫자를 바로 적을 수 있다. 범위를 벗어난 숫자는 적는 즉시 [min]..[max] 로 맞추고,
 * 칸을 비운 채 다른 곳을 누르면 원래 수량으로 돌아간다.
 */
@Composable
private fun QuantityInput(quantity: Int, min: Int, max: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    var text by remember { mutableStateOf(quantity.toString()) }
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    // −, + 나 서버가 수량을 바꾸면 칸도 따라간다. 지우는 중(빈 칸)에는 건드리지 않는다.
    LaunchedEffect(quantity, focused) { if (!(focused && text.isEmpty()) && text.toIntOrNull() != quantity) text = quantity.toString() }
    val shape = RoundedCornerShape(BcRadius.button.dp)
    BasicTextField(
        value = text,
        onValueChange = { typed ->
            val value = typedQuantity(typed, min, max)
            text = value?.toString().orEmpty()
            if (value != null && value != quantity) onChange(value)
        },
        modifier = modifier.width(56.dp).height(48.dp).clip(shape).border(1.dp, if (focused) BcColor.Primary else BcColor.Line, shape)
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = "수량 입력" },
        textStyle = BcType.title18.copy(color = BcColor.Navy, textAlign = TextAlign.Center),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        cursorBrush = SolidColor(BcColor.Primary),
        decorationBox = { field -> Box(contentAlignment = Alignment.Center) { field() } },
    )
}

/** 확인 창: 제목·설명, [취소] / 확인 버튼. [danger] 면 확인 버튼이 빨강(방 삭제). */
@Composable
fun SplitConfirmDialog(title: String, body: String, confirmLabel: String, danger: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) =
    Dialog(onDismissRequest = onDismiss) { SplitConfirmCard(title, body, confirmLabel, danger, onDismiss, onConfirm) }

@Composable
internal fun SplitConfirmCard(title: String, body: String, confirmLabel: String, danger: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(CardShape).background(BcColor.Background).padding(BcSpace.lg.dp + BcSpace.xs.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Text(title, style = BcType.title18, color = BcColor.Navy)
        Text(body, style = BcType.body14Regular, color = BcColor.NeutralText)
        Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
            BcButton("취소", onDismiss, Modifier.weight(1f), type = BcButtonType.Tonal)
            BcButton(confirmLabel, onConfirm, Modifier.weight(1f), type = if (danger) BcButtonType.Danger else BcButtonType.Primary)
        }
    }
}

@Composable
private fun StepButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(BcRadius.button.dp))
            .background(if (enabled) BcColor.InfoSurface else BcColor.Surface)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = BcType.title18, color = if (enabled) BcColor.Primary else BcColor.NeutralText)
    }
}

/** 장바구니 상단 탭(피그마 CartPurchaseTab): 일반 구매 | 소액 구매. 선택된 칸은 연파랑 배경 + 파란 글자. */
enum class CartPurchaseTab(val label: String) { Regular("일반 구매"), Small("소액 구매") }

@Composable
fun CartPurchaseTabs(selected: CartPurchaseTab, onSelect: (CartPurchaseTab) -> Unit, modifier: Modifier = Modifier) =
    BcSubTabs(CartPurchaseTab.entries.map { it.label }, selected.ordinal, { onSelect(CartPurchaseTab.entries[it]) }, modifier)

/** 화면 위 큰 제목 + 설명(방 목록 "필요한 만큼 나눠 사요"). */
@Composable
fun SplitHeadline(title: String, body: String?, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
        Text(title, style = BcType.title24.copy(fontSize = 28.sp, lineHeight = 36.sp), color = BcColor.Navy)
        if (body != null) Text(body, style = BcType.body14Regular, color = BcColor.Sub)
    }
}

/** 둥근 회색 박스 안 비활성 안내 버튼("배송 시간을 선택해 주세요"). */
@Composable
fun SplitDisabledBar(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(BcRadius.button.dp)).background(BcColor.Surface),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = BcType.body14Medium, color = BcColor.NeutralText) }
}

@Composable
internal fun VSpace(h: Int) = Spacer(Modifier.height(h.dp))
