package com.bigcart.shopper.ui.common

import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.core.network.dto.ShopperSplitRoomDto
import com.bigcart.core.network.dto.ShopperSplitRoomOrderDto

/*
 * 소분 구매 방은 참여자마다 주문이 따로 있지만, 쇼퍼에게는 묶음 하나를 사서 여러 곳에 배달하는 일 하나다.
 * 서버도 수락·도착·담기·결제·출발을 방 전체에 적용하므로 화면은 방 하나를 한 줄로 보여 준다.
 */

/** 같은 방의 주문을 한 줄로 합친다. 줄의 상태는 서버가 준 방 상태다. */
internal fun List<ShopperOrderSummaryDto>.onePerSplitRoom(): List<ShopperOrderSummaryDto> =
    distinctBy { o -> o.splitRoom?.let { "room-${it.roomId}" } ?: "order-${o.id}" }
        .map { o -> o.splitRoom?.let { o.copy(status = it.status) } ?: o }

/** 배달을 마친 일. 소분 방은 모든 배송지를 마쳐야 넣는다. */
internal fun List<ShopperOrderSummaryDto>.completedDeliveries(): List<ShopperOrderSummaryDto> =
    onePerSplitRoom().filter { it.status == OrderStatus.COMPLETED }

/** 소분 주문의 화면 단계는 이 주문이 아니라 방 전체를 따른다(먼저 배달한 집이 있어도 방은 배달 중). */
internal fun ShopperOrderDetailDto.withRoomStatus(): ShopperOrderDetailDto = splitRoom?.let { copy(status = it.status) } ?: this

/** 지금 배달할 배송지. 배달 중이 아니거나 모두 마쳤으면 null. */
internal val ShopperSplitRoomDto.currentOrder: ShopperSplitRoomOrderDto?
    get() = if (status == OrderStatus.DELIVERING) orders.firstOrNull { it.status != OrderStatus.COMPLETED } else null

/** "5·4·3개로 나누기" */
internal val ShopperSplitRoomDto.splitText: String get() = "${orders.joinToString("·") { "${it.quantity}" }}개로 나누기"
