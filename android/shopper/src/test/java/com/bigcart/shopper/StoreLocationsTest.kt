package com.bigcart.shopper

import com.bigcart.shopper.device.ARRIVAL_RADIUS_M
import com.bigcart.shopper.device.StoreLocations
import com.bigcart.shopper.device.arrivalInfo
import com.bigcart.shopper.device.distanceMeters
import com.bigcart.shopper.device.formatDistance
import com.bigcart.shopper.device.isNearStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** S02 매장 도착 안내의 거리 계산·매장 찾기. 판단은 서버가 하지만 안내 문구가 엉뚱하면 안 된다. */
class StoreLocationsTest {

    @Test fun `같은 좌표는 0m, 위도 1000분의 1도는 약 111m`() {
        assertEquals(0.0, distanceMeters(35.9106, 128.6110, 35.9106, 128.6110), 0.001)
        assertEquals(111.2, distanceMeters(35.9106, 128.6110, 35.9116, 128.6110), 0.5)
    }

    @Test fun `두 매장 사이 직선 거리는 약 12km`() {
        val d = distanceMeters(35.9106, 128.6110, 35.8722, 128.7372)
        assertTrue("실제 $d", d in 12_000.0..12_500.0)
    }

    @Test fun `대구점은 대구혁신도시점과 헷갈리지 않는다`() {
        assertEquals("코스트코 대구점", StoreLocations.find("코스트코 대구점")?.name)
        assertEquals("코스트코 대구혁신도시점", StoreLocations.find("코스트코 대구혁신도시점")?.name)
        assertEquals("코스트코 대구혁신도시점", StoreLocations.find(" 코스트코 대구혁신도시점 ")?.name)
        assertNull(StoreLocations.find("이마트 반야월점"))
        assertNull(StoreLocations.find(""))
        assertNull(StoreLocations.find(null))
    }

    @Test fun `반경 200m 경계에서 안쪽만 도착으로 본다`() {
        assertTrue(isNearStore(ARRIVAL_RADIUS_M.toDouble()))
        assertTrue(isNearStore(0.0))
        assertFalse(isNearStore(ARRIVAL_RADIUS_M + 0.1))
        assertFalse(isNearStore(null))
    }

    @Test fun `거리 표시는 1km 미만은 m, 이상은 소수 한 자리 km`() {
        assertEquals("0m", formatDistance(0.0))
        assertEquals("850m", formatDistance(850.4))
        assertEquals("1.0km", formatDistance(999.6))
        assertEquals("1.2km", formatDistance(1_234.0))
        assertEquals("12.3km", formatDistance(12_345.0))
    }

    @Test fun `위치가 없거나 매장을 모르면 거리 없이 안내한다`() {
        val noLocation = arrivalInfo("코스트코 대구점", null, null, locationAllowed = false)
        assertNull(noLocation.distanceM)
        assertFalse(noLocation.near)
        assertFalse(noLocation.locationAllowed)

        val unknownStore = arrivalInfo("모르는 매장", 35.9106, 128.6110, locationAllowed = true)
        assertNull(unknownStore.store)
        assertNull(unknownStore.distanceText)
    }

    @Test fun `매장 50m 앞이면 도착 안내, 1km 밖이면 아니다`() {
        val near = arrivalInfo("코스트코 대구점", 35.90682, 128.618092, locationAllowed = true)
        assertTrue(near.near)
        assertEquals("50m", near.distanceText)

        val far = arrivalInfo("코스트코 대구점", 35.91637, 128.618092, locationAllowed = true)
        assertFalse(far.near)
        assertEquals("1.1km", far.distanceText)
    }
}
