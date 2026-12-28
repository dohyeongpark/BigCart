package com.bigcart.shopper.ui.common

import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.core.network.dto.ShopperSplitRoomDto
import com.bigcart.core.network.dto.ShopperSplitRoomOrderDto

/*
 * 소분 구매 방은 참여자마다 주문이 따로 있지만, 쇼퍼에게는 상품마다 묶음 하나를 사서 여러 곳에 배달하는 일 하나다.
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

/** "매운라면 250 × 12" / 상품이 여러 개면 "매운라면 250 × 12 외 1개" */
internal val ShopperSplitRoomDto.productsText: String get() = productsText(products.map { it.productName })

internal fun productsText(names: List<String>): String = names.firstOrNull().orEmpty() + if (names.size > 1) " 외 ${names.size - 1}개" else ""

/** "5·4·3개로 나누기" / 상품이 여러 개면 "3곳에 나누기" */
internal val ShopperSplitRoomDto.splitText: String
    get() = if (products.size == 1) "${orders.joinToString("·") { o -> "${o.items.sumOf { it.quantity }}" }}개로 나누기" else "${orders.size}곳에 나누기"

/** "1묶음을 5·4·3개로 나누기" / 상품이 여러 개면 "상품 2개를 1묶음씩 사서 3곳에 나누기" */
internal val ShopperSplitRoomDto.buyText: String
    get() = if (products.size == 1) "1묶음을 $splitText" else "상품 ${products.size}개를 1묶음씩 사서 $splitText"

/**
 * 소분 구매 주문 화면에 적는 배송지: 동(읍·면·리·가)까지, 도로명 주소는 길 이름까지.
 * 예: "대구 북구 침산동 12-3 2층" → "대구 북구 침산동", "대구 수성구 달구벌대로 12, 101동" → "대구 수성구 달구벌대로".
 * 수락 전과 배달을 마친 배송지는 서버가 이미 이렇게 잘라서 준다(ShopperOrderServiceImpl.neighborhood 와 같은 규칙). 길 찾기는 전체 주소를 쓴다.
 */
internal fun neighborhood(address: String): String {
    val words = address.trim().split(Regex("\\s+"))
    var end = minOf(2, words.size)
    while (end < words.size && unitWord.matches(words[end])) {
        end++
        if (words[end - 1].last() !in "구군읍면") break
    }
    return words.take(end).joinToString(" ")
}

private val unitWord = Regex("[^0-9]+[구군읍면동리가로길]")

/**
 * 나눠 줄 상품 줄에 적는 이름: 규격(용량·묶음 수)을 뺀 상품 이름.
 * 서버는 이름과 규격을 한 문자열로 주고, 띄어 쓰지 않고 붙여 쓴 상품도 있다("먹는 샘물2L x 6 x 6팩").
 * 그래서 첫 단어 뒤에 처음 나오는 숫자부터 규격으로 본다(맨 앞 단어의 숫자는 이름).
 * 예: "농심 신라면 120g x 30개" → "농심 신라면", "3겹 화장지 30롤" → "3겹 화장지"
 */
internal fun shortProductName(name: String): String {
    val full = name.trim()
    val firstWordEnd = full.indexOfFirst { it.isWhitespace() }.takeIf { it >= 0 } ?: return full
    val spec = (firstWordEnd until full.length).firstOrNull { full[it].isDigit() } ?: return full
    return full.take(spec).trim()
}
