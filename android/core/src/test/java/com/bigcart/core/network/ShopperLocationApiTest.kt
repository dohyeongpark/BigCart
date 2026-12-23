package com.bigcart.core.network

import com.bigcart.core.di.NetworkModule
import com.bigcart.core.network.api.ShopperApi
import com.bigcart.core.network.dto.ShopperLocationRequest
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 배송 중 쇼퍼 위치가 서버 ShopperLocationController 의 경로와 본문으로 나가는지. 서버 대신 [respond] 가 답한다. */
class ShopperLocationApiTest {
    private val sent = mutableListOf<String>()
    private var respond = """{"delivering":true}"""

    private val api: ShopperApi = NetworkModule.provideShopperApi(
        NetworkModule.provideRetrofit(
            OkHttpClient.Builder().addInterceptor { chain ->
                val r = chain.request()
                sent += "${r.method} ${r.url.encodedPath} ${Buffer().also { r.body?.writeTo(it) }.readUtf8()}"
                Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(200).message("").body(respond.toResponseBody()).build()
            }.build(),
            NetworkModule.provideJson(),
        ),
    )

    @Test fun `좌표를 보내고 배송 중인지 답을 읽는다`() = runTest {
        assertTrue(api.reportLocation(ShopperLocationRequest(35.90637, 128.618092)).delivering)
        respond = """{"delivering":false}"""
        assertFalse(api.reportLocation(ShopperLocationRequest(35.90637, 128.618092)).delivering)

        assertEquals(List(2) { """POST /api/shopper/location {"latitude":35.90637,"longitude":128.618092}""" }, sent)
    }

    @Test fun `위치를 못 얻었으면 빈 본문으로 보낸다`() = runTest {
        api.reportLocation(ShopperLocationRequest())

        assertEquals(listOf("POST /api/shopper/location {}"), sent)
    }
}
