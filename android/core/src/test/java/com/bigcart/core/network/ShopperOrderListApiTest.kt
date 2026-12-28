package com.bigcart.core.network

import com.bigcart.core.di.NetworkModule
import com.bigcart.core.network.api.ShopperApi
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

/** 쇼퍼 주문 목록을 나눠 받는 요청이 서버 ShopperOrderController 의 경로·파라미터 이름(size, afterId, beforeId)으로 나가는지. */
class ShopperOrderListApiTest {
    private val sent = mutableListOf<String>()

    private val api: ShopperApi = NetworkModule.provideShopperApi(
        NetworkModule.provideRetrofit(
            OkHttpClient.Builder().addInterceptor { chain ->
                val r = chain.request()
                sent += "${r.method} ${r.url.encodedPath}${r.url.encodedQuery?.let { "?$it" }.orEmpty()}"
                Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(200).message("").body("[]".toResponseBody()).build()
            }.build(),
            NetworkModule.provideJson(),
        ),
    )

    @Test fun `수락 대기 주문은 size 와 afterId 로 이어 받는다`() = runTest {
        api.getAvailableOrders()
        api.getAvailableOrders(size = 50)
        api.getAvailableOrders(size = 50, afterId = 1024)

        assertEquals(
            listOf(
                "GET /api/shopper/orders/available",
                "GET /api/shopper/orders/available?size=50",
                "GET /api/shopper/orders/available?size=50&afterId=1024",
            ),
            sent,
        )
    }

    @Test fun `내가 맡은 주문은 size 와 beforeId 로 이어 받는다`() = runTest {
        api.getMyOrders()
        api.getMyOrders(size = 50)
        api.getMyOrders(size = 50, beforeId = 1024)

        assertEquals(
            listOf(
                "GET /api/shopper/orders",
                "GET /api/shopper/orders?size=50",
                "GET /api/shopper/orders?size=50&beforeId=1024",
            ),
            sent,
        )
    }
}
