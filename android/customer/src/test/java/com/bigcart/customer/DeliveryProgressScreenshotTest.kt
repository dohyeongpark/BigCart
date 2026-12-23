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
import com.bigcart.core.util.DeliveryStop
import com.bigcart.customer.ui.groupbuy.SplitOrderContent
import com.bigcart.customer.ui.groupbuy.previewDeliveringSplitOrder
import com.bigcart.customer.ui.order.OrderDetailBody
import com.bigcart.customer.ui.order.previewDeliveringOrder
import org.junit.Rule
import org.junit.Test

/** 배송 중 배달 현황(쇼퍼가 나에게 다가오는 막대) PNG. 일반 주문·소분 구매와 쇼퍼 위치를 못 받은 경우. */
class DeliveryProgressScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    private fun shot(name: String, content: @Composable () -> Unit) = paparazzi.snapshot(name) { BigCartTheme { content() } }

    private fun stop(name: String, percent: Int, delivered: Boolean = false) = DeliveryStop(name, null, percent, delivered)

    /** 카드만 모아서: 출발 직후 · 절반 · 추정 · 소분(한 곳 완료) · 이웃끼리 소분 · 곧 도착. */
    @Test fun deliveryProgress_cards() = shot("deliveryProgress_cards") {
        Column(
            Modifier.fillMaxSize().background(BcColor.Background).padding(BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
        ) {
            DeliveryProgressCard(0, estimated = false, shopperImagePath = null, myImagePath = null)
            DeliveryProgressCard(45, estimated = false, shopperImagePath = null, myImagePath = null)
            DeliveryProgressCard(20, estimated = true, shopperImagePath = null, myImagePath = null)
            DeliveryProgressCard(
                40, estimated = false, shopperImagePath = null, myImagePath = null,
                stopsBeforeMe = listOf(stop("정○○", 25, delivered = true), stop("장보기왕", 60)),
            )
            DeliveryProgressCard(
                30, estimated = false, shopperImagePath = null, myImagePath = null,
                stopsBeforeMe = listOf(stop("김○○", 93), stop("라면좋아", 96)),
            )
        }
    }

    /** 다 왔을 때: 쇼퍼 아이콘이 다음에 들를 고객이나 나를 덮지 않는다. */
    @Test fun deliveryProgress_arriving() = shot("deliveryProgress_arriving") {
        Column(
            Modifier.fillMaxSize().background(BcColor.Background).padding(BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
        ) {
            DeliveryProgressCard(99, estimated = false, shopperImagePath = null, myImagePath = null)
            DeliveryProgressCard(
                60, estimated = false, shopperImagePath = null, myImagePath = null,
                stopsBeforeMe = listOf(stop("정○○", 25, delivered = true), stop("장보기왕", 60)),
            )
            DeliveryProgressCard(
                99, estimated = true, shopperImagePath = null, myImagePath = null,
                stopsBeforeMe = listOf(stop("정○○", 25, delivered = true), stop("장보기왕", 60, delivered = true)),
            )
            DeliveryProgressCard(
                96, estimated = false, shopperImagePath = null, myImagePath = null,
                stopsBeforeMe = listOf(stop("김○○", 93, delivered = true), stop("라면좋아", 96)),
            )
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

    @Test fun splitOrder_delivering_progress() = shot("splitOrder_delivering_progress") {
        SplitOrderContent(UiState.Success(previewDeliveringSplitOrder), {}, {})
    }
}
