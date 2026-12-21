package com.bigcart.customer.ui.order

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.navigation.Route
import com.bigcart.core.network.dto.OrderItemDto

/*
 * 주문 상세·배달 완료 화면이 같이 쓰는 상품평 쓰기·수정 버튼(F10~F13).
 */

/** 상품평을 쓸 수 있는 품목이면 이동할 화면. 배달 완료 주문의 담은 품목만이고, 최종 판단은 서버가 한다. */
internal fun reviewRoute(status: OrderStatus, item: OrderItemDto, orderId: Long? = null): Route.ReviewEdit? {
    val orderItemId = item.orderItemId ?: return null
    if (status != OrderStatus.COMPLETED || item.status != ItemStatus.PICKED) return null
    return Route.ReviewEdit(item.productId, item.name, orderItemId, item.reviewId, orderId, item.imageUrl)
}

@Composable
internal fun ReviewButton(route: Route.ReviewEdit, onReview: (Route.ReviewEdit) -> Unit) =
    BcButton(if (route.reviewId == null) "상품평 쓰기" else "상품평 수정", { onReview(route) }, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
