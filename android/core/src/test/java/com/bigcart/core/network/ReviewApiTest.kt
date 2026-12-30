package com.bigcart.core.network

import com.bigcart.core.di.NetworkModule
import com.bigcart.core.network.api.ReviewApi
import com.bigcart.core.network.dto.MyReviewDto
import com.bigcart.core.network.dto.OrderItemDto
import com.bigcart.core.network.dto.ReviewCreateRequest
import com.bigcart.core.network.dto.ReviewUpdateRequest
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 내 상품평 한 건 조회와 상품평 기한이 서버 ReviewController·OrderItemDto 와 맞는지. 서버 대신 [respond] 가 답한다. */
class ReviewApiTest {
    private val sent = mutableListOf<String>()
    private var respond: Pair<Int, String> = 204 to ""

    private val retrofit = NetworkModule.provideRetrofit(
        OkHttpClient.Builder().addInterceptor { chain ->
            val r = chain.request()
            val body = Buffer().also { r.body?.writeTo(it) }.readUtf8()
            sent += "${r.method} ${r.url.encodedPath} $body".trim()
            Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(respond.first).message("")
                .body(respond.second.toResponseBody()).build()
        }.build(),
        NetworkModule.provideJson(),
    )
    private val api: ReviewApi = NetworkModule.provideReviewApi(retrofit)

    @Test fun `내 상품평 한 건을 읽고 고칠 수 있는지를 서버 값 그대로 받는다`() = runTest {
        respond = 200 to """{"id":7,"productId":124,"orderItemId":1,"rating":4,"content":"첫 줄\n둘째 줄",
            "createdAt":"2026-12-10T12:00:00","updatedAt":"2026-12-10T12:00:00","editableUntil":"2027-02-26","editable":false}"""
        assertEquals(
            MyReviewDto(7, 124, 1, 4, "첫 줄\n둘째 줄", editableUntil = "2027-02-26", editable = false),
            api.getReview(7),
        )
        assertEquals(listOf("GET /api/reviews/7"), sent)
    }

    @Test fun `기한을 주지 않는 옛 서버의 응답은 고칠 수 있는 글로 읽는다`() = runTest {
        respond = 200 to """{"id":7,"productId":124,"orderItemId":null,"rating":4,"content":"좋아요"}"""
        val review = api.getReview(7)
        assertEquals(true, review.editable)
        assertNull(review.editableUntil)
    }

    @Test fun `기한이 지난 쓰기와 고치기를 전용 오류 코드로 읽는다`() = runTest {
        respond = 409 to """{"code":"REVIEW_EDIT_EXPIRED","message":"후기를 고칠 수 있는 기간이 지났어요. 지우기는 할 수 있어요."}"""
        val edit = apiCall { api.updateReview(7, ReviewUpdateRequest(5, "늦었어요")) }.exceptionOrNull() as ApiException
        assertEquals(ApiErrorCode.REVIEW_EDIT_EXPIRED, edit.code)
        respond = 409 to """{"code":"REVIEW_WRITE_EXPIRED","message":"후기를 쓸 수 있는 기간이 지났어요."}"""
        val write = apiCall { api.createReview(124, ReviewCreateRequest(1, 5, "늦었어요")) }.exceptionOrNull() as ApiException
        assertEquals(ApiErrorCode.REVIEW_WRITE_EXPIRED, write.code)
    }

    @Test fun `주문 품목의 상품평 기한은 서버 값 그대로 읽고 없으면 비워 둔다`() {
        val json = NetworkModule.provideJson()
        val item = json.decodeFromString<OrderItemDto>(
            """{"productId":124,"name":"베이글","quantity":1,"price":8990,"status":"PICKED","orderItemId":1,"reviewId":null,
                "imageUrl":null,"reviewableUntil":"2026-12-28","reviewable":false}""",
        )
        assertEquals("2026-12-28", item.reviewableUntil)
        assertEquals(false, item.reviewable)
        val old = json.decodeFromString<OrderItemDto>("""{"productId":124,"name":"베이글","quantity":1,"price":8990,"status":"PICKED"}""")
        assertNull(old.reviewableUntil)
        assertNull(old.reviewable)
    }
}
