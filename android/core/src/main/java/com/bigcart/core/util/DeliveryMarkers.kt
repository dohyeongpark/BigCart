package com.bigcart.core.util

/*
 * 배달 현황 막대(designsystem 의 DeliveryProgressCard)에 아이콘을 놓는 계산. 화면 없이 테스트하려고 따로 뒀다.
 * 서버가 준 위치(%)를 바꾸지 않는다. 아이콘끼리 겹쳐서 가려지지 않게 벌리기만 한다.
 */

/** 나보다 먼저 받는 고객 한 명. [name] 은 서버가 이미 가린 표시 이름, [positionPercent] 는 막대 위의 위치(매장 0, 내 문 앞 100). */
data class DeliveryStop(val name: String, val imagePath: String?, val positionPercent: Int, val delivered: Boolean)

/**
 * 막대 길이를 1로 봤을 때의 가로 위치.
 * @property progress 쇼퍼가 온 만큼(막대를 채우는 길이)
 * @property shopperLimit 쇼퍼 아이콘이 갈 수 있는 끝. 다음에 들를 곳의 아이콘을 덮지 않게 그 앞에서 멈춘다
 * @property stops 먼저 받는 고객의 아이콘 위치(받은 순서 그대로). 내 아이콘은 늘 1
 */
data class DeliveryMarkers(val progress: Float, val shopperLimit: Float, val stops: List<Float>) {
    /** 쇼퍼 아이콘의 위치. */
    val shopper: Float get() = shopperAt(progress)

    fun shopperAt(progress: Float): Float = minOf(progress, shopperLimit)
}

/**
 * 서버가 준 위치(%)를 막대 위의 아이콘 위치로 옮긴다.
 * 가까이 사는 고객끼리는 위치가 거의 같아 아이콘이 포개지므로 아이콘 중심이 [minGap] 이상 떨어지게 벌리고,
 * 쇼퍼 위치도 같은 눈금으로 옮겨서 쇼퍼가 아직 안 들른 고객을 지나친 것처럼 보이지 않게 한다.
 *
 * @param minGap 아이콘 중심 사이의 최소 간격(막대 길이를 1로 본 비율). 고객이 많으면 다 들어가도록 줄여 쓴다
 */
fun deliveryMarkers(shopperPercent: Int, stops: List<DeliveryStop>, minGap: Float): DeliveryMarkers {
    val n = stops.size
    val gap = minGap.coerceIn(0f, 1f / (n + 1))
    // 서버 위치: 매장 0, 고객들, 나 1.
    val given = FloatArray(n + 2).also { a ->
        stops.forEachIndexed { i, s -> a[i + 1] = s.positionPercent.coerceIn(0, 100) / 100f }
        a[n + 1] = 1f
    }
    // 벌린 위치: 내 쪽에서부터 한 칸씩 띄우고, 매장 쪽에도 쇼퍼가 설 자리를 남긴다.
    val placed = given.copyOf()
    for (i in n downTo 1) placed[i] = minOf(placed[i], placed[i + 1] - gap)
    for (i in 1..n) placed[i] = maxOf(placed[i], gap * i)

    val at = shopperPercent.coerceIn(0, 100) / 100f
    val k = (1..n + 1).first { given[it] >= at }
    val span = given[k] - given[k - 1]
    val along = if (span <= 0f) 1f else ((at - given[k - 1]) / span).coerceIn(0f, 1f)
    val progress = placed[k - 1] + (placed[k] - placed[k - 1]) * along

    // 다음에 들를 곳: 아직 못 받은 첫 고객, 없으면 나.
    val next = stops.indexOfFirst { !it.delivered }.let { if (it < 0) n + 1 else it + 1 }
    return DeliveryMarkers(
        progress = progress.coerceIn(0f, 1f),
        shopperLimit = (placed[next] - gap).coerceAtLeast(0f),
        stops = placed.slice(1..n),
    )
}

/** 쇼퍼 위치 아래에 적는 한 줄. 서버가 준 [stops] 의 배달 여부를 문장으로 옮기기만 한다. */
fun deliveryCaption(stops: List<DeliveryStop>): String {
    val waiting = stops.filter { !it.delivered }
    return when {
        stops.isEmpty() -> "쇼퍼가 문 앞으로 오고 있어요."
        waiting.isEmpty() -> "앞 배송지를 모두 마치고 문 앞으로 오고 있어요."
        waiting.size == 1 -> "${waiting[0].name}님에게 먼저 들른 뒤 와요."
        else -> "${waiting[0].name}님 외 ${waiting.size - 1}명에게 먼저 들른 뒤 와요."
    }
}
