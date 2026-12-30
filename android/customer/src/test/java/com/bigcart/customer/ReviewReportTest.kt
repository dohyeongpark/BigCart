package com.bigcart.customer

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.MyReviewDto
import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.ReviewDto
import com.bigcart.core.network.dto.ReviewReportReason
import com.bigcart.core.network.dto.ReviewReportRule
import com.bigcart.core.network.dto.ReviewSort
import com.bigcart.core.network.dto.ReviewSummaryDto
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.data.repository.ReviewRepository
import com.bigcart.customer.ui.product.ProductDetailViewModel
import com.bigcart.customer.ui.product.REPORT_DONE_MESSAGE
import com.bigcart.customer.ui.product.ReviewReportCard
import com.bigcart.customer.ui.product.ReviewReportUi
import com.bigcart.customer.ui.product.reportClosingMessage
import com.bigcart.customer.ui.product.reportDetailInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** 신고 요청을 기록하고 정해 둔 결과를 돌려주는 가짜. 상품평 목록은 고정 예시 7개다. */
private class ReportingReviews(private val result: Result<Unit> = Result.success(Unit)) : ReviewRepository {
    val reported = mutableListOf<Triple<Long, ReviewReportReason, String?>>()
    var listRequests = 0
    override suspend fun getReviews(productId: Long, sort: ReviewSort, page: Int): Result<PageResponse<ReviewDto>> {
        listRequests++
        return Result.success(PageResponse(DETAIL_REVIEWS, page, DETAIL_REVIEWS.size, DETAIL_REVIEWS.size.toLong(), last = true))
    }
    override suspend fun getReview(reviewId: Long) = Result.failure<MyReviewDto>(UnsupportedOperationException())
    override suspend fun createReview(productId: Long, orderItemId: Long, rating: Int, content: String) = Result.success(Unit)
    override suspend fun updateReview(reviewId: Long, rating: Int, content: String) = Result.success(Unit)
    override suspend fun deleteReview(reviewId: Long) = Result.success(Unit)
    override suspend fun reportReview(reviewId: Long, reason: ReviewReportReason, detail: String?): Result<Unit> {
        reported += Triple(reviewId, reason, detail)
        return result
    }
}

/** 상품 하나만 돌려주는 상품 저장소. 요약이 이미 있어 상세를 다시 읽지 않는다. */
private class ReportedProduct : ProductRepository {
    override suspend fun getStores() = Result.success(emptyList<com.bigcart.core.network.dto.StoreDto>())
    override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int) =
        Result.success(PageResponse(emptyList<ProductDto>(), 0, 0, 0, true))
    override suspend fun getProduct(productId: Long): Result<ProductDetailDto> = Result.success(
        ProductDetailDto(
            id = 1, name = "한스팜 자연을품은동물복지란20ea x 2", category = "계란", price = 16_990, unit = "20ea x 2",
            rating = 4.4, reviewCount = DETAIL_REVIEWS.size,
            reviewSummary = ReviewSummaryDto("노른자가 진해요\n개수가 많아요", "계란을 자주 먹는 분", DETAIL_REVIEWS.size),
            reviews = DETAIL_REVIEWS.take(5),
        ),
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
class ReviewReportTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private val target = DETAIL_REVIEWS.first()

    private fun vm(reviews: ReviewRepository) =
        ProductDetailViewModel(SavedStateHandle(mapOf("productId" to 1L)), ReportedProduct(), reviews, offlineCart())

    private fun TestScope.toasts(vm: ProductDetailViewModel) = mutableListOf<String>().also { list ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.messages.collect { list += it } }
    }

    // ---------- 화면 PNG ----------

    private fun shot(name: String, content: @Composable () -> Unit) =
        paparazzi.snapshot(name) { BigCartTheme { androidx.compose.foundation.layout.Box(Modifier.padding(BcSpace.lg.dp)) { content() } } }

    @Test fun report_empty() = shot("report_empty") { ReviewReportCard(ReviewReportUi(target), {}, {}, {}, {}) }
    @Test fun report_otherNeedsDetail() = shot("report_otherNeedsDetail") {
        ReviewReportCard(ReviewReportUi(target, ReviewReportReason.OTHER), {}, {}, {}, {})
    }
    @Test fun report_error() = shot("report_error") {
        ReviewReportCard(
            ReviewReportUi(target, ReviewReportReason.SPAM, "같은 글을 여러 상품에 올렸어요", error = ApiErrorCode.NETWORK.message),
            {}, {}, {}, {},
        )
    }
    @Test fun report_sending() = shot("report_sending") {
        ReviewReportCard(ReviewReportUi(target, ReviewReportReason.ABUSE, sending = true), {}, {}, {}, {})
    }

    // ---------- 동작 ----------

    @Test fun detailInputIsOneLineAndLimited() {
        assertEquals("첫 줄 둘째 줄", reportDetailInput("첫 줄\n둘째 줄"))
        assertEquals(ReviewReportRule.MAX_DETAIL, reportDetailInput("가".repeat(300)).length)
    }

    @Test fun submitNeedsReasonAndDetailForOther() {
        assertFalse(ReviewReportUi(target).canSubmit)
        assertTrue(ReviewReportUi(target, ReviewReportReason.SPAM).canSubmit)
        assertFalse(ReviewReportUi(target, ReviewReportReason.OTHER, "   ").canSubmit)
        assertTrue(ReviewReportUi(target, ReviewReportReason.OTHER, "다른 상품 사진이에요").canSubmit)
        assertFalse(ReviewReportUi(target, ReviewReportReason.SPAM, sending = true).canSubmit)
        assertNull(ReviewReportUi(target, ReviewReportReason.SPAM, "  ").detailToSend)
    }

    @Test fun onlySomeFailuresCloseTheDialog() {
        assertEquals(ApiErrorCode.REVIEW_ALREADY_REPORTED.message, reportClosingMessage(ApiErrorCode.REVIEW_ALREADY_REPORTED))
        assertEquals(ApiErrorCode.REVIEW_REPORT_OWN.message, reportClosingMessage(ApiErrorCode.REVIEW_REPORT_OWN))
        assertEquals(ApiErrorCode.REVIEW_REPORT_LIMIT_EXCEEDED.message, reportClosingMessage(ApiErrorCode.REVIEW_REPORT_LIMIT_EXCEEDED))
        assertEquals("이미 지워진 상품평이에요.", reportClosingMessage(ApiErrorCode.NOT_FOUND))
        assertNull(reportClosingMessage(ApiErrorCode.NETWORK))
        assertNull(reportClosingMessage(null))
    }

    @Test fun reportSendsReasonAndTrimmedDetailThenCloses() = runTest {
        val reviews = ReportingReviews()
        val v = vm(reviews)
        val toasts = toasts(v)

        v.openReport(target)
        v.submitReport() // 사유를 고르기 전에는 보내지 않는다
        assertTrue(reviews.reported.isEmpty())
        v.pickReportReason(ReviewReportReason.SPAM)
        v.editReportDetail("  광고 링크가\n있어요 ")
        v.submitReport()

        assertEquals(listOf(Triple(target.id, ReviewReportReason.SPAM, "광고 링크가 있어요")), reviews.reported)
        assertNull(v.report.value)
        assertEquals(listOf(REPORT_DONE_MESSAGE), toasts)
    }

    @Test fun otherWithoutDetailIsNotSent() = runTest {
        val reviews = ReportingReviews()
        val v = vm(reviews)
        v.openReport(target)
        v.pickReportReason(ReviewReportReason.OTHER)
        v.submitReport()
        assertTrue(reviews.reported.isEmpty())
        assertEquals(ReviewReportReason.OTHER, v.report.value?.reason)
    }

    @Test fun alreadyReportedClosesWithMessage() = runTest {
        val v = vm(ReportingReviews(Result.failure(ApiException(ApiErrorCode.REVIEW_ALREADY_REPORTED))))
        val toasts = toasts(v)
        v.openReport(target)
        v.pickReportReason(ReviewReportReason.ABUSE)
        v.submitReport()
        assertNull(v.report.value)
        assertEquals(listOf(ApiErrorCode.REVIEW_ALREADY_REPORTED.message), toasts)
    }

    @Test fun networkFailureKeepsDialogOpenForRetry() = runTest {
        val v = vm(ReportingReviews(Result.failure(ApiException(ApiErrorCode.NETWORK))))
        val toasts = toasts(v)
        v.openReport(target)
        v.pickReportReason(ReviewReportReason.ABUSE)
        v.submitReport()
        val ui = v.report.value
        assertEquals(ApiErrorCode.NETWORK.message, ui?.error)
        assertEquals(false, ui?.sending)
        assertTrue(toasts.isEmpty())
        v.closeReport()
        assertNull(v.report.value)
    }

    @Test fun deletedReviewClosesAndReloadsList() = runTest {
        val reviews = ReportingReviews(Result.failure(ApiException(ApiErrorCode.NOT_FOUND)))
        val v = vm(reviews)
        val toasts = toasts(v)
        val before = reviews.listRequests
        v.openReport(target)
        v.pickReportReason(ReviewReportReason.IRRELEVANT)
        v.submitReport()
        assertNull(v.report.value)
        assertEquals(listOf("이미 지워진 상품평이에요."), toasts)
        assertEquals(before + 1, reviews.listRequests)
    }
}
