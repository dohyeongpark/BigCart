package com.bigcart.core.network.api

import com.bigcart.core.network.dto.ChangeSplitItemsRequest
import com.bigcart.core.network.dto.CreateOrderResponse
import com.bigcart.core.network.dto.CreateSplitRoomRequest
import com.bigcart.core.network.dto.JoinSplitRoomRequest
import com.bigcart.core.network.dto.SplitProductDto
import com.bigcart.core.network.dto.SplitQuoteRequest
import com.bigcart.core.network.dto.SplitQuoteResponse
import com.bigcart.core.network.dto.SplitRoomDto
import com.bigcart.core.network.dto.SplitRoomStatus
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/** 소분 구매 방(서버 SplitRoomController, 고객 전용). 규칙은 docs/BigCart 소분 구매 서버 작업.md. */
interface SplitRoomApi {
    /** 나눌 수 있는 상품 전체(많이 주문한 순). */
    @GET("api/split-rooms/products")
    suspend fun getProducts(): List<SplitProductDto>

    /**
     * 모집 중인 방이 위, 다 찬 방이 아래, 각각 최신순. 닫혔거나 배송일이 지난 방은 없다.
     * 첫 응답은 내 방(방장이거나 참여한 방) 전부와 그 밖의 방 [size] 건(안 보내면 50, 최대 100)이다.
     * 앞에서 받은 마지막 방(내 방 제외)의 상태와 번호를 [afterStatus]·[afterId] 로 함께 보내면 그 뒤의 방만 준다.
     */
    @GET("api/split-rooms")
    suspend fun getRooms(
        @Query("size") size: Int? = null,
        @Query("afterStatus") afterStatus: SplitRoomStatus? = null,
        @Query("afterId") afterId: Long? = null,
    ): List<SplitRoomDto>

    @GET("api/split-rooms/{roomId}")
    suspend fun getRoom(@Path("roomId") roomId: Long): SplitRoomDto

    @POST("api/split-rooms")
    suspend fun createRoom(@Body body: CreateSplitRoomRequest): SplitRoomDto

    /** 방장만. 다른 참여자가 있으면 SPLIT_ROOM_HAS_MEMBERS. 방장의 주문은 함께 환불된다. */
    @DELETE("api/split-rooms/{roomId}")
    suspend fun deleteRoom(@Path("roomId") roomId: Long)

    @POST("api/split-rooms/{roomId}/quote")
    suspend fun quote(@Path("roomId") roomId: Long, @Body body: SplitQuoteRequest): SplitQuoteResponse

    /** 참여(모의 결제). 요청의 expectedAmount 가 서버 계산과 다르면 ORDER_AMOUNT_CHANGED 로 실패하고 참여되지 않는다. */
    @POST("api/split-rooms/{roomId}/orders")
    suspend fun join(@Path("roomId") roomId: Long, @Body body: JoinSplitRoomRequest): CreateOrderResponse

    @PATCH("api/split-rooms/{roomId}/orders/me")
    suspend fun changeItems(@Path("roomId") roomId: Long, @Body body: ChangeSplitItemsRequest): SplitRoomDto

    /** 나가기. 전액 환불된다. */
    @DELETE("api/split-rooms/{roomId}/orders/me")
    suspend fun leave(@Path("roomId") roomId: Long)
}
