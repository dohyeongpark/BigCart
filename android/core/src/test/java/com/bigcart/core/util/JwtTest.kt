package com.bigcart.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class JwtTest {
    private fun jwt(payload: String) =
        "eyJhbGciOiJIUzI1NiJ9.${Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray())}.c2lnbmF0dXJl"

    @Test fun `sub 를 회원 id 로 읽는다`() {
        assertEquals(2L, memberIdOf(jwt("""{"sub":"2","role":"CUSTOMER","exp":1798000000,"iat":1797395200}""")))
        assertEquals(9_000_000_000L, memberIdOf(jwt("""{"sub":"9000000000"}""")))
    }

    /** JWT 는 + 와 / 대신 - 와 _ 를 쓰고 끝의 = 를 뺀다. */
    @Test fun `URL 용 Base64 로 적힌 토큰도 읽는다`() {
        val token = jwt("""{"role":"???>>>~~~","sub":"7"}""")
        assertTrue(token.any { it == '-' || it == '_' })
        assertEquals(7L, memberIdOf(token))
    }

    @Test fun `읽을 수 없는 토큰은 null`() {
        val broken = listOf(
            "", "fake-token", "a.b.c", "..", "eyJhbGciOiJIUzI1NiJ9.%%%.x",
            jwt("JSON 아님"), jwt("[]"), jwt("{}"), jwt("""{"sub":null}"""), jwt("""{"sub":"abc"}"""), jwt("""{"sub":{"id":1}}"""),
        )
        broken.forEach { assertNull(it, memberIdOf(it)) }
    }
}
