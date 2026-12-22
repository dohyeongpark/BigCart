package com.bigcart.shopper.membership

/**
 * 멤버십 카드 촬영 안내 틀의 크기(순수 Kotlin). 카드를 폰에서 [DISTANCE_MM] 떨어뜨리면 카드가 틀에 맞는다.
 *
 * 카드가 화면 폭에서 차지하는 비율 = 카드 폭 × 초점 거리(px) ÷ (거리 × 사진 짧은 변(px)).
 * 폰을 세로로 들면 사진의 짧은 변이 화면 가로가 되고, 미리보기 칸이 사진보다 납작해서(FILL_CENTER) 가로는 잘리지 않는다.
 * 기준 폰은 Galaxy S23(SM-S911N) 후면 기본 카메라다. 화각이 다른 폰에서는 맞는 거리가 조금 달라진다.
 */
object CardGuideSpec {
    /** 신용카드 규격(ISO ID-1) 85.6 × 54mm. */
    const val CARD_WIDTH_MM = 85.6f
    const val CARD_HEIGHT_MM = 54f
    const val CARD_RATIO = CARD_WIDTH_MM / CARD_HEIGHT_MM

    /** 카드와 폰 카메라 사이 거리(2026-12-22 사용자 결정). S23 이 초점을 맞출 수 있는 가장 가까운 거리와 같다. */
    const val DISTANCE_MM = 100f

    // S23 의 lens.intrinsicCalibration 과 sensor.info.activeArraySize(4080 × 3060)에서 읽은 값.
    private const val S23_FOCAL_PX = 2775f
    private const val S23_SHORT_SIDE_PX = 3060f

    /** 사진 칸 가로:세로. 카드 틀 위아래로 여백과 안내 문구 자리가 남는 비율. */
    const val FRAME_RATIO = 4f / 3f

    /** 사진 칸 폭에서 카드 틀이 차지하는 비율(약 0.78). */
    val widthFraction: Float = widthFractionAt(DISTANCE_MM)

    /** [distanceMm] 떨어진 카드가 사진 폭에서 차지하는 비율. 1 을 넘으면 카드가 잘린다. */
    fun widthFractionAt(distanceMm: Float): Float =
        CARD_WIDTH_MM * S23_FOCAL_PX / (distanceMm * S23_SHORT_SIDE_PX)
}
