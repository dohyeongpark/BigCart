package com.bigcart.core.network

import com.bigcart.core.di.NetworkModule
import com.bigcart.core.network.api.SplitRoomApi
import com.bigcart.core.network.dto.JoinSplitRoomRequest
import com.bigcart.core.network.dto.SplitItemRequest
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 소분 참여 요청의 본 금액(expectedAmount)이 서버 JoinSplitRoomRequestDto 와 같은 이름으로 나가고,
 * 금액이 바뀌었다는 답을 오류 코드로 읽는지. 서버 대신 [respond] 가 답한다.
 */
class SplitRoomJoinAmountApiTest {
    private val sent = mutableListOf<String>()
    private var respond: Pair<Int, String> = 200 to """{"orderId":41}"""

    private val api: SplitRoomApi = NetworkModule.provideSplitRoomApi(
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

    private val items = listOf(SplitItemRequest(124, 5))

    @Test fun `본 금액이 있으면 참여 요청에 싣고 없으면 싣지 않는다`() = runTest {
        assertEquals(41L, api.join(3, JoinSplitRoomRequest(items, "대구 북구 가상로 1", 35.9, 128.6, expectedAmount = 8_500)).orderId)
        api.join(3, JoinSplitRoomRequest(items, "대구 북구 가상로 1", 35.9, 128.6))
        assertEquals(
            listOf(
                """POST /api/split-rooms/3/orders {"items":[{"productId":124,"quantity":5}],"address":"대구 북구 가상로 1","latitude":35.9,"longitude":128.6,"expectedAmount":8500}""",
                """POST /api/split-rooms/3/orders {"items":[{"productId":124,"quantity":5}],"address":"대구 북구 가상로 1","latitude":35.9,"longitude":128.6}""",
            ),
            sent,
        )
    }

    @Test fun `금액이 바뀌었다는 서버 답을 오류 코드로 읽는다`() = runTest {
        respond = 409 to """{"code":"ORDER_AMOUNT_CHANGED","message":"상품 가격이나 배송비가 바뀌었어요. 금액을 다시 확인해 주세요."}"""
        val e = apiCall { api.join(3, JoinSplitRoomRequest(items, "대구 북구 가상로 1", 35.9, 128.6, expectedAmount = 8_500)) }.exceptionOrNull() as ApiException
        assertEquals(ApiErrorCode.ORDER_AMOUNT_CHANGED, e.code)
    }
}
