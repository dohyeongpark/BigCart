package com.bigcart.core.network

import com.bigcart.core.network.api.CartApi
import com.bigcart.core.network.api.MemberApi
import com.bigcart.core.network.dto.CartQuantityRequest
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.Base64

/** 앱의 Retrofit·AuthInterceptor 를 그대로 거쳐 서버로 나가는 장바구니 요청. 서버 대신 [respond] 가 답한다. */
class CartApiTest {
    private var token: String? = tokenOf(1)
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
    private val api = retrofit.create(CartApi::class.java)

    private fun tokenOf(memberId: Long): String {
        fun part(json: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray())
        return "${part("""{"alg":"HS256"}""")}.${part("""{"sub":"$memberId","role":"CUSTOMER","exp":1798000000,"iat":1797395200}""")}.c2ln"
    }

    @Test fun `서버 CartController 의 경로와 본문으로 나간다`() = runTest {
        api.setQuantity(TokenOwner(1), 61, CartQuantityRequest(3))
        api.remove(TokenOwner(1), 61)
        respond = 200 to """[{"id":61,"name":"계란","category":"계란","price":16990,"imageUrl":null,"unit":"20ea x 2","orderCount":7,"quantity":3}]"""
        val item = api.getCart(TokenOwner(1)).single()
        assertEquals(listOf("""PUT /api/cart/61 {"quantity":3} (1)""", "DELETE /api/cart/61  (1)", "GET /api/cart  (1)"), sent)
        assertEquals(61L to 3, item.id to item.quantity)
        assertEquals(16990, item.price)
        assertNull(item.imageUrl)
    }

    @Test fun `요청을 만든 뒤 다른 회원으로 바뀌었으면 그 토큰으로 보내지 않는다`() = runTest {
        for (now in listOf(tokenOf(2), null, "읽을 수 없는 토큰")) {
            token = now
            val results = listOf(
                apiCall { api.getCart(TokenOwner(1)) },
                apiCall { api.setQuantity(TokenOwner(1), 61, CartQuantityRequest(3)) },
                apiCall { api.remove(TokenOwner(1), 61) },
            )
            assertEquals(List(3) { ApiErrorCode.NETWORK }, results.map { (it.exceptionOrNull() as ApiException).code })
        }
        assertTrue(sent.isEmpty())
        assertTrue(expired.isEmpty())
    }

    @Test fun `주인을 정하지 않은 요청은 지금 토큰으로 나가고 401 이면 그 세션만 끝난다`() = runTest {
        token = tokenOf(2)
        respond = 401 to """{"code":"UNAUTHORIZED","message":""}"""
        apiCall { retrofit.create(MemberApi::class.java).getMe() }
        assertEquals(listOf("GET /api/members/me  (2)"), sent)
        assertEquals(listOf(tokenOf(2)), expired)
    }
}
