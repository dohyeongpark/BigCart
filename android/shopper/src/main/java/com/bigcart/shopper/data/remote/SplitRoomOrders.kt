package com.bigcart.shopper.data.remote

import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto

/*
 * 소분 구매 방은 서버에 참여자마다 주문이 하나씩 있지만, 쇼퍼는 묶음을 사서 나누는 일 한 건으로 처리한다.
 * 서버도 수락·장보기·결제·출발을 방 전체에 적용하므로, 응답을 받는 자리에서 방 하나를 주문 한 건으로 바꿔 둔다.
 */

/** 같은 방의 주문을 한 줄로 합친다. 상태는 방 전체의 상태(서버 값)다. */
internal fun List<ShopperOrderSummaryDto>.oneRowPerRoom(): List<ShopperOrderSummaryDto> =
    distinctBy { o -> o.splitRoom?.let { "room-${it.roomId}" } ?: "order-${o.id}" }
        .map { o -> o.splitRoom?.let { o.copy(status = it.status) } ?: o }

/** 상태를 방 전체의 상태로 바꾸고, 참여자 한 명의 전화번호는 뺀다. 품목(살 묶음)과 금액은 서버가 이미 방 전체의 값으로 준다. */
internal fun ShopperOrderDetailDto.asRoomOrder(): ShopperOrderDetailDto =
    splitRoom?.let { copy(status = it.status, customerPhone = null) } ?: this
