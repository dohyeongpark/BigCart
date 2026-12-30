package com.bigcart.customer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.UiState
import com.bigcart.customer.ui.order.DeliveryCompletedContent
import com.bigcart.customer.ui.order.OrderDetailBody
import com.bigcart.customer.ui.order.previewDeliveredOrder
import com.bigcart.customer.ui.order.previewReviewWindowOrder
import com.bigcart.customer.ui.product.ReviewRow
import com.bigcart.customer.ui.product.previewLongReview
import com.bigcart.customer.ui.review.ReviewEditContent
import com.bigcart.customer.ui.review.ReviewEditUiState
import org.junit.Rule
import org.junit.Test

/** 배달 완료 화면과 상품평 쓰기(빈 상태·작성 상태) PNG. 시안 Customer_deliveryCompleted·deliveryReviewReady·deliveryReview. */
class DeliveryReviewScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    private fun shot(name: String, content: @Composable () -> Unit) = paparazzi.snapshot(name) { BigCartTheme { content() } }

    /** 화면 틀 없이 본문만 찍는 장의 바탕. */
    private val onBackground = Modifier.fillMaxSize().background(BcColor.Background)

    @Test fun delivery_completed() = shot("delivery_completed") { DeliveryCompletedContent(UiState.Success(previewDeliveredOrder), {}) }
    /** 서버가 준 상품평 쓰기 기한 안내. 기한이 지나면 안 쓴 품목의 버튼이 사라지고 쓴 글의 "수정"만 남는다. */
    @Test fun delivery_completed_reviewDeadline() = shot("delivery_completed_reviewDeadline") {
        DeliveryCompletedContent(UiState.Success(previewReviewWindowOrder(open = true)), {})
    }
    @Test fun delivery_completed_reviewExpired() = shot("delivery_completed_reviewExpired") {
        DeliveryCompletedContent(UiState.Success(previewReviewWindowOrder(open = false)), {})
    }
    @Test fun orderDetail_reviewDeadline() = shot("orderDetail_reviewDeadline") {
        OrderDetailBody(previewReviewWindowOrder(open = true), error = null, modifier = onBackground, onReview = {})
    }
    @Test fun orderDetail_reviewExpired() = shot("orderDetail_reviewExpired") {
        OrderDetailBody(previewReviewWindowOrder(open = false), error = null, modifier = onBackground, onReview = {})
    }
    /** 긴 상품평은 줄여 보여 주고 "더 보기"를 둔다. 펼치면 "접기". */
    @Test fun reviewRow_collapsed() = shot("reviewRow_collapsed") {
        Column(onBackground.padding(BcSpace.lg.dp)) { ReviewRow(previewLongReview) }
    }
    @Test fun reviewRow_expanded() = shot("reviewRow_expanded") {
        Column(onBackground.padding(BcSpace.lg.dp)) { ReviewRow(previewLongReview, initiallyExpanded = true) }
    }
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
