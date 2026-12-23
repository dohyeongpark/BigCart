package com.bigcart.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileImageTest {
    private val base = "https://server.test/"

    @Test fun `서버 경로에 서버 주소를 붙인다`() {
        assertEquals("https://server.test/uploads/profile/2-a.jpg", resolveImageUrl("/uploads/profile/2-a.jpg", base))
        assertEquals("https://server.test/uploads/profile/2-a.jpg", resolveImageUrl("uploads/profile/2-a.jpg", "https://server.test"))
    }

    @Test fun `주소 전체면 그대로 둔다`() {
        assertEquals("https://cdn.test/a.jpg", resolveImageUrl("https://cdn.test/a.jpg", base))
        assertEquals("file:///data/profile.jpg", resolveImageUrl("file:///data/profile.jpg", base))
    }

    @Test fun `사진이 없으면 null`() {
        assertNull(resolveImageUrl(null, base))
        assertNull(resolveImageUrl(" ", base))
    }
}
