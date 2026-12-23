package com.bigcart.customer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import com.bigcart.core.designsystem.DeliveryProgressCard
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.network.dto.OrderDeliveryDto
import com.bigcart.customer.ui.groupbuy.SplitOrderContent
import com.bigcart.customer.ui.groupbuy.previewDeliveringSplitOrder
import com.bigcart.customer.ui.order.OrderDetailBody
import com.bigcart.customer.ui.order.previewDeliveringOrder
import org.junit.Rule
import org.junit.Test

/**
 * 배송 중 배달 현황(쇼퍼가 나에게 다가오는 막대) PNG. 일반 주문·소분 구매와 쇼퍼 위치를 못 받은 경우.
 * 소분 구매에서도 막대에는 쇼퍼와 나만 있고, 다른 고객은 그리지 않는다.
 */
class DeliveryProgressScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    private fun shot(name: String, content: @Composable () -> Unit) = paparazzi.snapshot(name) { BigCartTheme { content() } }

    /** 카드만 모아서: 출발 직후 · 절반 · 추정 · 소분(먼저 들를 곳이 두 곳 남음). */
    @Test fun deliveryProgress_cards() = shot("deliveryProgress_cards") {
        Column(
            Modifier.fillMaxSize().background(BcColor.Background).padding(BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
        ) {
            DeliveryProgressCard(0, estimated = false, shopperImagePath = null, myImagePath = null)
            DeliveryProgressCard(45, estimated = false, shopperImagePath = null, myImagePath = null)
            DeliveryProgressCard(20, estimated = true, shopperImagePath = null, myImagePath = null)
            DeliveryProgressCard(40, estimated = false, shopperImagePath = null, myImagePath = null, remainingStops = 2)
        }
    }

    /** 다 왔을 때: 막대는 끝까지 차고, 쇼퍼 아이콘은 내 아이콘을 덮지 않게 그 앞에서 멈춘다. */
    @Test fun deliveryProgress_arriving() = shot("deliveryProgress_arriving") {
        Column(
            Modifier.fillMaxSize().background(BcColor.Background).padding(BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
        ) {
            DeliveryProgressCard(90, estimated = false, shopperImagePath = null, myImagePath = null)
            DeliveryProgressCard(99, estimated = false, shopperImagePath = null, myImagePath = null)
            DeliveryProgressCard(95, estimated = true, shopperImagePath = null, myImagePath = null)
            DeliveryProgressCard(60, estimated = true, shopperImagePath = null, myImagePath = null, remainingStops = 1)
        }
    }

    @Test fun orderDetail_delivering_progress() = shot("orderDetail_delivering_progress") {
        OrderDetailBody(previewDeliveringOrder, error = null, modifier = Modifier.fillMaxSize().background(BcColor.Background), onReview = {})
    }

    @Test fun orderDetail_delivering_estimated() = shot("orderDetail_delivering_estimated") {
        OrderDetailBody(
            previewDeliveringOrder.copy(delivery = OrderDeliveryDto(progressPercent = 20, estimated = true)),
            error = null, modifier = Modifier.fillMaxSize().background(BcColor.Background), onReview = {},
        )
    }

    /** 소분 구매: 쇼퍼가 다른 배송지를 먼저 들르는 중이어도 다른 고객은 보이지 않고 한 줄 안내만 나온다. */
    @Test fun splitOrder_delivering_progress() = shot("splitOrder_delivering_progress") {
        SplitOrderContent(UiState.Success(previewDeliveringSplitOrder), {}, {})
    }
}
