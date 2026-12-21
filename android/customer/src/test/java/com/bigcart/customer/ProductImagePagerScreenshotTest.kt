package com.bigcart.customer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.customer.ui.product.ProductImagePager
import org.junit.Rule
import org.junit.Test

/** 상품 상세 사진 영역 PNG. 1장이면 점이 없고, 3장이면 점 3개(첫 점이 길다). 스냅샷에서는 사진 대신 아이콘이 그려진다. */
class ProductImagePagerScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    private fun shot(name: String, images: List<String>) = paparazzi.snapshot(name) {
        BigCartTheme {
            val art = ProductVisual.art("플레인 베이글", "베이커리")
            ProductImagePager(art, images, Modifier.fillMaxWidth().height(300.dp).background(art.background))
        }
    }

    @Test fun single() = shot("single", listOf("https://img.example/1.jpg"))
    @Test fun three() = shot("three", listOf("https://img.example/1.jpg", "https://img.example/2.jpg", "https://img.example/3.jpg"))
}
