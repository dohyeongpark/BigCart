package com.bigcart.customer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.PushBanner
import org.junit.Rule
import org.junit.Test

/** 앱을 보고 있을 때 뜨는 알림 배너. 본문 있음 · 본문 없음 · 긴 글(말줄임). */
class PushBannerScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    @Test fun push_banner() = paparazzi.snapshot("push_banner") {
        BigCartTheme {
            Column(
                Modifier.fillMaxSize().background(BcColor.Surface).padding(BcSpace.md.dp),
                verticalArrangement = Arrangement.spacedBy(BcSpace.lg.dp),
            ) {
                PushBanner("배송을 시작했어요", "쇼퍼가 코스트코 대구점에서 출발했어요.", {})
                PushBanner("새 주문이 들어왔어요", null, {})
                PushBanner("품절된 상품이 있어 차액을 환불해 드려요 확인해 주세요", "커클랜드 시그니춰 유기농 엑스트라 버진 올리브 오일 2L 상품이 품절이라 결제 금액에서 빼 드렸어요. 주문 상세에서 확인해 주세요.", {})
            }
        }
    }
}
