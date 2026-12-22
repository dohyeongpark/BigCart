package com.bigcart.core.network

import com.bigcart.core.di.NetworkModule
import com.bigcart.core.network.api.AddressApi
import com.bigcart.core.network.dto.AddressDto
import com.bigcart.core.network.dto.AddressRequest
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Test

/** 앱의 Retrofit 설정으로 나가는 배송지 요청이 서버 AddressController 와 맞는지. 서버 대신 [respond] 가 답한다. */
class AddressApiTest {
    private val sent = mutableListOf<String>()
    private var respond: Pair<Int, String> = 204 to ""

    private val api: AddressApi = NetworkModule.provideAddressApi(
        NetworkModule.provideRetrofit(
            OkHttpClient.Builder().addInterceptor { chain ->
                val r = chain.request()
                val body = Buffer().also { r.body?.writeTo(it) }.readUtf8()
                sent += "${r.method} ${r.url.encodedPath} $body".trim()
                Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(respond.first).message("")
                    .body(respond.second.toResponseBody()).build()
            }.build(),
            NetworkModule.provideJson(),
        ),
    )

    private val home = """{"id":7,"label":"집","zonecode":"41585","roadAddress":"대구 북구 가상로 1","detail":"","recipientName":null,"recipientPhone":null,"isDefault":true}"""

    @Test fun `서버 AddressController 의 경로와 본문으로 나가고 응답을 읽는다`() = runTest {
        api.delete(7)
        api.setDefault(7)
        respond = 200 to "[$home]"
        assertEquals(listOf(AddressDto(7, "집", "41585", "대구 북구 가상로 1", isDefault = true)), api.getAddresses())
        respond = 201 to home
        assertEquals(7L, api.add(AddressRequest("집", "41585", "대구 북구 가상로 1")).id)
        api.update(7, AddressRequest("집", "41585", "대구 북구 가상로 1", "101호"))
        assertEquals(
            listOf(
                "DELETE /api/addresses/7",
                "PUT /api/addresses/7/default",
                "GET /api/addresses",
                """POST /api/addresses {"label":"집","zonecode":"41585","roadAddress":"대구 북구 가상로 1"}""",
                """PUT /api/addresses/7 {"label":"집","zonecode":"41585","roadAddress":"대구 북구 가상로 1","detail":"101호"}""",
            ),
            sent,
        )
    }

    @Test fun `10개가 차 있으면 전용 오류 코드로 읽는다`() = runTest {
        respond = 409 to """{"code":"ADDRESS_LIMIT_EXCEEDED","message":"배송지는 10개까지 저장할 수 있어요."}"""
        val e = apiCall { api.add(AddressRequest("집", "41585", "대구")) }.exceptionOrNull() as ApiException
        assertEquals(ApiErrorCode.ADDRESS_LIMIT_EXCEEDED, e.code)
    }
}
