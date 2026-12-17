package com.bigcart.customer.ui.cart

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.AmountLine
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcCard
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.ProductThumb
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.designsystem.toWon
import com.bigcart.customer.data.CartSummary
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.quoted
import com.bigcart.customer.data.repository.OrderRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CartViewModel @Inject constructor(
    private val cart: CartRepository,
    orders: OrderRepository,
    storeSelection: StoreSelection,
) : ViewModel() {
    val items = cart.items.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val summary = cart.items.quoted(orders) { storeSelection.storeId.value }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CartSummary(0, null))

    fun setQuantity(id: Long, q: Int) = viewModelScope.launch { cart.setQuantity(id, q) }
    fun remove(id: Long) = viewModelScope.launch { cart.remove(id) }
}

/** 장바구니(로컬 Room). 금액 합계는 서버 견적 값만 표시한다. */
@Composable
fun CartScreen(onBack: () -> Unit, onCheckout: () -> Unit, onShop: () -> Unit, vm: CartViewModel = hiltViewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    val summary by vm.summary.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().background(BcColor.Surface)) {
        DetailTopAppBar("장바구니", onBack)
        if (items.isEmpty()) {
            ContentState(BcIcons.cart, "장바구니가 비어 있어요", "AI 장보기나 홈에서 상품을 담아 보세요", "상품 보러 가기", onShop, Modifier.weight(1f))
            return@Column
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                BcCard {
                    Column {
                        items.forEachIndexed { i, item ->
                            if (i > 0) HorizontalDivider(color = BcColor.Line)
                            CartRow(item, vm)
                        }
                    }
                }
            }
            item {
                BcCard {
                    Column {
                        AmountLine("상품 금액", summary.amount?.toWon() ?: "계산 중…", emphasize = true)
                        Text("배송비·수수료는 주문서에서 확인해요", style = BcType.caption11, color = BcColor.Sub)
                    }
                }
            }
        }
        BottomActionBar {
            BcButton(
                summary.amount?.let { "${it.toWon()} 주문하기" } ?: "주문하기",
                onCheckout, Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CartRow(item: CartItemEntity, vm: CartViewModel) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ProductThumb(ProductVisual.art(item.name), Modifier.size(56.dp), iconSize = 20, imageUrl = item.imageUrl)
        Column(Modifier.weight(1f)) {
            Text(item.name, style = BcType.body14Medium, color = BcColor.Text)
            Text(item.price.toWon(), style = BcType.caption12, color = BcColor.Sub)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Stepper(Icons.Default.Remove, "빼기") { vm.setQuantity(item.productId, item.quantity - 1) }
                Text("${item.quantity}", style = BcType.body14Medium, color = BcColor.Text, modifier = Modifier.padding(horizontal = 12.dp))
                Stepper(Icons.Default.Add, "더하기") { vm.setQuantity(item.productId, item.quantity + 1) }
            }
        }
        Icon(Icons.Default.Close, "삭제", tint = BcColor.Sub, modifier = Modifier.size(20.dp).clickable { vm.remove(item.productId) })
    }
}

@Composable
private fun Stepper(icon: ImageVector, description: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier.size(28.dp).clip(shape).border(1.dp, BcColor.Line, shape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, tint = BcColor.Text, modifier = Modifier.size(16.dp)) }
}
