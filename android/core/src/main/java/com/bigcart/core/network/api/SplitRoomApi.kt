package com.bigcart.core.network.api

import com.bigcart.core.network.dto.ChangeSplitItemsRequest
import com.bigcart.core.network.dto.CreateOrderResponse
import com.bigcart.core.network.dto.CreateSplitRoomRequest
import com.bigcart.core.network.dto.JoinSplitRoomRequest
import com.bigcart.core.network.dto.SplitProductDto
import com.bigcart.core.network.dto.SplitQuoteRequest
import com.bigcart.core.network.dto.SplitQuoteResponse
import com.bigcart.core.network.dto.SplitRoomDto
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path

/** 소분 구매 방(서버 SplitRoomController). 고객만 쓸 수 있다. */
interface SplitRoomApi {
    /** 나눌 수 있는 상품 전체(많이 주문한 순). */
    @GET("api/split-rooms/products")
    suspend fun getProducts(): List<SplitProductDto>

    /** 모집 중인 방이 위, 다 찬 방이 아래. 닫혔거나 배송일이 지난 방은 없다. */
    @GET("api/split-rooms")
    suspend fun getRooms(): List<SplitRoomDto>

    @GET("api/split-rooms/{roomId}")
    suspend fun getRoom(@Path("roomId") roomId: Long): SplitRoomDto

    @POST("api/split-rooms")
    suspend fun createRoom(@Body body: CreateSplitRoomRequest): SplitRoomDto

    /** 방장만. 다른 참여자가 있으면 SPLIT_ROOM_HAS_MEMBERS. 방장의 주문은 서버가 전액 환불한다. */
    @DELETE("api/split-rooms/{roomId}")
    suspend fun deleteRoom(@Path("roomId") roomId: Long)

    /** 이미 참여한 방이면 바꿀 최종 수량의 금액을 준다. */
    @POST("api/split-rooms/{roomId}/quote")
    suspend fun quote(@Path("roomId") roomId: Long, @Body body: SplitQuoteRequest): SplitQuoteResponse

    /** 참여(모의 결제). */
    @POST("api/split-rooms/{roomId}/orders")
    suspend fun join(@Path("roomId") roomId: Long, @Body body: JoinSplitRoomRequest): CreateOrderResponse

    @PATCH("api/split-rooms/{roomId}/orders/me")
    suspend fun changeItems(@Path("roomId") roomId: Long, @Body body: ChangeSplitItemsRequest): SplitRoomDto

    /** 나가기. 내 주문을 취소하고 전액 환불한다. */
    @DELETE("api/split-rooms/{roomId}/orders/me")
    suspend fun leave(@Path("roomId") roomId: Long)
}
