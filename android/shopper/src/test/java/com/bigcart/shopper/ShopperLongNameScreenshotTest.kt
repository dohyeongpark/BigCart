package com.bigcart.shopper

import androidx.compose.runtime.Composable
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.ShopperTab
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.shopper.data.fake.FakeShopperData
import com.bigcart.shopper.ui.home.ShopperHomeData
import com.bigcart.shopper.ui.main.ShopperMainContent
import com.bigcart.shopper.ui.order.ShopperOrderContent
import com.bigcart.shopper.ui.receipt.FakeReceiptData
import com.bigcart.shopper.ui.receipt.ReceiptContent
import com.bigcart.shopper.ui.receipt.ReceiptLine
import com.bigcart.shopper.ui.receipt.ReceiptStep
import org.junit.Rule
import org.junit.Test

/** 긴 상품명이 쇼퍼 화면에서 "…" 없이 끝까지 보이는지 확인하는 PNG. 이름은 모두 "끝"으로 끝난다. */
class ShopperLongNameScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    private val longName = "커클랜드 시그니춰 유기농 엑스트라 버진 올리브 오일 대용량 2L x 2병 묶음 끝"

    private fun shot(name: String, content: @Composable () -> Unit) =
        paparazzi.snapshot(name) { BigCartTheme { content() } }

    private fun ShopperOrderDetailDto.withLongNames() = copy(items = items.map { it.copy(name = longName) })
    private fun order(id: Long) = (FakeShopperData.myOrders + FakeShopperData.available).first { it.id == id }.withLongNames()

    @Test fun longName_placed() = shot("longName_placed") { ShopperOrderContent(order(1025), onBack = {}) }
    @Test fun longName_shopping() = shot("longName_shopping") {
        val o = order(1024)
        ShopperOrderContent(o.copy(items = o.items.sortedBy { it.status != ItemStatus.PENDING }), onBack = {})
    }
    @Test fun longName_soldOutConfirm() = shot("longName_soldOutConfirm") {
        ShopperOrderContent(order(1024), onBack = {}, initialSoldOutConfirm = 3)
    }
    @Test fun longName_deliveryTab() = shot("longName_deliveryTab") {
        val o = order(1024)
        ShopperMainContent(
            ShopperTab.Delivery,
            UiState.Success(ShopperHomeData(listOf(FakeShopperData.summary(o)), emptyList(), mapOf(o.id to o))), {}, {}, {},
        )
    }

    private val check = FakeReceiptData.matched.copy(lines = listOf(ReceiptLine(longName, 9_490, 9_490, true)), matchedCount = 1)
    @Test fun longName_receipt() = shot("longName_receipt") { ReceiptContent(order(1024), ReceiptStep.Result(check), onBack = {}) }
    @Test fun longName_receiptEdit() = shot("longName_receiptEdit") {
        ReceiptContent(order(1024), ReceiptStep.Result(check, editing = check.lines.first()), onBack = {})
    }
}
