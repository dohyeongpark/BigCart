package com.bigcart.core.network.api

import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.CreateOrderResponse
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderSummaryDto
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.QuoteResponse
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface OrderApi {
    /** 주문서 금액 견적. 앱은 응답 금액을 표시만 한다. */
    @POST("api/orders/quote")
    suspend fun quote(@Body body: QuoteRequest): QuoteResponse

    @POST("api/orders")
    suspend fun createOrder(@Body body: CreateOrderRequest): CreateOrderResponse

    /** 최근 주문부터 [size] 건(안 보내면 50, 최대 100). [beforeId] 를 보내면 그 주문보다 오래된 것부터 준다. */
    @GET("api/orders")
    suspend fun getMyOrders(@Query("size") size: Int? = null, @Query("beforeId") beforeId: Long? = null): List<OrderSummaryDto>

    @GET("api/orders/{orderId}")
    suspend fun getOrder(@Path("orderId") orderId: Long): OrderDetailDto

    /** 고객 취소. 서버가 PLACED 일 때만 허용하고(아니면 ORDER_NOT_CANCELABLE), 취소된 주문을 돌려준다. */
    @POST("api/orders/{orderId}/cancel")
    suspend fun cancelOrder(@Path("orderId") orderId: Long): OrderDetailDto
}
