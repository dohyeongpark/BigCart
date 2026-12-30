package com.bigcart.customer.ui.order

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.navigation.Route
import com.bigcart.core.network.dto.OrderItemDto
import com.bigcart.core.network.dto.ReviewRule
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

/**
 * 상품평을 쓰거나 볼 수 있는 품목이면 이동할 화면. 배달 완료 주문의 담은 품목만이고, 최종 판단은 서버가 한다.
 * 아직 안 쓴 품목인데 서버가 쓸 수 없다고 했으면(reviewable = false, 쓰기 기한이 지남) 버튼을 숨긴다.
 * 이미 쓴 품목은 기한과 상관없이 연다(고칠 수 있는지는 그 화면이 서버에 묻고, 지우기는 언제든 된다).
 */
internal fun reviewRoute(status: OrderStatus, item: OrderItemDto, orderId: Long? = null): Route.ReviewEdit? {
    val orderItemId = item.orderItemId ?: return null
    if (status != OrderStatus.COMPLETED || item.status != ItemStatus.PICKED) return null
    if (item.reviewId == null && item.reviewable == false) return null
    return Route.ReviewEdit(item.productId, item.name, orderItemId, item.reviewId, orderId, item.imageUrl, item.reviewableUntil)
}

/**
 * 아직 상품평을 안 쓴 받은 품목의 기한 안내 한 줄. 서버가 준 날짜(reviewableUntil)와 판단(reviewable)을 문구로만 옮긴다.
 * 앱은 날짜를 비교하지 않는다. 서버가 기한을 주지 않았으면 null.
 */
internal fun reviewDeadlineNote(status: OrderStatus, item: OrderItemDto): String? {
    if (status != OrderStatus.COMPLETED || item.status != ItemStatus.PICKED || item.reviewId != null) return null
    val day = ReviewRule.dayLabel(item.reviewableUntil) ?: return null
    return when (item.reviewable) {
        true -> "${day}까지 상품평을 쓸 수 있어요"
        false -> "상품평을 쓸 수 있는 기간(${day}까지)이 지났어요"
        null -> null
    }
}

/** 주문 상세의 품목 아래에 붙는 상품평 버튼과 기한 안내. 둘 다 없으면 null. */
internal fun reviewActions(
    status: OrderStatus,
    item: OrderItemDto,
    orderId: Long?,
    onReview: (Route.ReviewEdit) -> Unit,
): (@Composable () -> Unit)? {
    val route = reviewRoute(status, item, orderId)
    val note = reviewDeadlineNote(status, item)
    if (route == null && note == null) return null
    return {
        Column(verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
            route?.let { ReviewButton(it, onReview) }
            note?.let { Text(it, style = BcType.caption12, color = BcColor.Sub) }
        }
    }
}

@Composable
internal fun ReviewButton(route: Route.ReviewEdit, onReview: (Route.ReviewEdit) -> Unit) =
    BcButton(if (route.reviewId == null) "상품평 쓰기" else "상품평 수정", { onReview(route) }, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
