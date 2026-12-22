package com.bigcart.shopper.data.remote

import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto

/*
 * 소분 구매 방은 서버에 참여자마다 주문이 하나씩 있지만, 쇼퍼는 묶음 하나를 사는 일 한 건으로 처리한다.
 * 서버도 수락·장보기·결제·출발을 방 전체에 적용하므로, 응답을 받는 자리에서 방 하나를 주문 한 건으로 바꿔 둔다.
 */

/** 같은 방의 주문을 한 줄로 합친다. 상태는 방 전체의 상태(서버 값)다. */
internal fun List<ShopperOrderSummaryDto>.oneRowPerRoom(): List<ShopperOrderSummaryDto> =
    distinctBy { o -> o.splitRoom?.let { "room-${it.roomId}" } ?: "order-${o.id}" }
        .map { o -> o.splitRoom?.let { o.copy(status = it.status) } ?: o }

/**
 * 한 사람의 낱개 몫 대신 매장에서 살 묶음 하나로 바꾼다. 그래야 담을 상품과 영수증 대조(이름·수량·금액)가 실제로 산 것과 맞는다.
 * 금액은 서버가 준 묶음 가격이다. 전화번호는 참여자 한 명의 것이라 뺀다.
 */
internal fun ShopperOrderDetailDto.asWholeBundle(): ShopperOrderDetailDto {
    val room = splitRoom ?: return this
    return copy(
        status = room.status,
        customerPhone = null,
        items = items.map { it.copy(quantity = 1, price = room.bundlePrice) },
        itemsAmount = room.bundlePrice,
        paidAmount = paidAmount?.let { room.bundlePrice },
    )
}
