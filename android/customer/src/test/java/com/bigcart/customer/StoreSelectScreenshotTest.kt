package com.bigcart.customer

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.data.location.MyLocation
import com.bigcart.customer.ui.store.SearchedPlace
import com.bigcart.customer.ui.store.StoreSelectContent
import com.bigcart.customer.ui.store.StoreSelectUiState
import org.junit.Rule
import org.junit.Test

/** 매장 선택 화면 PNG. 매장 값은 서버 GET /api/stores(2026-12-20)와 같다. */
class StoreSelectScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    private val me = LatLng(35.8714, 128.6014)
    private val ready = StoreSelectUiState(
        stores = UiState.Success(
            listOf(
                StoreDto(1, "코스트코 대구점", "대구광역시 북구 검단로 97 (산격동 1817)", 35.90637, 128.618092),
                StoreDto(2, "코스트코 대구혁신도시점", "대구광역시 동구 첨단로 10 (신서동 1187)", 35.877005, 128.730747),
            ),
        ),
        me = me,
    )

    private fun shot(name: String, s: StoreSelectUiState, location: MyLocation = MyLocation.Found(me)) =
        paparazzi.snapshot(name) {
            // 카카오 지도를 받지 않고 늘 약도를 그리게 한다. 받게 두면 응답이 늦은 테스트만 빈 지도로 찍힌다.
            CompositionLocalProvider(LocalInspectionMode provides true) {
                BigCartTheme { StoreSelectContent(s, location) }
            }
        }

    @Test fun near() = shot("near", ready)
    @Test fun searched() = shot("searched", ready.copy(query = "신서동", selectedId = 2))
    @Test fun place() = shot("place", ready.copy(query = "수성구", place = SearchedPlace("수성구", LatLng(35.8582, 128.6306))))
    @Test fun noPermission() = shot("noPermission", ready.copy(me = null), MyLocation.NoPermission)
    @Test fun empty() = shot("empty", ready.copy(query = "없는매장"))
    @Test fun error() = shot("error", StoreSelectUiState(stores = UiState.Error("인터넷 연결을 확인해 주세요.")))
}
