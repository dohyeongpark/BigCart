package com.bigcart.core.network

import com.bigcart.core.di.NetworkModule
import com.bigcart.core.network.api.ShopperApi
import com.bigcart.core.network.dto.SettlementPeriod
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

/** 정산 기간이 서버 enum 이름 그대로 주소에 붙는지. */
class ShopperSettlementApiTest {
    @Test fun `기간을 period 값으로 보낸다`() = runTest {
        val sent = mutableListOf<String>()
        val api = NetworkModule.provideRetrofit(
            OkHttpClient.Builder().addInterceptor { chain ->
                val r = chain.request()
                sent += "${r.method} ${r.url.encodedPath}?${r.url.encodedQuery}"
                val body = """{"period":"DAY","startDate":"2026-12-19","endDate":"2026-12-19","deliveryCount":0,"totalAmount":0,"deliveries":[],"groups":[]}"""
                Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(200).message("").body(body.toResponseBody()).build()
            }.build(),
            NetworkModule.provideJson(),
        ).create(ShopperApi::class.java)
        SettlementPeriod.entries.forEach { api.getSettlement(it) }
        assertEquals(listOf("DAY", "WEEK", "MONTH").map { "GET /api/shopper/settlements?period=$it" }, sent)
    }
}
