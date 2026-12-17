package com.bigcart.shopper

import com.bigcart.shopper.device.GeofenceIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeofenceIdsTest {

    @Test
    fun `주문 번호와 매장 이름을 넣고 그대로 꺼낸다`() {
        val id = GeofenceIds.encode(1026L, "코스트코 대구점")
        assertEquals(1026L to "코스트코 대구점", GeofenceIds.decode(id))
    }

    @Test
    fun `매장 이름에 구분자가 있어도 깨지지 않는다`() {
        val id = GeofenceIds.encode(7L, "A|B")
        assertEquals(7L to "A B", GeofenceIds.decode(id))
    }

    @Test
    fun `시스템 제한 100자를 넘지 않는다`() {
        assertTrue(GeofenceIds.encode(Long.MAX_VALUE, "가".repeat(200)).length <= 100)
    }

    @Test
    fun `다른 형식의 id 는 무시한다`() {
        assertNull(GeofenceIds.decode("other|1|x"))
        assertNull(GeofenceIds.decode("arrive|abc|x"))
        assertNull(GeofenceIds.decode("arrive|1"))
        assertNull(GeofenceIds.decode(""))
    }
}
