package com.bigcart.core.network

import com.bigcart.core.di.NetworkModule
import com.bigcart.core.network.api.SplitRoomApi
import com.bigcart.core.network.dto.SplitRoomStatus
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

/** 소분 방 목록을 나눠 받는 요청이 서버 SplitRoomController 의 파라미터 이름(size, afterStatus, afterId)과 값으로 나가는지. */
class SplitRoomListApiTest {
    private val sent = mutableListOf<String>()

    private val api: SplitRoomApi = NetworkModule.provideSplitRoomApi(
        NetworkModule.provideRetrofit(
            OkHttpClient.Builder().addInterceptor { chain ->
                val r = chain.request()
                sent += "${r.method} ${r.url.encodedPath}${r.url.encodedQuery?.let { "?$it" }.orEmpty()}"
                Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(200).message("").body("[]".toResponseBody()).build()
            }.build(),
            NetworkModule.provideJson(),
        ),
    )

    @Test fun `방 목록은 size 와 마지막 방의 상태·번호로 이어 받는다`() = runTest {
        api.getRooms()
        api.getRooms(size = 50)
        api.getRooms(size = 50, afterStatus = SplitRoomStatus.OPEN, afterId = 1024)
        api.getRooms(size = 50, afterStatus = SplitRoomStatus.FULL, afterId = 7)

        assertEquals(
            listOf(
                "GET /api/split-rooms",
                "GET /api/split-rooms?size=50",
                "GET /api/split-rooms?size=50&afterStatus=OPEN&afterId=1024",
                "GET /api/split-rooms?size=50&afterStatus=FULL&afterId=7",
            ),
            sent,
        )
    }
}
