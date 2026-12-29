package com.bigcart.core.network

import com.bigcart.core.network.api.AuthApi
import com.bigcart.core.network.api.MemberApi
import com.bigcart.core.network.dto.FindEmailRequest
import com.bigcart.core.network.dto.LoginRequest
import com.bigcart.core.network.dto.MemberUpdateRequest
import com.bigcart.core.network.dto.NicknameRule
import com.bigcart.core.network.dto.Role
import com.bigcart.core.network.dto.WithdrawRequest
import com.bigcart.core.util.memberIdOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.Base64

/**
 * 내 정보 수정(PUT /api/members/me)과 회원 탈퇴(POST /api/auth/withdraw)가 앱의 Retrofit·AuthInterceptor 를 거쳐 나가는 모양,
 * 그리고 닉네임에서 앱이 먼저 거르는 글자. 서버 대신 [respond] 가 답한다.
 */
class AccountApiTest {
    private val token = tokenOf(7)
    private val expired = mutableListOf<String>()
    /** 서버에 닿은 요청: "메서드 경로 본문 (토큰의 회원)" */
    private val sent = mutableListOf<String>()
    private var respond: Pair<Int, String> = 204 to ""

    private val retrofit = Retrofit.Builder()
        .baseUrl("https://server.test/")
        .addConverterFactory(Json { ignoreUnknownKeys = true }.asConverterFactory("application/json".toMediaType()))
        .client(
            OkHttpClient.Builder()
                .addInterceptor(AuthInterceptor({ token }, { expired += it }))
                .addInterceptor { chain ->
                    val r = chain.request()
                    val body = Buffer().also { r.body?.writeTo(it) }.readUtf8()
                    val member = r.header("Authorization")?.removePrefix("Bearer ")?.let(::memberIdOf)
                    sent += "${r.method} ${r.url.encodedPath} $body ($member)"
                    Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(respond.first).message("")
                        .body(respond.second.toResponseBody("application/json".toMediaType())).build()
                }
                .build(),
        )
        .build()
    private val auth = retrofit.create(AuthApi::class.java)
    private val members = retrofit.create(MemberApi::class.java)

    private fun tokenOf(memberId: Long): String {
        fun part(json: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray())
        return "${part("""{"alg":"HS256"}""")}.${part("""{"sub":"$memberId","role":"CUSTOMER","exp":1798000000,"iat":1797395200}""")}.c2ln"
    }

    private fun error(code: String) = """{"code":"$code","message":"서버 문구"}"""

    // ---------- 회원 탈퇴 ----------

    @Test fun `탈퇴 요청은 로그인한 회원의 토큰을 붙여 서버 AuthController 의 경로와 본문으로 나간다`() = runTest {
        auth.withdraw(WithdrawRequest("password-1"))
        assertEquals(listOf("""POST /api/auth/withdraw {"password":"password-1"} (7)"""), sent)
        assertTrue(expired.isEmpty())
    }

    @Test fun `로그인과 아이디 찾기는 토큰이 남아 있어도 붙이지 않는다`() = runTest {
        respond = 200 to """{"accessToken":"a.b.c","role":"CUSTOMER","approved":true}"""
        auth.login(LoginRequest("minji@bigcart.com", "password-1"))
        respond = 200 to """{"maskedEmail":"mi***@bigcart.com","joinedAt":"2026-12-11"}"""
        auth.findEmail(FindEmailRequest("김민지", "010-1234-5678"))
        assertEquals(listOf("(null)", "(null)"), sent.map { it.substringAfterLast(' ') })
        assertTrue(AuthInterceptor.isAuthEndpoint("/api/auth/login"))
        assertTrue(AuthInterceptor.isAuthEndpoint("/api/auth/find-email"))
        assertFalse(AuthInterceptor.isAuthEndpoint("/api/auth/withdraw"))
        assertFalse(AuthInterceptor.isAuthEndpoint("/api/auth/logout"))
    }

    @Test fun `비밀번호가 틀리면 INVALID_PASSWORD 이고 세션은 끝나지 않는다`() = runTest {
        respond = 400 to error("INVALID_PASSWORD")
        val e = apiCall { auth.withdraw(WithdrawRequest("wrong")) }.exceptionOrNull() as ApiException
        assertEquals(ApiErrorCode.INVALID_PASSWORD, e.code)
        assertEquals("비밀번호가 맞지 않아요.", e.message)
        assertTrue("400 은 세션 만료가 아니다", expired.isEmpty())
    }

    @Test fun `탈퇴가 막힌 이유를 코드로 나눈다`() = runTest {
        respond = 409 to error("WITHDRAWAL_BLOCKED")
        assertEquals(ApiErrorCode.WITHDRAWAL_BLOCKED, (apiCall { auth.withdraw(WithdrawRequest("p")) }.exceptionOrNull() as ApiException).code)
        respond = 429 to error("TOO_MANY_REQUESTS")
        assertEquals(ApiErrorCode.TOO_MANY_REQUESTS, (apiCall { auth.withdraw(WithdrawRequest("p")) }.exceptionOrNull() as ApiException).code)
        assertTrue(expired.isEmpty())
    }

    @Test fun `이미 탈퇴한 회원의 토큰이면 401 이라 세션을 끝낸다`() = runTest {
        respond = 401 to error("UNAUTHORIZED")
        assertEquals(ApiErrorCode.UNAUTHORIZED, (apiCall { auth.withdraw(WithdrawRequest("p")) }.exceptionOrNull() as ApiException).code)
        assertEquals(listOf(token), expired)
    }

    // ---------- 내 정보 수정 ----------

    @Test fun `내 정보 수정은 서버 MemberController 의 경로와 본문으로 나가고 바뀐 내 정보를 읽는다`() = runTest {
        respond = 200 to """{"id":7,"email":"minji@bigcart.com","name":"김민서","phone":"010-9999-0000","role":"CUSTOMER","stampCount":3,
            |"nickname":"장보기왕","grade":"WELCOME","profileImageUrl":null}""".trimMargin()
        val me = members.updateMe(MemberUpdateRequest("김민서", "010-9999-0000"))
        assertEquals(listOf("""PUT /api/members/me {"name":"김민서","phone":"010-9999-0000"} (7)"""), sent)
        assertEquals("김민서", me.name)
        assertEquals("010-9999-0000", me.phone)
        assertEquals(Role.CUSTOMER, me.role)
        assertEquals(3, me.stampCount)
    }

    @Test fun `형식이 맞지 않으면 INVALID_INPUT`() = runTest {
        respond = 400 to error("INVALID_INPUT")
        val e = apiCall { members.updateMe(MemberUpdateRequest("김민서", "1234")) }.exceptionOrNull() as ApiException
        assertEquals(ApiErrorCode.INVALID_INPUT, e.code)
    }

    // ---------- 닉네임에서 앱이 먼저 거르는 글자 ----------

    @Test fun `줄바꿈과 보이지 않는 글자와 글자 방향을 바꾸는 문자가 든 닉네임을 거른다`() {
        val blocked = mapOf(
            "줄바꿈" to "가\n나",
            "탭" to "가\t나",
            "폭 없는 빈칸" to "가\u200B나",
            "폭 없는 비연결자" to "가\u200C나",
            "오른쪽에서 왼쪽으로 덮어쓰기" to "가\u202E나",
            "방향 격리" to "가\u2066나\u2069",
            "소프트 하이픈" to "가\u00AD나",
            "바이트 순서 표시" to "가\uFEFF나",
            "줄 구분자" to "가\u2028나",
            "줄바꿈 없는 빈칸" to "가\u00A0나",
            "전각 빈칸" to "가\u3000나",
            "한글 채움 문자" to "가\u3164나",
            "한글 초성 채움" to "가\u115F나",
            "점자 빈칸" to "가\u2800나",
        )
        blocked.forEach { (name, nickname) -> assertTrue(name, NicknameRule.hasBlockedCharacter(nickname)) }
    }

    @Test fun `보통 글자와 이모지는 거르지 않고 서버에 맡긴다`() {
        val allowed = listOf(
            "장보기왕", "대구 장보기", "shopper_01", "Zoë", "山田太郎", "장보기🛒",
            "가\u2764\uFE0F", // 하트 + 이모지 꾸밈 글자: 이모지 뒤에서만 되는 글자라 서버가 판단한다
            "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67", // 가족 이모지(이모지를 잇는 글자)
            "  앞뒤 빈칸  ", // 보내기 전에 앞뒤 빈칸을 뺀다
        )
        allowed.forEach { assertFalse(it, NicknameRule.hasBlockedCharacter(it)) }
    }

    @Test fun `서버가 닉네임을 INVALID_INPUT 으로 거절하면 글자 수가 맞을 때는 글자 안내를 보여 준다`() {
        val length = "닉네임은 2~20자로 입력해 주세요."
        assertEquals(NicknameRule.CHARACTER_MESSAGE, NicknameRule.invalidMessage("a\u0301\u0301\u0301\u0301b", length))
        assertEquals(length, NicknameRule.invalidMessage("가", length))
        assertEquals(length, NicknameRule.invalidMessage("가".repeat(21), length))
    }
}
