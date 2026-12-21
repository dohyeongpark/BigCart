package com.bigcart.customer.ui.order

import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.navigation.Route
import com.bigcart.core.network.dto.OrderItemDto
import com.bigcart.customer.data.Reorder
import com.bigcart.customer.ui.auth.userMessage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

/*
 * 주문내역·주문 상세가 같이 쓰는 지난 주문 동작: 재주문(F22), 상품평 쓰기·수정 버튼(F10~F13).
 */

/** 끝난 주문(배달 완료·취소). 재주문 버튼을 보여 준다. */
internal val OrderStatus.isPast: Boolean get() = this == OrderStatus.COMPLETED || this == OrderStatus.CANCELED

/** 재주문 진행 상태. 담는 동안 다시 눌러도 두 번 담기지 않는다. */
class ReorderState {
    class Event(val message: String, val openCart: Boolean)

    private val _running = MutableStateFlow<Long?>(null)

    /** 담는 중인 주문 번호. 없으면 null. */
    val running = _running.asStateFlow()

    private val channel = Channel<Event>(Channel.BUFFERED)
    val events = channel.receiveAsFlow()

    suspend fun run(orderId: Long, reorder: Reorder) {
        if (!_running.compareAndSet(null, orderId)) return
        try {
            reorder(orderId)
                .onSuccess { channel.send(Event(it.message, openCart = it.added > 0)) }
                .onFailure { channel.send(Event(it.userMessage(), openCart = false)) }
        } finally {
            _running.value = null
        }
    }
}

/** 재주문 결과를 알리고, 하나라도 담았으면 장바구니를 연다. */
@Composable
internal fun ReorderEffect(state: ReorderState, onCart: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(state) {
        state.events.collect {
            Toast.makeText(context, it.message, Toast.LENGTH_SHORT).show()
            if (it.openCart) onCart()
        }
    }
}

@Composable
internal fun ReorderButton(running: Boolean, onClick: () -> Unit, modifier: Modifier, type: BcButtonType = BcButtonType.Primary) =
    BcButton(if (running) "담는 중..." else "재주문", onClick, modifier, type = type, enabled = !running)

/** 상품평을 쓸 수 있는 품목이면 이동할 화면. 배달 완료 주문의 담은 품목만이고, 최종 판단은 서버가 한다. */
internal fun reviewRoute(status: OrderStatus, item: OrderItemDto, orderId: Long? = null): Route.ReviewEdit? {
    val orderItemId = item.orderItemId ?: return null
    if (status != OrderStatus.COMPLETED || item.status != ItemStatus.PICKED) return null
    return Route.ReviewEdit(item.productId, item.name, orderItemId, item.reviewId, orderId, item.imageUrl)
}

@Composable
internal fun ReviewButton(route: Route.ReviewEdit, onReview: (Route.ReviewEdit) -> Unit) =
    BcButton(if (route.reviewId == null) "상품평 쓰기" else "상품평 수정", { onReview(route) }, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
