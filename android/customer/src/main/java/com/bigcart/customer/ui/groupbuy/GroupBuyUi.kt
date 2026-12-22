package com.bigcart.customer.ui.groupbuy

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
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

/** 묶음 수량이 다 모인 방에만 보이는 초록 글자. */
@Composable
fun SplitFullLabel() = Text("모집 완료", style = BcType.label14, color = BcColor.SuccessText)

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
    SplitLine("배달비 · 참여자 ${quote.members}명", quote.deliveryFee.toWon())
    SplitLine("예상 합계", quote.total.toWon(), valueColor = BcColor.Primary)
}

/** 피그마 SplitQuantity: "수량"  [−] n [+]. [max] 에 닿으면 + 비활성화, 1 이면 − 비활성화. */
@Composable
fun SplitQuantityStepper(quantity: Int, max: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("수량", style = BcType.label14, color = BcColor.Navy, modifier = Modifier.weight(1f))
        StepButton("−", enabled = quantity > 1) { onChange(quantity - 1) }
        Text(quantity.toString(), style = BcType.title18, color = BcColor.Navy, textAlign = TextAlign.Center, modifier = Modifier.width(44.dp))
        StepButton("+", enabled = quantity < max) { onChange(quantity + 1) }
    }
}

/** 내 수량 수정의 넓은 수량 조절: 왼쪽 끝 [−] · 가운데 "2개" · 오른쪽 끝 [+]. */
@Composable
fun SplitWideStepper(quantity: Int, min: Int, max: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StepButton("−", enabled = quantity > min) { onChange(quantity - 1) }
        Text("${quantity}개", style = BcType.title18, color = BcColor.Navy, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        StepButton("+", enabled = quantity < max) { onChange(quantity + 1) }
    }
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
fun CartPurchaseTabs(selected: CartPurchaseTab, onSelect: (CartPurchaseTab) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(56.dp)) {
        CartPurchaseTab.entries.forEach { tab ->
            val active = tab == selected
            Box(
                Modifier.weight(1f).height(56.dp).background(if (active) BcColor.InfoSurface else BcColor.Background)
                    .clickable { onSelect(tab) },
                contentAlignment = Alignment.Center,
            ) {
                Text(tab.label, style = BcType.body15Medium.copy(fontWeight = FontWeight.Bold), color = if (active) BcColor.Primary else BcColor.NeutralText)
            }
        }
    }
}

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
