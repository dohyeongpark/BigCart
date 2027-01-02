package com.bigcart.customer.ui.wishlist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.ProductThumb
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.designsystem.toWon
import com.bigcart.customer.data.WishItem
import com.bigcart.customer.data.Wishlist
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** 찜 내역 화면 상태. [canUndo] 면 "실행 취소" 버튼을 보여 준다. */
data class WishlistUiState(val items: List<WishItem> = emptyList(), val canUndo: Boolean = false)

@HiltViewModel
class WishlistViewModel @Inject constructor(private val wishlist: Wishlist) : ViewModel() {
    val state: StateFlow<WishlistUiState> = combine(wishlist.items, wishlist.canUndo) { items, undo -> WishlistUiState(items, undo != null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WishlistUiState(wishlist.items.value, wishlist.canUndo.value != null))

    fun remove(productId: Long) = wishlist.remove(productId)
    fun undo() = wishlist.undo()
}

/** 찜 내역(시안 05_찜_내역). 상품 → 상품 상세, 하트 → 찜 해제, [실행 취소], 비면 [상품 둘러보기]. */
@Composable
fun WishlistScreen(onBack: () -> Unit, onProduct: (Long) -> Unit, onBrowse: () -> Unit, vm: WishlistViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    WishlistContent(s, onBack, onProduct, onRemove = vm::remove, onUndo = vm::undo, onBrowse = onBrowse)
}

@Composable
fun WishlistContent(
    s: WishlistUiState,
    onBack: () -> Unit,
    onProduct: (Long) -> Unit,
    onRemove: (Long) -> Unit,
    onUndo: () -> Unit,
    onBrowse: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("찜 내역", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.lg.dp),
        ) {
            if (s.items.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface)
                        .padding(BcSpace.xl.dp),
                    verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
                ) {
                    Text("아직 찜한 상품이 없어요", style = BcType.title20, color = BcColor.Navy)
                    Text("마음에 드는 상품의 하트를 눌러 여기서\n확인해 보세요.", style = BcType.body14Regular, color = BcColor.Sub)
                }
            } else {
                Text("${s.items.size}개 상품", style = BcType.title20, color = BcColor.Navy)
                s.items.forEach { item -> WishRow(item, { onProduct(item.productId) }, { onRemove(item.productId) }) }
            }
            if (s.canUndo) BcButton("실행 취소", onUndo, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
        }
        if (s.items.isEmpty()) BottomActionBar { BcButton("상품 둘러보기", onBrowse, Modifier.fillMaxWidth()) }
    }
}

/** 찜 한 줄: 썸네일 · 이름 · 가격 · 오른쪽 하트(피그마 컴포넌트 WishlistHeart, 누르면 해제). */
@Composable
private fun WishRow(item: WishItem, onClick: () -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.lg.dp)) {
        Row(Modifier.weight(1f).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.lg.dp)) {
            ProductThumb(ProductVisual.art(item.name, item.category), Modifier.size(48.dp), inCircle = false, imageUrl = item.imageUrl)
            Column(Modifier.weight(1f)) {
                Text(item.name, style = BcType.body15Medium, color = BcColor.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(item.price.toWon(), style = BcType.price, color = BcColor.Navy)
            }
        }
        WishlistHeart(liked = true, onClick = onRemove)
    }
}

/** 피그마 WishlistHeart: 연파랑 둥근 칸 + 파란 하트. */
@Composable
fun WishlistHeart(liked: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.size(48.dp).clip(RoundedCornerShape(BcRadius.button.dp))
            .background(if (liked) BcColor.InfoSurface else BcColor.Surface).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Favorite, if (liked) "찜 해제" else "찜하기", tint = if (liked) BcColor.Primary else BcColor.Disabled, modifier = Modifier.size(20.dp))
    }
}

private val previewItems = listOf(
    WishItem(1, "무항생제 특란 30구", "계란", 9_490),
    WishItem(2, "그릭요거트 1kg", "유제품", 7_980),
)

@Preview(showBackground = true, widthDp = 360, heightDp = 640, name = "찜 2개")
@Composable
private fun WishlistPopulatedPreview() = BigCartTheme { WishlistContent(WishlistUiState(previewItems), {}, {}, {}, {}, {}) }

@Preview(showBackground = true, widthDp = 360, heightDp = 640, name = "해제 뒤 1개(실행 취소)")
@Composable
private fun WishlistOnePreview() = BigCartTheme { WishlistContent(WishlistUiState(previewItems.take(1), canUndo = true), {}, {}, {}, {}, {}) }

@Preview(showBackground = true, widthDp = 360, heightDp = 640, name = "빈 상태")
@Composable
private fun WishlistEmptyPreview() = BigCartTheme { WishlistContent(WishlistUiState(), {}, {}, {}, {}, {}) }

@Preview(showBackground = true, widthDp = 360, heightDp = 640, name = "해제 뒤 빈 상태(실행 취소)")
@Composable
private fun WishlistEmptyUndoPreview() = BigCartTheme { WishlistContent(WishlistUiState(canUndo = true), {}, {}, {}, {}, {}) }
