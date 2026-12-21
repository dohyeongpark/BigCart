package com.bigcart.customer

import androidx.lifecycle.SavedStateHandle
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.ReviewDto
import com.bigcart.core.network.dto.ReviewSort
import com.bigcart.core.network.dto.ReviewSummaryDto
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartDao
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.data.repository.ReviewRepository
import com.bigcart.customer.ui.product.ProductDetailScreen
import com.bigcart.customer.ui.product.ProductDetailViewModel
import com.bigcart.customer.ui.product.SummaryUi
import com.bigcart.customer.ui.product.reviewDate
import com.bigcart.customer.ui.product.summaryUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** 상품 상세 상품평 예시(서버 시드 후기와 같은 모양). */
internal val DETAIL_REVIEWS = listOf(
    ReviewDto(8, "정○○", 5, "계란찜이 부드럽게 잘 돼요. 다음에도 이걸로 살 거예요.", "2026-12-04T12:00:00"),
    ReviewDto(7, "배○○", 4, "신선도는 만족해요. 판이 두 개라 냉장고 정리가 조금 번거로워요.", "2026-11-29T12:00:00"),
    ReviewDto(6, "송○○", 5, "크기가 고르고 껍데기가 단단해요. 베이킹용으로도 좋아요.", "2026-11-23T12:00:00"),
    ReviewDto(5, "강○○", 3, "혼자 사는데 40개는 많아요. 유통기한 안에 다 먹으려면 매일 두세 개씩 먹어야 해요.", "2026-11-18T12:00:00"),
    ReviewDto(4, "임○○", 5, "동물복지란인데 가격이 착해요. 삶은 계란 만들어 두고 먹어요.", "2026-11-14T12:00:00"),
    ReviewDto(3, "윤○○", 4, "노른자 색이 진해요.", "2026-11-09T12:00:00"),
    ReviewDto(2, "한○○", 5, "가족이 다 잘 먹어요.", "2026-11-05T12:00:00"),
)

/** 지연 없는 상품평 목록 가짜. 쪽 크기 5, 정렬은 서버 ReviewSort 와 같은 기준. */
internal class DetailReviews(
    private val all: List<ReviewDto> = DETAIL_REVIEWS,
    private val fail: Boolean = false,
) : ReviewRepository {
    val requested = mutableListOf<Pair<ReviewSort, Int>>()
    override suspend fun getReviews(productId: Long, sort: ReviewSort, page: Int): Result<PageResponse<ReviewDto>> {
        requested += sort to page
        if (fail) return Result.failure(ApiException(ApiErrorCode.NETWORK))
        val sorted = when (sort) {
            ReviewSort.LATEST -> all
            ReviewSort.HIGHEST -> all.sortedByDescending { it.rating }
            ReviewSort.LOWEST -> all.sortedBy { it.rating }
        }
        val chunk = sorted.drop(page * 5).take(5)
        return Result.success(PageResponse(chunk, page, 5, all.size.toLong(), last = (page + 1) * 5 >= all.size))
    }
    override suspend fun getReview(productId: Long, reviewId: Long) = Result.failure<ReviewDto>(UnsupportedOperationException())
    override suspend fun createReview(productId: Long, orderItemId: Long, rating: Int, content: String) = Result.success(Unit)
    override suspend fun updateReview(reviewId: Long, rating: Int, content: String) = Result.success(Unit)
    override suspend fun deleteReview(reviewId: Long) = Result.success(Unit)
}

private class DetailCartDao : CartDao {
    private val items = MutableStateFlow(emptyList<CartItemEntity>())
    override fun observeAll(): Flow<List<CartItemEntity>> = items
    override suspend fun getAll() = items.value
    override suspend fun find(productId: Long) = items.value.firstOrNull { it.productId == productId }
    override suspend fun upsert(item: CartItemEntity) { items.value = items.value.filter { it.productId != item.productId } + item }
    override suspend fun delete(productId: Long) { items.value = items.value.filter { it.productId != productId } }
    override suspend fun clear() { items.value = emptyList() }
}

private val EGG_SUMMARY = ReviewSummaryDto(
    pros = "노른자가 진하고 신선해서 계란찜이나 프라이가 잘 돼요",
    cons = "한 번에 개수가 많아 매일 챙겨 먹어야 해요",
    recommendedFor = "아침에 계란을 자주 먹으려는 분",
    analyzedCount = 7,
)

private fun egg(reviewCount: Int, summary: ReviewSummaryDto?, rating: Double? = 4.4) = ProductDetailDto(
    id = 1, name = "한스팜 자연을품은동물복지란20ea x 2", category = "계란", price = 16_990, unit = "20ea x 2",
    rating = if (reviewCount == 0) null else rating, reviewCount = reviewCount, unitPriceLabel = "100g당 817원",
    reviewSummary = summary, reviews = DETAIL_REVIEWS.take(minOf(reviewCount, 5)),
)

/** 상품 하나만 돌려주는 상품 저장소. 상세를 다시 읽을 때마다 [details] 의 다음 값을 준다(요약 생성 대기 확인용). */
private class OneProduct(private vararg val details: ProductDetailDto) : ProductRepository {
    var calls = 0
    override suspend fun getStores() = Result.success(emptyList<com.bigcart.core.network.dto.StoreDto>())
    override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int) =
        Result.success(PageResponse(emptyList<ProductDto>(), 0, 0, 0, true))
    override suspend fun getProduct(productId: Long): Result<ProductDetailDto> =
        Result.success(details[minOf(calls++, details.lastIndex)])
}

@OptIn(ExperimentalCoroutinesApi::class)
class ProductDetailReviewsTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5.copy(screenHeight = 2600), maxPercentDifference = 0.1)

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun vm(products: ProductRepository, reviews: ReviewRepository = DetailReviews()) =
        ProductDetailViewModel(SavedStateHandle(mapOf("productId" to 1L)), products, reviews, CartRepository(DetailCartDao()), StoreSelection())

    private fun shot(name: String, vm: ProductDetailViewModel) =
        paparazzi.snapshot(name) { BigCartTheme { ProductDetailScreen({}, vm) } }

    // ---------- 화면 PNG ----------

    @Test fun summary_ready() = shot("summary_ready", vm(OneProduct(egg(7, EGG_SUMMARY))))
    @Test fun summary_generating() = shot("summary_generating", vm(OneProduct(egg(7, null))))
    @Test fun summary_notEnough() = shot("summary_notEnough", vm(OneProduct(egg(2, null)), DetailReviews(DETAIL_REVIEWS.take(2))))
    @Test fun noReviews() = shot("noReviews", vm(OneProduct(egg(0, null)), DetailReviews(emptyList())))
    @Test fun reviewsError() = shot("reviewsError", vm(OneProduct(egg(7, EGG_SUMMARY)), DetailReviews(fail = true)))

    // ---------- 동작 ----------

    @Test fun summaryStateFollowsServerValues() {
        assertTrue(summaryUi(egg(7, EGG_SUMMARY), gaveUp = false) is SummaryUi.Ready)
        assertEquals(SummaryUi.Generating(7), summaryUi(egg(7, null), gaveUp = false))
        assertEquals(SummaryUi.Unavailable, summaryUi(egg(7, null), gaveUp = true))
        assertEquals(SummaryUi.NotEnough(4), summaryUi(egg(4, null), gaveUp = false))
        assertEquals(SummaryUi.NotEnough(0), summaryUi(egg(0, null), gaveUp = true))
    }

    @Test fun reviewDateKeepsOnlyTheDay() {
        assertEquals("2026.12.04", reviewDate("2026-12-04T12:00:00"))
        assertNull(reviewDate(null))
        assertNull(reviewDate("어제"))
    }

    @Test fun reviewsLoadFromServerAndPage() {
        val reviews = DetailReviews()
        val v = vm(OneProduct(egg(7, EGG_SUMMARY)), reviews)
        assertEquals(5, v.reviews.value.items.size)
        assertEquals(false, v.reviews.value.last)
        v.loadMoreReviews()
        assertEquals(7, v.reviews.value.items.size)
        assertTrue(v.reviews.value.last)
        v.loadMoreReviews() // 마지막 쪽이면 더 읽지 않는다
        assertEquals(listOf(ReviewSort.LATEST to 0, ReviewSort.LATEST to 1), reviews.requested)
    }

    @Test fun changingSortRestartsFromFirstPage() {
        val reviews = DetailReviews()
        val v = vm(OneProduct(egg(7, EGG_SUMMARY)), reviews)
        v.changeSort(ReviewSort.LOWEST)
        assertEquals(ReviewSort.LOWEST to 0, reviews.requested.last())
        assertEquals(3, v.reviews.value.items.first().rating)
    }

    @Test fun reviewErrorKeepsMessage() {
        val v = vm(OneProduct(egg(7, EGG_SUMMARY)), DetailReviews(fail = true))
        assertTrue(v.reviews.value.error != null)
        assertTrue(v.reviews.value.items.isEmpty())
    }
}
