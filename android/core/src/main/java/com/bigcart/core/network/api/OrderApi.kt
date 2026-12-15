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

interface OrderApi {
    /** 주문서 금액 견적. 앱은 응답 금액을 표시만 한다. */
    @POST("api/orders/quote")
    suspend fun quote(@Body body: QuoteRequest): QuoteResponse

    @POST("api/orders")
    suspend fun createOrder(@Body body: CreateOrderRequest): CreateOrderResponse

    @GET("api/orders")
    suspend fun getMyOrders(): List<OrderSummaryDto>

    @GET("api/orders/{orderId}")
    suspend fun getOrder(@Path("orderId") orderId: Long): OrderDetailDto

    /** 고객 취소. 서버가 PLACED 일 때만 허용하고(아니면 ORDER_NOT_CANCELABLE), 취소된 주문을 돌려준다. */
    @POST("api/orders/{orderId}/cancel")
    suspend fun cancelOrder(@Path("orderId") orderId: Long): OrderDetailDto
}
