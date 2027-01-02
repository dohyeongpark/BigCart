package com.bigcart.ai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onSizeChanged
import com.bigcart.core.designsystem.bcGlass
import com.bigcart.core.designsystem.bcGlassSource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigcart.ai.harness.Candidate
import com.bigcart.ai.harness.InputGuard
import com.bigcart.ai.harness.ShoppingAgent
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcChip
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.ContentStateCard
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.FloatingCartBar
import com.bigcart.core.designsystem.IconBox
import com.bigcart.core.designsystem.ProductThumb
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.designsystem.SkeletonCard
import com.bigcart.core.designsystem.toWon
import java.time.LocalTime

/** 기획서 ②의 후속 요청 칩. 누르면 그대로 다음 요청으로 보낸다(세션 제약은 ShoppingAgent 가 이어 받음). */
private val FOLLOW_UPS = listOf("더 저렴하게", "다시 추천")

private val CardShape = RoundedCornerShape(BcRadius.card.dp)

/**
 * AI 장보기 화면 (피그마 aiShoppingScreen 외, 설계안 2-1c). 추천은 처음 5개만 보이고 "N개 더 보기 ∨" 로 펼친다.
 * 결과 아래 "장바구니에 담아드릴까요?" + [모두 담기]/[선택한 것만 담기] 로 로컬 장바구니에 넣는다([onAddToCart]).
 * 하단 "장바구니 확인" 바와 펼친 목록은 회원의 실제 장바구니([cart])를 보여 주고, 누르면 장바구니로 간다([onGoCart]).
 * 장바구니 저장은 호출하는 쪽(customer)이 한다. 대화 내용은 이 화면·기기 안에서만 쓰고 서버로 보내지 않는다.
 *
 * @param onBack 하단 탭에서 열 때는 null(뒤로 버튼 숨김).
 */
@Composable
fun AiShoppingScreen(
    onAddToCart: (List<Candidate>) -> Unit,
    onGoCart: () -> Unit,
    onBack: (() -> Unit)?,
    storeName: String = "매장",
    cart: CartUi = CartUi(),
    viewModel: AiShoppingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
    viewModel.storeName = storeName

    AiShoppingContent(
        state = state,
        cart = cart,
        input = input,
        onInput = { if (it.length <= InputGuard.MAX_LENGTH) input = it },
        onSend = { text ->
            if (text.isNotBlank() && state.isReady && !state.isGenerating) {
                viewModel.send(text.trim()); input = ""
            }
        },
        onToggle = viewModel::toggle,
        onToggleExpanded = viewModel::toggleExpanded,
        onAddAll = { viewModel.takeAll().takeIf { it.isNotEmpty() }?.let(onAddToCart) },
        onAddSelected = { viewModel.takeSelected().takeIf { it.isNotEmpty() }?.let(onAddToCart) },
        onGoCart = onGoCart,
        onRetry = viewModel::retry,
        onReloadCatalog = viewModel::loadCatalog,
        onReset = viewModel::reset,
        onBack = onBack,
    )
}

/**
 * 상태 없는 본문(미리보기·스냅샷용). [timeLabel] 은 피그마 "오늘 오전 10:02" 자리.
 * [initialCartExpanded] 는 피그마 aiShoppingCartExpandedExample 처럼 장바구니 시트를 펼친 채로 그릴 때.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiShoppingContent(
    state: AiShoppingUiState,
    input: String,
    onInput: (String) -> Unit,
    onSend: (String) -> Unit,
    onToggle: (Long) -> Unit,
    onGoCart: () -> Unit,
    onRetry: () -> Unit,
    onReset: () -> Unit,
    onBack: (() -> Unit)?,
    onToggleExpanded: () -> Unit = {},
    onAddAll: () -> Unit = {},
    onAddSelected: () -> Unit = {},
    onReloadCatalog: () -> Unit = {},
    timeLabel: String = todayLabel(),
    initialCartExpanded: Boolean = false,
    cart: CartUi = CartUi(),
) {
    var cartExpanded by rememberSaveable { mutableStateOf(initialCartExpanded) }
    val listState = rememberLazyListState()
    val itemCount = state.messages.size + (if (state.candidates.isNotEmpty()) 3 else 0) + (if (state.isGenerating || state.error != null) 1 else 0)
    LaunchedEffect(itemCount) { if (itemCount > 0) listState.animateScrollToItem(itemCount) }

    Column(
        Modifier.fillMaxSize().background(BcColor.Background)
            // 단독 화면일 때만 시스템 내비게이션 바를 피한다(탭에서는 하단 탭이 처리).
            .then(if (onBack != null) Modifier.navigationBarsPadding() else Modifier)
            .imePadding(),
    ) {
        // 피그마는 오른쪽에 알림 버튼이지만, 이 화면은 알림함으로 갈 길이 없어 "새 대화"를 둔다.
        DetailTopAppBar("AI 장보기", onBack, actions = { IconBox(BcIcons.refresh, "새 대화", onReset) })
        // 입력 창과 장바구니 바는 대화 목록 위에 떠 있고, 목록이 그 밑으로 지나가며 유리처럼 비친다.
        val glass = com.bigcart.core.designsystem.rememberBcBackdrop()
        val density = androidx.compose.ui.platform.LocalDensity.current
        var bottomHeight by androidx.compose.runtime.remember { mutableStateOf(0) }
        var cartBarHeight by androidx.compose.runtime.remember { mutableStateOf(0) }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize().bcGlassSource(glass).background(BcColor.Background)) {
                PrivacyCard(state.privacyNotice, state.offlineCatalog, state.modelMissing)
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    state = listState,
                    contentPadding = PaddingValues(
                        start = BcSpace.lg.dp, end = BcSpace.lg.dp, top = BcSpace.sm.dp,
                        bottom = BcSpace.sm.dp + with(density) { bottomHeight.toDp() },
                    ),
                    verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
                ) {
                    item { TimeLabel(timeLabel) }
                    if (state.catalogMissing) item {
                        ContentStateCard(
                            BcIcons.warning, "매장 상품 정보를 불러오지 못했어요",
                            "인터넷에 연결한 뒤 다시 시도해 주세요. 한 번 받아 두면 비행기 모드에서도 추천할 수 있어요.",
                            "다시 시도", onReloadCatalog,
                        )
                    }
                    if (state.messages.isEmpty() && !state.catalogMissing) item { Greeting(onExample = onSend) }
                    items(state.messages) { m -> if (m.fromUser) UserBubble(m.text) else AiMessage(m.text) }
                    when {
                        state.isGenerating -> item {
                            Column(verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
                                AiNotice(state.progress)
                                SkeletonCard()
                            }
                        }
                        state.error != null -> item {
                            ContentStateCard(BcIcons.warning, "상품을 불러오지 못했어요", state.error, "다시 시도", onRetry)
                        }
                        state.candidates.isNotEmpty() -> {
                            item {
                                val inCart = cart.lines.map { it.productId }.toSet()
                                Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                                    state.visibleCandidates.forEach { c ->
                                        CandidateRow(c, checked = c.productId in state.selectedIds, added = c.productId in inCart) { onToggle(c.productId) }
                                    }
                                    if (state.hiddenCount > 0) ExpandToggle(state.expanded, state.hiddenCount, onToggleExpanded)
                                    BudgetCard(state.estimatedTotal, state.budget, state.budgetUsagePercent, state.budgetLeft)
                                }
                            }
                            item {
                                AddToCartCard(
                                    selectedCount = state.selectedIds.size,
                                    selectedTotal = state.selectedTotal,
                                    onAddAll = onAddAll,
                                    onAddSelected = onAddSelected,
                                    enabled = !state.isGenerating,
                                )
                            }
                            item {
                                Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                                    FOLLOW_UPS.forEach { BcChip(it, onClick = { onSend(it) }, enabled = !state.isGenerating, modifier = Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
            // 흰 유리판은 장바구니 바(유리)를 감싸지 않고 뒤에 따로 깐다. 유리 안에 유리를 넣으면 그릴 때 오류가 난다.
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(with(density) { bottomHeight.toDp() })
                    .bcGlass(glass, androidx.compose.ui.graphics.RectangleShape, BcColor.Background.copy(alpha = 0.6f), fallback = Modifier.background(BcColor.Background)),
            )
            Column(Modifier.align(Alignment.BottomCenter).onSizeChanged { bottomHeight = it.height }) {
                InputBar(value = input, onValueChange = onInput, enabled = state.isReady && !state.isGenerating, onSend = { onSend(input) })
                val count = cart.count
                FloatingCartBar(
                    count = count,
                    amountText = cart.amountText,
                    updating = cart.updating,
                    // 담기 버튼에서 이미 장바구니에 넣었으므로, 여기서는 장바구니 화면으로 가서 확인만 한다.
                    onClick = { if (count > 0) onGoCart() else cartExpanded = !cartExpanded },
                    title = "장바구니 확인",
                    countText = "${count}개",
                    trailingIcon = if (cartExpanded) BcIcons.down else BcIcons.up,
                    onTrailingClick = { cartExpanded = !cartExpanded },
                    // 키보드가 올라와 있으면 아래 여백 없이 키보드에 바로 붙인다.
                    modifier = Modifier.onSizeChanged { cartBarHeight = it.height }.padding(horizontal = BcSpace.lg.dp)
                        .padding(top = BcSpace.sm.dp, bottom = if (WindowInsets.isImeVisible) 0.dp else BcSpace.sm.dp),
                    backdrop = glass,
                )
            }
            if (cartExpanded) CartSheet(cart, Modifier.align(Alignment.BottomCenter).padding(bottom = with(density) { cartBarHeight.toDp() }))
        }
    }
}

private fun todayLabel(): String {
    val t = LocalTime.now()
    val ampm = if (t.hour < 12) "오전" else "오후"
    val h = (t.hour % 12).let { if (it == 0) 12 else it }
    return "오늘 $ampm $h:%02d".format(t.minute)
}

/** 피그마: 연파랑 둥근 카드 + 방패 아이콘, 두 줄. 오프라인이면 "저장된 상품으로 추천해요". */
@Composable
private fun PrivacyCard(notice: String, offline: Boolean, modelMissing: Boolean) {
    val (title, body) = notice.split(" · ").let { it.first() to it.getOrElse(1) { "" } }
    Row(
        Modifier.padding(horizontal = BcSpace.lg.dp).fillMaxWidth().clip(RoundedCornerShape(BcRadius.thumbnail.dp))
            .background(BcColor.InfoSurface).padding(horizontal = BcSpace.md.dp, vertical = BcSpace.sm.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Icon(BcIcons.shield, null, tint = BcColor.Primary, modifier = Modifier.size(16.dp))
        Column {
            Text(if (offline) "저장된 상품으로 추천해요" else title, style = BcType.label12, color = BcColor.Primary)
            Text(body, style = BcType.caption11, color = BcColor.NeutralText)
            if (modelMissing) Text("AI 모델이 없어 지금은 간단한 추천만 할 수 있어요", style = BcType.caption11, color = BcColor.NeutralText)
        }
    }
}

@Composable
private fun TimeLabel(text: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(text, style = BcType.caption11, color = BcColor.Sub)
    }
}

@Composable
private fun Greeting(onExample: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
        AiMessage("무엇을 담아 드릴까요? 기간·인원·예산을 함께 말해 주시면 더 잘 골라요.")
        Row(Modifier.padding(start = (BcSpace.xxl + BcSpace.xs).dp)) {
            BcChip("일주일 아침거리, 5만 원 이내로 담아줘", onClick = { onExample("일주일 아침거리, 5만 원 이내로 담아줘") })
        }
    }
}

@Composable
private fun UserBubble(text: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Text(
            text,
            style = BcType.body15Regular,
            color = BcColor.OnPrimary,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(RoundedCornerShape(BcRadius.card.dp))
                .background(BcColor.Primary)
                .padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.md.dp),
        )
    }
}

@Composable
private fun AiAvatar() {
    Box(
        Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(BcColor.InfoSurface),
        contentAlignment = Alignment.Center,
    ) { Icon(BcIcons.sparkle, null, tint = BcColor.Primary, modifier = Modifier.size(16.dp)) }
}

/** 피그마: 말풍선 없이 별 아이콘 + 본문. */
@Composable
private fun AiMessage(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp), verticalAlignment = Alignment.Top) {
        AiAvatar()
        Text(text, style = BcType.body15Regular, color = BcColor.Text, modifier = Modifier.padding(top = BcSpace.xs.dp))
    }
}

/** 피그마 로딩: 연파랑 카드 안 별 아이콘 + 안내. */
@Composable
private fun AiNotice(text: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.thumbnail.dp)).background(BcColor.InfoSurface).padding(BcSpace.md.dp),
        horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(BcIcons.sparkle, null, tint = BcColor.Primary, modifier = Modifier.size(16.dp))
        Text(text, style = BcType.caption12, color = BcColor.Primary)
    }
}

/**
 * 피그마 AiCandidateRow: 테두리 카드 · 체크 원 · 파스텔 아이콘 · 이름/가격(+이유). 줄 전체를 눌러 체크한다(설계안 2-1c).
 * 지금 장바구니에 있는 상품은 "담음" 표시.
 */
@Composable
private fun CandidateRow(c: Candidate, checked: Boolean, added: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(CardShape).background(BcColor.Background)
            .border(1.dp, if (checked) BcColor.Primary else BcColor.Line, CardShape)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(BcSpace.sm.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        CheckCircle(checked)
        ProductThumb(ProductVisual.art(c.name, c.category), Modifier.size(44.dp), iconSize = 20, inCircle = false, imageUrl = c.imageUrl)
        Column(Modifier.weight(1f)) {
            Text(c.name, style = BcType.body15Regular, color = BcColor.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // 가격은 카탈로그 값(출력 검증에서 덮어쓴 값)만 표시한다.
            Text(
                if (c.quantity > 1) "${c.unitPrice.toWon()} × ${c.quantity}" else c.unitPrice.toWon(),
                style = BcType.caption12, color = BcColor.Sub,
            )
            if (c.reason.isNotBlank()) Text(c.reason, style = BcType.caption11, color = BcColor.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (added) Text("담음", style = BcType.label12, color = BcColor.Success)
    }
}

/** 동그란 체크(BcCheckRow 와 같은 모양, 글자 없음). */
@Composable
private fun CheckCircle(checked: Boolean) {
    Box(
        Modifier.size(20.dp).clip(CircleShape)
            .background(if (checked) BcColor.Primary else BcColor.Background)
            .border(2.dp, if (checked) BcColor.Primary else BcColor.Disabled, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(BcIcons.check, null, tint = if (checked) BcColor.OnPrimary else BcColor.Disabled, modifier = Modifier.size(12.dp))
    }
}

/** 예산으로 5개를 넘게 추천했을 때만: "N개 더 보기 ∨" / "접기 ∧". */
@Composable
private fun ExpandToggle(expanded: Boolean, hiddenCount: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(CardShape).clickable(onClick = onClick).padding(vertical = BcSpace.sm.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (expanded) "접기" else "${hiddenCount}개 더 보기", style = BcType.label12, color = BcColor.NeutralText)
        Icon(if (expanded) BcIcons.up else BcIcons.down, null, tint = BcColor.NeutralText, modifier = Modifier.size(16.dp))
    }
}

/** 설계안 2-1c: "장바구니에 담아드릴까요?" + [모두 담기] [선택한 것만 담기]. 체크한 상품 합계를 함께 보여 준다. */
@Composable
private fun AddToCartCard(selectedCount: Int, selectedTotal: Int, onAddAll: () -> Unit, onAddSelected: () -> Unit, enabled: Boolean) {
    Column(
        Modifier.fillMaxWidth().clip(CardShape).background(BcColor.Background).border(1.dp, BcColor.Line, CardShape).padding(BcSpace.md.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Text("장바구니에 담아드릴까요?", style = BcType.body15Regular, color = BcColor.Text)
        Text(
            if (selectedCount == 0) "담고 싶은 상품을 눌러 고르거나, 모두 담을 수 있어요."
            else "선택한 상품 ${selectedCount}개 · ${selectedTotal.toWon()}",
            style = BcType.caption12, color = BcColor.Sub,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
            BcButton("모두 담기", onAddAll, Modifier.weight(1f), type = BcButtonType.Secondary, enabled = enabled)
            BcButton("선택한 것만 담기", onAddSelected, Modifier.weight(1f), enabled = enabled && selectedCount > 0)
        }
    }
}

/** 피그마 예산 카드: 합계 · "예산 50,000원 중 69%" · 진행 바 · "예산이 15,560원 남았어요". */
@Composable
private fun BudgetCard(total: Int, budget: Int?, percent: Int?, left: Int?) {
    Column(
        Modifier.fillMaxWidth().clip(CardShape).background(BcColor.InfoSurface).padding(BcSpace.md.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(total.toWon(), style = BcType.title20, color = BcColor.Navy, modifier = Modifier.weight(1f))
            if (budget != null && percent != null) Text("예산 ${budget.toWon()} 중 $percent%", style = BcType.caption12, color = BcColor.NeutralText)
        }
        if (budget != null && percent != null) {
            Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(BcColor.Background)) {
                Box(Modifier.fillMaxWidth(percent.coerceIn(0, 100) / 100f).fillMaxHeight().clip(CircleShape).background(BcColor.Primary))
            }
            if (left != null) {
                Text(
                    if (left >= 0) "예산이 ${left.toWon()} 남았어요" else "예산보다 ${(-left).toWon()} 많아요",
                    style = BcType.caption11, color = BcColor.NeutralText,
                )
            }
        } else {
            Text("실제 결제 금액은 주문서에서 확인해요", style = BcType.caption11, color = BcColor.NeutralText)
        }
    }
}

/** 피그마 입력창: 둥근 회색 칸 + 오른쪽 보내기 아이콘. */
@Composable
private fun InputBar(value: String, onValueChange: (String) -> Unit, enabled: Boolean, onSend: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp).height(48.dp)
            .clip(RoundedCornerShape(BcRadius.button.dp)).background(BcColor.Surface).padding(start = BcSpace.md.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("원하는 장보기를 말해 주세요", style = BcType.body14Regular, color = BcColor.Sub, maxLines = 1)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                enabled = enabled,
                textStyle = BcType.body14Regular.copy(color = BcColor.Text),
                cursorBrush = SolidColor(BcColor.Primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        // TODO: 음성 입력(SpeechRecognizer, 온디바이스) — 피그마에 없어 버튼을 뺐다.
        val canSend = enabled && value.isNotBlank()
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(enabled = canSend, onClick = onSend),
            contentAlignment = Alignment.Center,
        ) { Icon(BcIcons.send, "보내기", tint = BcColor.Primary, modifier = Modifier.size(20.dp)) }
    }
}

/** 피그마 aiCartOverlay: 장바구니 바를 펼치면 담은 상품 · 수량 · 가격 · 상품 합계(서버 견적). 많이 담았으면 목록만 스크롤한다. */
@Composable
private fun CartSheet(cart: CartUi, modifier: Modifier) {
    Column(
        modifier.fillMaxWidth()
            .shadow(16.dp, RoundedCornerShape(topStart = BcRadius.card.dp, topEnd = BcRadius.card.dp))
            .clip(RoundedCornerShape(topStart = BcRadius.card.dp, topEnd = BcRadius.card.dp))
            .background(BcColor.Background)
            .padding(BcSpace.lg.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("장바구니", style = BcType.title18, color = BcColor.Navy, modifier = Modifier.weight(1f))
            cart.amountText?.let { amount ->
                Text("상품 합계", style = BcType.caption12, color = BcColor.Sub)
                Spacer(Modifier.size(BcSpace.sm.dp))
                Text(amount, style = BcType.title18, color = BcColor.Navy)
            }
        }
        if (cart.lines.isEmpty()) {
            Text("담은 상품이 없어요. 추천 아래 담기 버튼을 눌러 주세요.", style = BcType.body14Regular, color = BcColor.Sub)
        }
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        ) {
            cart.lines.forEach { c ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                    Text(c.name, style = BcType.body14Regular, color = BcColor.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("${c.quantity}개", style = BcType.caption12, color = BcColor.Sub)
                    Text((c.unitPrice * c.quantity).toWon(), style = BcType.body14Regular, color = BcColor.Text)
                }
            }
        }
        Spacer(Modifier.height(BcSpace.lg.dp))
    }
}
