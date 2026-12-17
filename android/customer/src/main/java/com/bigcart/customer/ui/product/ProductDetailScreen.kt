package com.bigcart.customer.ui.product

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.ProductThumb
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.IconBox
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.navigation.Route
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ReviewSummaryDto
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.common.orderCountText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProductDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: ProductRepository,
    private val cart: CartRepository,
    private val storeSelection: StoreSelection,
) : ViewModel() {
    private val productId = savedStateHandle.toRoute<Route.ProductDetail>().productId
    private val _state = MutableStateFlow<UiState<ProductDetailDto>>(UiState.Loading)
    val state = _state.asStateFlow()
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    init { load() }

    fun load() = viewModelScope.launch {
        _state.value = UiState.Loading
        repo.getProduct(productId)
            .onSuccess { _state.value = UiState.Success(it) }
            .onFailure { _state.value = UiState.Error(it.message ?: "상품을 불러오지 못했어요.") }
    }

    fun addToCart() = viewModelScope.launch {
        val p = (state.value as? UiState.Success)?.data ?: return@launch
        cart.add(p.id, storeSelection.storeId.value, p.name, p.price, imageUrl = p.imageUrl)
        messages.tryEmit("장바구니에 담았어요")
    }
}

/** 기획서 ④ 상품 상세 · AI 후기 요약. */
@Composable
fun ProductDetailScreen(onBack: () -> Unit, vm: ProductDetailViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var liked by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.messages.collect { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() } }

    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        when (val d = s) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "상품을 불러오지 못했어요", d.message, "다시 시도", { vm.load() })
            is UiState.Success -> {
                val p = d.data
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    // 상품 이미지 영역 (복숭아색 배경 + 페이지 점)
                    Box(Modifier.fillMaxWidth().height(300.dp).background(ProductVisual.art(p.name, p.category).background)) {
                        Box(Modifier.statusBarsPadding()) {
                            IconBox(BcIcons.back, "뒤로", onBack)
                        }
                        ProductThumb(ProductVisual.art(p.name, p.category), Modifier.align(Alignment.Center).size(160.dp), iconSize = 56, imageUrl = p.imageUrl)
                        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.width(14.dp).height(4.dp).clip(CircleShape).background(BcColor.Text))
                            repeat(3) { Box(Modifier.size(4.dp).clip(CircleShape).background(BcColor.Disabled)) }
                        }
                    }
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${p.storeName ?: "매장"} · ${p.category}", style = BcType.caption11, color = BcColor.Sub)
                        Text(p.name + (p.unit?.let { " ($it)" } ?: ""), style = BcType.title18, color = BcColor.Text)
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(p.price.toWon(), style = BcType.priceLarge, color = BcColor.Text)
                            p.unitPriceLabel?.let { Text(it, style = BcType.caption11, color = BcColor.Sub, modifier = Modifier.padding(bottom = 4.dp)) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            p.rating?.let {
                                Icon(BcIcons.sparkle, null, tint = BcColor.Primary, modifier = Modifier.size(14.dp))
                                Text("$it (${p.reviewCount})", style = BcType.caption12, color = BcColor.Text)
                            }
                            orderCountText(p.orderCount)?.let {
                                Text("|", style = BcType.caption12, color = BcColor.Line)
                                Text(it, style = BcType.caption12, color = BcColor.Primary)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        p.reviewSummary?.let { ReviewSummaryCard(it) }
                        Spacer(Modifier.height(12.dp))
                        p.reviews.forEach { r ->
                            Text(
                                buildAnnotatedString {
                                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("${r.authorNickname} ★${r.rating}") }
                                    append(" · ${r.content}")
                                },
                                style = BcType.caption12, color = BcColor.Text,
                                modifier = Modifier.padding(vertical = 6.dp),
                            )
                        }
                        // TODO: 상품평 작성·수정(추가 기능)
                    }
                }
                BottomActionBar {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).border(1.dp, BcColor.Line, RoundedCornerShape(14.dp))
                                .clickable { liked = !liked },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "찜",
                                tint = if (liked) BcColor.Accent else BcColor.Text,
                            )
                        }
                        BcButton("장바구니 담기", { vm.addToCart() }, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** AI 후기 3줄 요약 카드 (A02 결과 표시만, 생성은 서버). */
@Composable
private fun ReviewSummaryCard(summary: ReviewSummaryDto) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(BcColor.InfoSurface)
            .border(1.dp, BcColor.Primary.copy(alpha = 0.15f), shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.AutoAwesome, null, tint = BcColor.Primary, modifier = Modifier.size(14.dp))
            Text(" AI 후기 3줄 요약", style = BcType.label12, color = BcColor.Primary, modifier = Modifier.weight(1f))
            Text(
                "후기 ${summary.analyzedCount}개 분석", style = BcType.caption11, color = BcColor.Primary,
                modifier = Modifier.clip(CircleShape).background(BcColor.Background).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        SummaryLine("장점", summary.pros, BcColor.SuccessText)
        SummaryLine("아쉬운 점", summary.cons, BcColor.ErrorText)
        SummaryLine("추천 대상", summary.recommendedFor, BcColor.Primary)
        Text("Gemini로 요약한 내용이에요", style = BcType.caption11, color = BcColor.Sub)
    }
}

@Composable
private fun SummaryLine(label: String, text: String, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = BcType.label12, color = color)
        Text(text, style = BcType.caption12, color = BcColor.Text)
    }
}
