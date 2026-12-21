package com.bigcart.customer.ui.groupbuy

import androidx.compose.runtime.Composable

/**
 * 하단 탭 "소분 구매". 방 목록 → 방 만들기(매장 선택·상품 추가·완료) / 방 상세 → 수량 선택 을 탭 안에서 바꿔 보여 준다.
 * TODO(11번): 화면 구현 전 임시 자리.
 */
@Composable
fun GroupBuyTab(
    /** 수량 선택에서 "소액 구매에 담기" 뒤 장바구니(소액 구매 탭)를 연다. */
    onSmallCart: () -> Unit,
    /** 방 목록의 뒤로 가기(홈 탭으로). */
    onExit: () -> Unit = {},
    /** 장바구니 "수량 변경"처럼 밖에서 바로 열 방(수량 선택). 열고 나면 [onRoomConsumed]. */
    requestedRoomId: Long? = null,
    onRoomConsumed: () -> Unit = {},
) {
    // TODO(11번): 방 목록·방 만들기·방 상세·수량 선택
}
