package com.bigcart.customer.ui.product

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcChip
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.IconBox
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.navigation.Route
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ReviewDto
import com.bigcart.core.network.dto.ReviewReportReason
import com.bigcart.core.network.dto.ReviewRule
import com.bigcart.core.network.dto.ReviewSort
import com.bigcart.core.network.dto.ReviewSummaryDto
import com.bigcart.customer.data.cart.CART_FULL_MESSAGE
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.data.repository.ReviewRepository
import com.bigcart.customer.ui.common.orderCountText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 상품 상세 아래 상품평 목록(GET /api/products/{productId}/reviews). 쪽 단위로 더 불러온다. */
data class ReviewListState(
    val items: List<ReviewDto> = emptyList(),
    val sort: ReviewSort = ReviewSort.LATEST,
    val page: Int = -1,
    val last: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
)

/** AI 후기 요약 카드에 보일 상태. 요약 자체는 서버(A02)가 만든 값을 표시만 한다. */
sealed interface SummaryUi {
    data class Ready(val summary: ReviewSummaryDto) : SummaryUi
    /** 후기는 충분한데 서버가 아직 요약을 만드는 중(상품 상세가 null 을 준 경우). 잠시 뒤 다시 조회한다. */
    data class Generating(val reviewCount: Int) : SummaryUi
    /** 여러 번 다시 조회해도 요약이 오지 않았다. */
    data object Unavailable : SummaryUi
    /** 후기가 모자라 서버가 요약을 만들지 않는다. */
    data class NotEnough(val reviewCount: Int) : SummaryUi
}

fun summaryUi(p: ProductDetailDto, gaveUp: Boolean): SummaryUi = when {
    p.reviewSummary != null -> SummaryUi.Ready(p.reviewSummary!!)
    p.reviewCount < ReviewRule.SUMMARY_MIN_REVIEWS -> SummaryUi.NotEnough(p.reviewCount)
    gaveUp -> SummaryUi.Unavailable
    else -> SummaryUi.Generating(p.reviewCount)
}

@HiltViewModel
class ProductDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: ProductRepository,
    private val reviewRepo: ReviewRepository,
    private val cart: CartRepository,
    private val wishlist: com.bigcart.customer.data.Wishlist = com.bigcart.customer.data.Wishlist(),
) : ViewModel() {
    private val route = savedStateHandle.toRoute<Route.ProductDetail>()
    private val productId = route.productId

    /** 쇼퍼가 주문 품목에서 열었다. 찜·장바구니는 고객 기능이라 숨긴다. */
    val forShopper: Boolean = route.shopper

    /** 찜 여부(시안 12-21 WishlistDetail*: 하트가 찜 내역과 이어진다). */
    val liked = wishlist.items.map { list -> list.any { it.productId == productId } }
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, wishlist.contains(productId))

    fun toggleWish(p: ProductDetailDto) {
        wishlist.toggle(com.bigcart.customer.data.WishItem(p.id, p.name, p.category, p.price, p.imageUrl))
    }
    private val _state = MutableStateFlow<UiState<ProductDetailDto>>(UiState.Loading)
    val state = _state.asStateFlow()
    private val _reviews = MutableStateFlow(ReviewListState())
    val reviews = _reviews.asStateFlow()
    /** 요약을 기다리다 포기했는지. */
    private val _summaryGaveUp = MutableStateFlow(false)
    val summaryGaveUp = _summaryGaveUp.asStateFlow()
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)
    private var summaryJob: Job? = null
    private var reviewJob: Job? = null

    init { load() }

    fun load() = viewModelScope.launch {
        _state.value = UiState.Loading
        repo.getProduct(productId)
            .onSuccess {
                _state.value = UiState.Success(it)
                loadReviews(ReviewSort.LATEST, reset = true)
                waitForSummary(it)
            }
            .onFailure { _state.value = UiState.Error(it.message ?: "상품을 불러오지 못했어요.") }
    }

    /**
     * 서버는 저장된 요약이 없으면 null 을 주고 뒤에서 만들기 시작한다(ProductController 설명).
     * 그래서 후기가 충분한데 요약이 없으면 몇 초 간격으로 상품 상세를 다시 읽는다.
     */
    private fun waitForSummary(p: ProductDetailDto) {
        summaryJob?.cancel()
        _summaryGaveUp.value = false
        if (summaryUi(p, false) !is SummaryUi.Generating) return
        summaryJob = viewModelScope.launch {
            repeat(SUMMARY_RETRIES) {
                delay(SUMMARY_RETRY_MS)
                val fresh = repo.getProduct(productId).getOrNull() ?: return@repeat
                _state.value = UiState.Success(fresh)
                if (fresh.reviewSummary != null) return@launch
            }
            _summaryGaveUp.value = true
        }
    }

    fun retrySummary() {
        val p = (state.value as? UiState.Success)?.data ?: return
        waitForSummary(p.copy(reviewSummary = null))
    }

    fun changeSort(sort: ReviewSort) {
        if (sort != _reviews.value.sort) loadReviews(sort, reset = true)
    }

    fun loadMoreReviews() {
        val r = _reviews.value
        if (!r.loading && !r.last) loadReviews(r.sort, reset = false)
    }

    fun retryReviews() = loadReviews(_reviews.value.sort, reset = _reviews.value.items.isEmpty())

    private fun loadReviews(sort: ReviewSort, reset: Boolean) {
        reviewJob?.cancel()
        val page = if (reset) 0 else _reviews.value.page + 1
        _reviews.update { if (reset) ReviewListState(sort = sort, loading = true) else it.copy(loading = true, error = null) }
        reviewJob = viewModelScope.launch {
            reviewRepo.getReviews(productId, sort, page)
                .onSuccess { res ->
                    _reviews.update {
                        it.copy(items = it.items + res.content, page = res.page, last = res.last || res.content.isEmpty(), loading = false)
                    }
                }
                .onFailure { e -> _reviews.update { it.copy(loading = false, error = e.message ?: "상품평을 불러오지 못했어요.") } }
        }
    }

    fun addToCart() = viewModelScope.launch {
        val p = (state.value as? UiState.Success)?.data ?: return@launch
        val added = cart.add(p.id, p.name, p.price, imageUrl = p.imageUrl)
        messages.tryEmit(if (added) "장바구니에 담았어요" else CART_FULL_MESSAGE)
    }

    // ---- 상품평 신고 ----

    private val _report = MutableStateFlow<ReviewReportUi?>(null)
    /** 신고 창의 상태. null 이면 닫혀 있다. */
    val report = _report.asStateFlow()

    fun openReport(review: ReviewDto) { _report.value = ReviewReportUi(review) }

    /** 보내는 중에는 닫지 않는다(결과 문구를 놓치지 않게). */
    fun closeReport() = _report.update { if (it?.sending == true) it else null }

    fun pickReportReason(reason: ReviewReportReason) = _report.update { it?.copy(reason = reason, error = null) }

    fun editReportDetail(text: String) = _report.update { it?.copy(detail = reportDetailInput(text), error = null) }

    fun submitReport() {
        val ui = _report.value ?: return
        val reason = ui.reason ?: return
        if (!ui.canSubmit) return
        _report.value = ui.copy(sending = true, error = null)
        viewModelScope.launch {
            reviewRepo.reportReview(ui.review.id, reason, ui.detailToSend)
                .onSuccess {
                    _report.value = null
                    messages.tryEmit(REPORT_DONE_MESSAGE)
                }
                .onFailure { e ->
                    val code = (e as? ApiException)?.code
                    val closing = reportClosingMessage(code)
                    if (closing == null) {
                        _report.update { it?.copy(sending = false, error = e.message ?: "신고하지 못했어요. 잠시 후 다시 시도해 주세요.") }
                    } else {
                        _report.value = null
                        messages.tryEmit(closing)
                        // 그사이 지워진 글이면 목록에서도 빼도록 다시 읽는다.
                        if (code == ApiErrorCode.NOT_FOUND) loadReviews(_reviews.value.sort, reset = true)
                    }
                }
        }
    }

    private companion object {
        const val SUMMARY_RETRIES = 4
        const val SUMMARY_RETRY_MS = 3_000L
    }
}

/** 기획서 ④ 상품 상세 · AI 후기 요약 · 상품평. 모든 상품에 같은 구성으로 보인다. */
@Composable
fun ProductDetailScreen(onBack: () -> Unit, vm: ProductDetailViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val reviews by vm.reviews.collectAsStateWithLifecycle()
    val gaveUp by vm.summaryGaveUp.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val liked by vm.liked.collectAsStateWithLifecycle()
    val report by vm.report.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.messages.collect { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() } }

    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        when (val d = s) {
            UiState.Loading -> LoadingBox()
            is UiState.Error -> ContentState(BcIcons.warning, "상품을 불러오지 못했어요", d.message, "다시 시도", { vm.load() })
            is UiState.Success -> {
                val p = d.data
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    // 상품 이미지 영역 (복숭아색 배경). 서버 사진이 2장 이상일 때만 넘기기·페이지 점을 보여 준다.
                    Box(Modifier.fillMaxWidth().height(300.dp).background(ProductVisual.art(p.name, p.category).background)) {
                        ProductImagePager(ProductVisual.art(p.name, p.category), productImages(p), Modifier.fillMaxSize())
                        Box(Modifier.statusBarsPadding()) {
                            IconBox(BcIcons.back, "뒤로", onBack)
                        }
                    }
                    Column(Modifier.padding(BcSpace.lg.dp), verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                        Text("${p.storeName ?: "매장"} · ${p.category}", style = BcType.caption11, color = BcColor.Sub)
                        Text(p.name + (p.unit?.let { " ($it)" } ?: ""), style = BcType.title18, color = BcColor.Text)
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                            Text(p.price.toWon(), style = BcType.priceLarge, color = BcColor.Text)
                            p.unitPriceLabel?.let { Text(it, style = BcType.caption11, color = BcColor.Sub, modifier = Modifier.padding(bottom = BcSpace.xs.dp)) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp), verticalAlignment = Alignment.CenterVertically) {
                            RatingText(p.rating, p.reviewCount)
                            orderCountText(p.orderCount)?.let {
                                Text("|", style = BcType.caption12, color = BcColor.Line)
                                Text(it, style = BcType.caption12, color = BcColor.Primary)
                            }
                        }
                        Spacer(Modifier.height(BcSpace.md.dp))
                        ReviewSummaryCard(summaryUi(p, gaveUp), onRetry = vm::retrySummary)
                        Spacer(Modifier.height(BcSpace.lg.dp))
                        ReviewSection(p, reviews, vm::changeSort, vm::loadMoreReviews, vm::retryReviews, vm.forShopper, vm::openReport)
                        // 상품평 쓰기·수정은 받은 품목만 되므로 주문 상세에서 연다(ui/review).
                    }
                    // 아래 버튼 줄이 없으면 마지막 후기가 시스템 내비게이션 바에 가리지 않게 띄운다.
                    if (vm.forShopper) Spacer(Modifier.navigationBarsPadding())
                }
                if (!vm.forShopper) BottomActionBar {
                    Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(48.dp).clip(RoundedCornerShape(BcRadius.button.dp))
                                .border(1.dp, BcColor.Line, RoundedCornerShape(BcRadius.button.dp))
                                .clickable { vm.toggleWish(p) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "찜",
                                tint = if (liked) BcColor.Accent else BcColor.Text,
                            )
                        }
                        BcButton("장바구니 담기", { vm.addToCart() }, Modifier.weight(1f))
                    }
                }
            }
        }
    }
    ReviewReportDialog(report, vm::pickReportReason, vm::editReportDetail, vm::closeReport, vm::submitReport)
}

/** 별점 평균과 후기 수. 후기가 없으면 "아직 후기 없음". */
@Composable
private fun RatingText(rating: Double?, reviewCount: Int) {
    Icon(Icons.Filled.Star, null, tint = if (rating != null) BcColor.Star else BcColor.Neutral, modifier = Modifier.size(12.dp))
    Text(
        if (rating != null && reviewCount > 0) "${"%.1f".format(rating)} ($reviewCount)" else "아직 후기 없음",
        style = BcType.caption12, color = if (rating != null) BcColor.Text else BcColor.Sub,
    )
}

/** AI 후기 3줄 요약 카드 (A02 결과 표시만, 생성은 서버). 요약이 없어도 같은 자리에 상태를 보여 준다. */
@Composable
private fun ReviewSummaryCard(ui: SummaryUi, onRetry: () -> Unit) {
    val shape = RoundedCornerShape(BcRadius.card.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(BcColor.InfoSurface)
            .border(1.dp, BcColor.Primary.copy(alpha = 0.15f), shape)
            .padding(BcSpace.md.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.AutoAwesome, null, tint = BcColor.Primary, modifier = Modifier.size(12.dp))
            Text(" AI 후기 3줄 요약", style = BcType.label12, color = BcColor.Primary, modifier = Modifier.weight(1f))
            val badge = when (ui) {
                is SummaryUi.Ready -> "후기 ${ui.summary.analyzedCount}개 분석"
                is SummaryUi.Generating -> "후기 ${ui.reviewCount}개 분석 중"
                is SummaryUi.NotEnough -> "후기 ${ui.reviewCount}개"
                SummaryUi.Unavailable -> null
            }
            badge?.let {
                Text(
                    it, style = BcType.caption11, color = BcColor.Primary,
                    modifier = Modifier.clip(CircleShape).background(BcColor.Background).padding(horizontal = BcSpace.sm.dp, vertical = BcSpace.xs.dp),
                )
            }
        }
        when (ui) {
            is SummaryUi.Ready -> {
                SummaryLine("제품 특징", ui.summary.features, BcColor.Navy)
                SummaryLine("추천 대상", ui.summary.recommendedFor, BcColor.Primary)
                Text("AI가 상품평을 요약한 내용이에요", style = BcType.caption11, color = BcColor.Sub)
            }
            is SummaryUi.Generating -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                CircularProgressIndicator(Modifier.size(12.dp), color = BcColor.Primary, strokeWidth = 2.dp)
                Text("AI가 상품평을 요약하고 있어요. 잠시 뒤 자동으로 보여 드려요.", style = BcType.caption12, color = BcColor.Text)
            }
            SummaryUi.Unavailable -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("요약을 아직 만들지 못했어요.", style = BcType.caption12, color = BcColor.Text, modifier = Modifier.weight(1f))
                Text(
                    "다시 불러오기", style = BcType.label12, color = BcColor.Primary,
                    modifier = Modifier.clip(CircleShape).clickable(onClick = onRetry).padding(horizontal = BcSpace.sm.dp, vertical = BcSpace.xs.dp),
                )
            }
            is SummaryUi.NotEnough -> Text(
                if (ui.reviewCount == 0) "아직 상품평이 없어요. 상품평이 ${ReviewRule.SUMMARY_MIN_REVIEWS}개 이상 모이면 AI가 3줄로 요약해 드려요."
                else "상품평이 ${ReviewRule.SUMMARY_MIN_REVIEWS}개 이상 모이면 AI가 3줄로 요약해 드려요.",
                style = BcType.caption12, color = BcColor.Text,
            )
        }
    }
}

@Composable
private fun SummaryLine(label: String, text: String, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
        Text(label, style = BcType.label12, color = color)
        Text(text, style = BcType.caption12, color = BcColor.Text)
    }
}

/** 상품평 목록: 제목·정렬 칩·후기 행(신고 메뉴)·더 보기. 서버 목록을 못 읽으면 상품 상세의 최신 후기로 대신 보여 준다. */
@Composable
private fun ReviewSection(
    p: ProductDetailDto,
    r: ReviewListState,
    onSort: (ReviewSort) -> Unit,
    onMore: () -> Unit,
    onRetry: () -> Unit,
    forShopper: Boolean = false,
    onReport: (ReviewDto) -> Unit = {},
) {
    Column(verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
        Text("상품평 ${p.reviewCount}", style = BcType.body15Medium, color = BcColor.Text)
        if (p.reviewCount > 0) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                ReviewSort.entries.forEach { s -> BcChip(s.label, selected = s == r.sort, onClick = { onSort(s) }) }
            }
        }
        val items = r.items.ifEmpty { if (r.error != null) p.reviews else emptyList() }
        items.forEachIndexed { i, review ->
            if (i > 0) HorizontalDivider(color = BcColor.Line)
            ReportableReviewRow({ onReport(review) }) { ReviewRow(review) }
        }
        when {
            r.loading -> Box(Modifier.fillMaxWidth().padding(BcSpace.md.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
            r.error != null -> Row(Modifier.padding(vertical = BcSpace.sm.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("상품평을 불러오지 못했어요.", style = BcType.caption12, color = BcColor.ErrorText, modifier = Modifier.weight(1f))
                BcButton("다시 시도", onRetry, type = BcButtonType.Text)
            }
            items.isEmpty() -> Text(
                if (forShopper) "아직 상품평이 없어요." else "아직 상품평이 없어요. 받은 상품은 주문 상세에서 상품평을 남길 수 있어요.",
                style = BcType.caption12, color = BcColor.Sub, modifier = Modifier.padding(vertical = BcSpace.md.dp),
            )
            !r.last -> BcButton("상품평 더 보기", onMore, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
        }
    }
}

/** 접힌 상품평이 보여 주는 최대 줄 수. 긴 글 하나가 다른 상품평을 밀어내지 않게 한다. */
internal const val REVIEW_COLLAPSED_LINES = 4

/**
 * 시안처럼 "정○○ ★5 · 본문" 한 줄 묶음 + 작성일. 이름은 서버가 가려서 준다.
 * 본문이 [REVIEW_COLLAPSED_LINES]줄을 넘으면 줄이고 "더 보기"를 둔다.
 */
@Composable
internal fun ReviewRow(r: ReviewDto, initiallyExpanded: Boolean = false) {
    var expanded by rememberSaveable(r.id) { mutableStateOf(initiallyExpanded) }
    var overflowed by remember(r.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = BcSpace.sm.dp)) {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(r.authorNickname) }
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = BcColor.Star)) { append(" ★${r.rating}") }
                append(" · ${r.content}")
            },
            style = BcType.caption12, color = BcColor.Text,
            maxLines = if (expanded) Int.MAX_VALUE else REVIEW_COLLAPSED_LINES,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) overflowed = it.hasVisualOverflow },
        )
        if (overflowed || expanded) {
            Text(
                if (expanded) "접기" else "더 보기", style = BcType.label12, color = BcColor.Primary,
                modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) { expanded = !expanded }
                    .padding(vertical = BcSpace.xs.dp),
            )
        }
        reviewDate(r.createdAt)?.let { Text(it, style = BcType.caption11, color = BcColor.Sub) }
    }
}

/** "2026-12-04T12:00:00" → "2026.12.04". 형식이 다르면 표시하지 않는다. */
fun reviewDate(createdAt: String?): String? =
    createdAt?.takeIf { it.length >= 10 && it[4] == '-' && it[7] == '-' }?.substring(0, 10)?.replace('-', '.')

internal val previewLongReview = ReviewDto(
    9, "김○○", 4,
    "양이 많아서 처음엔 걱정했는데 생각보다 금방 먹었어요.\n아침에는 삶아서 먹고 저녁에는 계란말이를 해 먹었어요.\n\n" +
        "노른자가 진하고 비린내가 없어서 아이도 잘 먹어요.\n냉장고 한 칸을 다 차지하니 자리를 먼저 비워 두세요.\n" +
        "다음에도 같은 상품으로 주문할 생각이에요.\n포장도 깨진 것 없이 꼼꼼했어요.",
    "2026-12-20T12:00:00",
)

@Preview(showBackground = true)
@Composable
private fun ReviewRowCollapsedPreview() = BigCartTheme { ReviewRow(previewLongReview) }

@Preview(showBackground = true)
@Composable
private fun ReviewRowExpandedPreview() = BigCartTheme { ReviewRow(previewLongReview, initiallyExpanded = true) }
