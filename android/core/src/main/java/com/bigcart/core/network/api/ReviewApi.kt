package com.bigcart.core.network.api

import com.bigcart.core.network.dto.MyReviewDto
import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ReviewCreateRequest
import com.bigcart.core.network.dto.ReviewDto
import com.bigcart.core.network.dto.ReviewReportRequest
import com.bigcart.core.network.dto.ReviewUpdateRequest
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/** 상품평(명세 F10~F13). 서버 ReviewController 와 1:1. 작성·수정 응답 본문은 쓰지 않고 화면에서 다시 읽는다. */
interface ReviewApi {
    @GET("api/products/{productId}/reviews")
    suspend fun getReviews(
        @Path("productId") productId: Long,
        @Query("sort") sort: String = "LATEST",
        @Query("page") page: Int = 0,
        @Query("size") size: Int = 50,
    ): PageResponse<ReviewDto>

    /** 내가 쓴 상품평 한 건. 남의 상품평이면 FORBIDDEN, 없으면 NOT_FOUND. */
    @GET("api/reviews/{reviewId}")
    suspend fun getReview(@Path("reviewId") reviewId: Long): MyReviewDto

    /** 받지 않은 품목이면 INVALID_STATUS, 쓰기 기한이 지났으면 REVIEW_WRITE_EXPIRED, 이미 썼으면 REVIEW_ALREADY_WRITTEN. */
    @POST("api/products/{productId}/reviews")
    suspend fun createReview(@Path("productId") productId: Long, @Body body: ReviewCreateRequest)

    /** 남의 상품평이면 FORBIDDEN, 없으면 NOT_FOUND, 고치기 기한이 지났으면 REVIEW_EDIT_EXPIRED. */
    @PUT("api/reviews/{reviewId}")
    suspend fun updateReview(@Path("reviewId") reviewId: Long, @Body body: ReviewUpdateRequest)

    @DELETE("api/reviews/{reviewId}")
    suspend fun deleteReview(@Path("reviewId") reviewId: Long)

    /**
     * 상품평 신고(서버 ReviewReportController). 응답 본문은 없다.
     * 내 글이면 REVIEW_REPORT_OWN, 이미 신고했으면 REVIEW_ALREADY_REPORTED, 하루 상한을 넘으면 REVIEW_REPORT_LIMIT_EXCEEDED.
     */
    @POST("api/reviews/{reviewId}/reports")
    suspend fun reportReview(@Path("reviewId") reviewId: Long, @Body body: ReviewReportRequest)
}
