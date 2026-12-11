package com.bigcart.ai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigcart.ai.harness.Candidate
import com.bigcart.ai.harness.InputGuard
import com.bigcart.ai.harness.RecommendationSource
import com.bigcart.ai.harness.ShoppingAgent
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcChip
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.IconBox
import com.bigcart.core.designsystem.ProductThumb
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.designsystem.toWon

/** 기획서 ②의 후속 요청 칩. 누르면 그대로 다음 요청으로 보낸다(세션 제약은 ShoppingAgent 가 이어 받음). */
private val FOLLOW_UPS = listOf("더 저렴하게", "과일 추가", "다시 추천")

/**
 * AI 장보기 화면 (기획서 ②). 장바구니 담기는 호출하는 쪽(customer)이 [onAddToCart] 로 처리한다.
 * 대화 내용은 이 화면·기기 안에서만 쓰고 서버로 보내지 않는다.
 *
 * @param onBack 하단 탭에서 열 때는 null(뒤로 버튼 숨김).
 */
@Composable
fun AiShoppingScreen(
    onAddToCart: (List<Candidate>) -> Unit,
    onBack: (() -> Unit)?,
    storeName: String = "매장",
    viewModel: AiShoppingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    viewModel.storeName = storeName

    val send: (String) -> Unit = { text ->
        if (text.isNotBlank() && state.isReady && !state.isGenerating) {
            viewModel.send(text.trim()); input = ""
        }
    }
    val itemCount = state.messages.size + (if (state.candidates.isNotEmpty()) 2 else 0)
    LaunchedEffect(itemCount) { if (itemCount > 0) listState.animateScrollToItem(itemCount - 1) }

    Column(
        Modifier.fillMaxSize().background(BcColor.Background)
            // 단독 화면일 때만 시스템 내비게이션 바를 피한다(탭에서는 하단 탭이 처리).
            .then(if (onBack != null) Modifier.navigationBarsPadding() else Modifier)
            .imePadding(),
    ) {
        DetailTopAppBar("AI 장보기", onBack, actions = { IconBox(Icons.Outlined.Refresh, "새 대화", viewModel::reset) })
        PrivacyBanner()
        if (state.isGenerating) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = BcColor.Primary, trackColor = BcColor.InfoSurface)

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { DatePill() }
            if (state.messages.isEmpty()) item { Greeting(onExample = send) }
            items(state.messages) { m -> if (m.fromUser) UserBubble(m.text) else AiBubble(m.text) }
            if (state.candidates.isNotEmpty()) {
                item {
                    CandidateCard(
                        candidates = state.candidates,
                        selectedIds = state.selectedIds,
                        total = state.estimatedTotal,
                        budget = state.budget,
                        percent = state.budgetUsagePercent,
                        ruleBased = state.source == RecommendationSource.RULE_BASED,
                        onToggle = viewModel::toggle,
                    )
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(FOLLOW_UPS) { BcChip(it, onClick = { send(it) }, enabled = !state.isGenerating) }
                    }
                }
            }
        }

        if (state.candidates.isNotEmpty()) {
            BcButton(
                label = "장바구니에 ${state.selectedIds.size}개 담기",
                onClick = { onAddToCart(viewModel.selectedCandidates()) },
                enabled = state.selectedIds.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(52.dp),
            )
            Spacer(Modifier.height(8.dp))
        }
        InputBar(
            value = input,
            onValueChange = { if (it.length <= InputGuard.MAX_LENGTH) input = it },
            enabled = state.isReady && !state.isGenerating,
            onSend = { send(input) },
        )
    }
}

@Composable
private fun PrivacyBanner() {
    Row(
        Modifier.fillMaxWidth().background(BcColor.InfoSurface).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Outlined.Lock, null, tint = BcColor.Primary, modifier = Modifier.size(16.dp))
        Text(ShoppingAgent.PRIVACY_NOTICE, style = BcType.caption12, color = BcColor.Primary)
    }
}

@Composable
private fun DatePill() {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            "오늘",
            style = BcType.caption11,
            color = BcColor.Sub,
            modifier = Modifier.clip(CircleShape).background(BcColor.Surface).padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun Greeting(onExample: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AiBubble("무엇을 담아 드릴까요? 기간·인원·예산을 함께 말해 주시면 더 잘 골라요.")
        Row(Modifier.padding(start = 40.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BcChip("일주일 아침거리, 5만 원 이내로 담아줘", onClick = { onExample("일주일 아침거리, 5만 원 이내로 담아줘") })
        }
    }
}

@Composable
private fun UserBubble(text: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Text(
            text,
            style = BcType.body14Regular,
            color = BcColor.OnPrimary,
            modifier = Modifier
                .widthIn(max = 280.dp)
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 4.dp, bottomStart = 18.dp, bottomEnd = 18.dp))
                .background(BcColor.Primary)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun AiAvatar() {
    Box(
        Modifier.size(32.dp).clip(CircleShape).background(Brush.linearGradient(listOf(BcColor.Primary, BcColor.Purple))),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Filled.AutoAwesome, null, tint = BcColor.OnPrimary, modifier = Modifier.size(18.dp)) }
}

@Composable
private fun AiBubble(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AiAvatar()
        Text(
            text,
            style = BcType.body14Regular,
            color = BcColor.Text,
            modifier = Modifier
                .widthIn(max = 280.dp)
                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp))
                .background(BcColor.Surface)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun CandidateCard(
    candidates: List<Candidate>,
    selectedIds: Set<Long>,
    total: Int,
    budget: Int?,
    percent: Int?,
    ruleBased: Boolean,
    onToggle: (Long) -> Unit,
) {
    Column(
        Modifier
            .padding(start = 40.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, BcColor.Line, RoundedCornerShape(16.dp))
            .background(BcColor.Background)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(if (ruleBased) "추천 후보 · 인기순" else "추천 후보", style = BcType.label12, color = BcColor.Sub)
        candidates.forEach { c ->
            val checked = c.productId in selectedIds
            Row(
                Modifier.fillMaxWidth().clickable { onToggle(c.productId) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ProductThumb(ProductVisual.emoji(c.name, c.category), ProductVisual.background(c.productId), Modifier.size(44.dp), emojiSize = 22)
                Column(Modifier.weight(1f)) {
                    Text(c.name, style = BcType.body14Medium, color = BcColor.Text, maxLines = 1)
                    // 가격은 카탈로그 값(출력 검증에서 덮어쓴 값)만 표시한다.
                    Text(
                        if (c.quantity > 1) "${c.unitPrice.toWon()} × ${c.quantity}" else c.unitPrice.toWon(),
                        style = BcType.caption12, color = BcColor.Sub,
                    )
                }
                Icon(
                    if (checked) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    if (checked) "선택됨" else "선택 안 됨",
                    tint = if (checked) BcColor.Primary else BcColor.Disabled,
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(BcColor.Line))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("합계", style = BcType.body14Medium, color = BcColor.Text, modifier = Modifier.weight(1f))
            Text(total.toWon(), style = BcType.price, color = BcColor.Primary)
        }
        if (budget != null && percent != null) {
            Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(BcColor.Surface)) {
                Box(
                    Modifier.fillMaxWidth(percent / 100f).height(8.dp).clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(BcColor.Primary, BcColor.Purple))),
                )
            }
            Text("예산 ${budget.toWon()} 중 $percent% 사용", style = BcType.caption12, color = BcColor.Sub)
        }
        Text("실제 결제 금액은 주문서에서 확인해요", style = BcType.caption11, color = BcColor.Neutral)
    }
}

@Composable
private fun InputBar(value: String, onValueChange: (String) -> Unit, enabled: Boolean, onSend: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(BcColor.Background).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.weight(1f).height(48.dp).clip(CircleShape).background(BcColor.Surface).padding(start = 18.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) Text("예) 4인 가족 일주일 장보기 15만원", style = BcType.body14Regular, color = BcColor.Disabled, maxLines = 1)
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = BcType.body14Regular.copy(color = BcColor.Text),
                    cursorBrush = SolidColor(BcColor.Primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSend() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            // TODO: 음성 입력(SpeechRecognizer, 온디바이스) — 아직 미구현
            IconBox(Icons.Outlined.Mic, "음성 입력", onClick = {}, tint = BcColor.Sub)
        }
        val canSend = enabled && value.isNotBlank()
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(if (canSend) BcColor.Primary else BcColor.Disabled)
                .clickable(enabled = canSend, onClick = onSend),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Filled.Send, "보내기", tint = BcColor.OnPrimary, modifier = Modifier.size(20.dp)) }
    }
}
