package com.bigcart.shopper.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.shopper.data.repository.SHOPPER_ORDER_PAGE_SIZE

/*
 * 쇼퍼 주문 목록 나눠 받기. 서버는 수락 대기 주문과 내가 맡았다가 끝난 주문을 SHOPPER_ORDER_PAGE_SIZE 건씩 주고,
 * 화면은 목록 끝에 닿으면 다음 묶음을 이어 붙인다. 진행 중인 내 주문은 첫 응답에 모두 온다.
 */

/** 주문 목록 끝에서 다음 묶음을 불러오는 상태. */
enum class MoreOrders {
    /** 더 받을 주문이 없다. */
    End,
    /** 목록 끝까지 내려가면 다음 묶음을 불러온다. */
    HasMore,
    Loading,
    /** 다음 묶음을 못 받았다. [주문 더 보기]로 다시 시도한다. */
    Failed,
}

/** 서버가 나눠 주는 끝난 주문(완료·취소)인지. 소분 방 상태가 아니라 이 주문의 상태로 본다. */
internal val ShopperOrderSummaryDto.isFinished: Boolean
    get() = status == OrderStatus.COMPLETED || status == OrderStatus.CANCELED

/** 내 주문을 이어 받을 기준: 받은 것 중 맨 뒤의 끝난 주문. 서버는 끝난 주문 번호만 기준으로 받는다. */
internal fun List<ShopperOrderSummaryDto>.lastFinishedId(): Long? = lastOrNull { it.isFinished }?.id

/** 첫 묶음으로 [count] 건을 받은 뒤의 상태. 한 묶음보다 적게 왔으면 더 없다. */
internal fun moreAfterFirstPage(count: Int): MoreOrders =
    if (count < SHOPPER_ORDER_PAGE_SIZE) MoreOrders.End else MoreOrders.HasMore

/**
 * 받아 둔 목록 뒤에 [page] 를 붙인다. 나눠 주지 않는 이전 서버는 전체를 다시 주므로 이미 있는 주문은 뺀다.
 * 새로 온 주문이 없거나 한 묶음보다 적게 왔으면 끝으로 본다.
 */
internal fun List<ShopperOrderSummaryDto>.appendPage(page: List<ShopperOrderSummaryDto>): Pair<List<ShopperOrderSummaryDto>, MoreOrders> {
    val ids = mapTo(HashSet()) { it.id }
    val added = page.filter { it.id !in ids }
    val more = if (added.isEmpty() || page.size < SHOPPER_ORDER_PAGE_SIZE) MoreOrders.End else MoreOrders.HasMore
    return (this + added) to more
}

/**
 * 다시 읽은 내 주문 첫 묶음(이 목록) 뒤에, 앞서 더 받아 둔 끝난 주문([loaded] 중 첫 묶음에 없는 것)을 남겨 둔다.
 * 목록이 첫 묶음으로 줄어들면 내려가 있던 화면이 튄다. 끝난 주문은 상태가 바뀌지 않아 남겨 둬도 된다.
 *
 * 앞서 진행 중이던 주문이 첫 묶음에 없으면 남겨 두지 않는다. 그 주문은 그사이 끝났고 첫 묶음 밖에 있는데,
 * 들어갈 자리(주문 시각 순)가 받아 둔 주문 사이일 수 있어 그대로 이어 받으면 건너뛴다. 이때는 첫 묶음부터 다시 이어 받는다.
 */
internal fun List<ShopperOrderSummaryDto>.withLoadedOlder(loaded: List<ShopperOrderSummaryDto>): List<ShopperOrderSummaryDto> {
    val ids = mapTo(HashSet()) { it.id }
    val older = loaded.filter { it.id !in ids }
    return if (older.all { it.isFinished }) this + older else this
}

/** 건수 표시. 아직 다 받지 않았으면 지금까지 받은 건수다. */
internal fun countLabel(count: Int, more: MoreOrders): String = if (more == MoreOrders.End) "${count}건" else "${count}건 이상"

/** 목록 맨 아래 줄. 이 줄이 화면에 들어오면(목록 끝) 다음 묶음을 불러온다. 묶음이 붙은 뒤에도 보이면 또 불러온다. */
internal fun LazyListScope.moreOrdersItem(more: MoreOrders, onLoadMore: () -> Unit) {
    when (more) {
        MoreOrders.End -> Unit
        MoreOrders.Failed -> item(key = "more") {
            BcButton("주문 더 보기", onLoadMore, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
        }
        MoreOrders.HasMore, MoreOrders.Loading -> item(key = "more") {
            LaunchedEffect(more) { if (more == MoreOrders.HasMore) onLoadMore() }
            Box(Modifier.fillMaxWidth().padding(BcSpace.md.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
    }
}
