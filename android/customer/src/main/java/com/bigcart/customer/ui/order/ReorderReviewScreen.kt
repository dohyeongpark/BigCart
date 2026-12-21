package com.bigcart.customer.ui.order

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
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
import com.bigcart.core.designsystem.SectionHeader
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.designsystem.toWon
import com.bigcart.customer.data.ReorderLine
import com.bigcart.customer.data.ReorderPreview
import com.bigcart.customer.data.ReorderReview
import com.bigcart.customer.navigation.MyRoute
import com.bigcart.customer.ui.auth.userMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ReorderReviewViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val review: ReorderReview,
) : ViewModel() {
    private val orderId = savedStateHandle.toRoute<MyRoute.ReorderReview>().orderId
    private val _state = MutableStateFlow<UiState<ReorderPreview>>(UiState.Loading)
    val state = _state.asStateFlow()
    private val _adding = MutableStateFlow(false)
    val adding = _adding.asStateFlow()
    /** 담은 뒤 알릴 문구(장바구니로 넘어간다). */
    val done = MutableSharedFlow<String>(extraBufferCapacity = 1)

    init { load() }

    fun load() = viewModelScope.launch {
        _state.value = UiState.Loading
        review.preview(orderId)
            .onSuccess { _state.value = UiState.Success(it) }
            .onFailure { _state.value = UiState.Error(it.userMessage()) }
    }

    fun add() {
        val p = (_state.value as? UiState.Success)?.data ?: return
        if (_adding.value || p.availableLines.isEmpty()) return
        _adding.value = true
        viewModelScope.launch {
            done.tryEmit(review.add(p).message)
            _adding.value = false
        }
    }
}

/** 시안 12-21 customerReorderReviewScreen. 주문내역 [다시 담기] → 확인 → [장바구니에 N개 담기] → 장바구니. */
@Composable
fun ReorderReviewScreen(onBack: () -> Unit, onCart: () -> Unit, vm: ReorderReviewViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val adding by vm.adding.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        vm.done.collect {
            android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show()
            onCart()
        }
    }
    ReorderReviewContent(s, adding, onBack, vm::add, { vm.load() })
}

@Composable
fun ReorderReviewContent(
    s: UiState<ReorderPreview>,
    adding: Boolean,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onRetry: () -> Unit = {},
) {
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("장바구니에 다시 담기", onBack)
        when (s) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "지난 주문을 불러오지 못했어요", s.message, "다시 시도", onRetry, Modifier.weight(1f))
            is UiState.Success -> {
                val p = s.data
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp),
                    verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
                ) {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface).padding(BcSpace.lg.dp),
                        verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
                    ) {
                        Text("${p.storeName} · 주문 #${p.orderId}", style = BcType.title18, color = BcColor.Navy)
                        Text("현재 가격과 구매 가능한 상품을 확인해 주세요.", style = BcType.body14Regular, color = BcColor.Sub)
                    }
                    SectionHeader("다시 담을 상품", trailing = "${p.availableLines.size}개 담을 수 있어요")
                    p.lines.forEach { ReorderRow(it) }
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.InfoSurface).padding(BcSpace.lg.dp),
                        verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("추가할 상품 금액", style = BcType.body15Medium, color = BcColor.Text, modifier = Modifier.weight(1f))
                            // 서버 견적 값(못 받으면 —).
                            Text(p.itemsAmount?.toWon() ?: "—", style = BcType.title20, color = BcColor.Navy)
                        }
                        Text(
                            (if (p.soldOutCount > 0) "품절 ${p.soldOutCount}개는 제외돼요. " else "") + "이미 담은 상품은 수량을 더해요.",
                            style = BcType.caption12, color = BcColor.NeutralText,
                        )
                    }
                }
                BottomActionBar {
                    val n = p.availableLines.size
                    BcButton(
                        if (adding) "담는 중..." else if (n == 0) "담을 수 있는 상품이 없어요" else "장바구니에 ${n}개 담기",
                        onAdd, Modifier.fillMaxWidth(), enabled = n > 0 && !adding,
                    )
                }
            }
        }
    }
}

/** 상품 한 줄: 지금 가격(지난 주문과 다르면 파랑 + "지난 주문 N원"), 품절이면 빨간 카드. */
@Composable
private fun ReorderRow(l: ReorderLine) {
    val shape = RoundedCornerShape(BcRadius.card.dp)
    val changed = l.currentPrice != null && l.currentPrice != l.lastPrice
    Row(
        Modifier.fillMaxWidth().clip(shape).background(if (l.available) BcColor.Background else BcColor.ErrorSurface)
            .border(1.dp, BcColor.Line, shape).padding(BcSpace.lg.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
            Text(l.name, style = BcType.body15Regular, color = BcColor.Text)
            Text(
                when {
                    !l.available -> "현재 구매할 수 없어요"
                    changed -> "지난 주문 ${l.lastPrice.toWon()}"
                    else -> "수량 ${l.quantity}개"
                },
                style = BcType.caption12, color = BcColor.Sub,
            )
        }
        if (l.currentPrice == null) {
            Text(
                "품절", style = BcType.label12, color = BcColor.ErrorText,
                modifier = Modifier.clip(RoundedCornerShape(BcRadius.button.dp)).background(BcColor.Background)
                    .padding(horizontal = BcSpace.md.dp, vertical = BcSpace.xs.dp),
            )
        } else {
            Text(l.currentPrice.toWon(), style = BcType.title18, color = if (changed) BcColor.Primary else BcColor.Navy)
        }
    }
}

@Preview(showBackground = true, heightDp = 800, name = "customerReorderReviewScreen")
@Composable
private fun ReorderReviewPreview() = BigCartTheme {
    val preview = ReorderPreview(
        1024, "코스트코 대구점",
        listOf(
            ReorderLine(1, "무항생제 특란 30구", 1, 9_490, 9_990),
            ReorderLine(2, "그릭요거트 1kg", 1, 7_980, 7_980),
            ReorderLine(3, "우유 2.3L×2", 1, 7_980, null),
        ),
        17_970,
    )
    ReorderReviewContent(UiState.Success(preview), false, {}, {})
}
