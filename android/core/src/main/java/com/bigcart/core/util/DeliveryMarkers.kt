package com.bigcart.core.util

/*
 * 배달 현황 막대(designsystem 의 DeliveryProgressCard)에 쇼퍼 아이콘을 놓는 계산과 안내 한 줄. 화면 없이 테스트하려고 따로 뒀다.
 * 서버가 준 위치(%)와 남은 배송지 수를 바꾸지 않는다.
 */

/**
 * 쇼퍼 아이콘의 가로 위치(막대 길이를 1로 본 비율). 다 왔을 때 내 아이콘을 덮지 않게 [minGap] 만큼 앞에서 멈춘다.
 * 막대는 [progress] 까지 그대로 차고 아이콘만 멈춘다.
 *
 * @param progress 쇼퍼가 온 만큼(매장 0, 내 문 앞 1)
 * @param minGap 쇼퍼와 내 아이콘 중심 사이의 최소 간격(막대 길이를 1로 본 비율)
 */
fun shopperMarkerAt(progress: Float, minGap: Float): Float = progress.coerceIn(0f, 1f - minGap.coerceIn(0f, 1f))

/**
 * 쇼퍼 위치 아래에 적는 한 줄.
 *
 * @param remainingStops 쇼퍼가 나보다 먼저 들를 남은 배송지 수(소분 구매). 서버가 준 값이고, 그곳의 고객이 누구인지는 받지 않는다
 */
fun deliveryCaption(remainingStops: Int): String =
    if (remainingStops > 0) "다른 배송지 ${remainingStops}곳을 먼저 들른 뒤 와요." else "쇼퍼가 문 앞으로 오고 있어요."
