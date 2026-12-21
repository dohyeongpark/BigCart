package com.bigcart.customer

import androidx.compose.runtime.Composable
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.UiState
import com.bigcart.customer.ui.order.DeliveryCompletedContent
import com.bigcart.customer.ui.order.previewDeliveredOrder
import com.bigcart.customer.ui.review.ReviewEditContent
import com.bigcart.customer.ui.review.ReviewEditUiState
import org.junit.Rule
import org.junit.Test

/** 배달 완료 화면과 상품평 쓰기(빈 상태·작성 상태) PNG. 시안 Customer_deliveryCompleted·deliveryReviewReady·deliveryReview. */
class DeliveryReviewScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    private fun shot(name: String, content: @Composable () -> Unit) = paparazzi.snapshot(name) { BigCartTheme { content() } }

    @Test fun delivery_completed() = shot("delivery_completed") { DeliveryCompletedContent(UiState.Success(previewDeliveredOrder), {}) }
    @Test fun delivery_completed_loading() = shot("delivery_completed_loading") { DeliveryCompletedContent(UiState.Loading, {}) }
    @Test fun delivery_completed_error() = shot("delivery_completed_error") { DeliveryCompletedContent(UiState.Error("네트워크 연결을 확인해 주세요."), {}) }

    @Test fun review_ready() = shot("review_ready") {
        ReviewEditContent(ReviewEditUiState("무항생제 특란 30구", orderId = 1024), false, {})
    }
    @Test fun review_filled() = shot("review_filled") {
        ReviewEditContent(
            ReviewEditUiState("무항생제 특란 30구", orderId = 1024, rating = 5, content = "알이 큼직하고 삶아도 고소해요.\n아침마다 챙겨 먹기 좋아요."),
            false, {},
        )
    }
}
