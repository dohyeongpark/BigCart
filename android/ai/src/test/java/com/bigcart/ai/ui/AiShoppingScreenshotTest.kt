package com.bigcart.ai.ui

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.bigcart.ai.data.CatalogDao
import com.bigcart.ai.data.CatalogEntity
import com.bigcart.ai.data.CatalogMetaEntity
import com.bigcart.ai.data.CatalogRepository
import com.bigcart.ai.harness.LlmEngine
import com.bigcart.ai.harness.NoModelEngine
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.network.api.CatalogApi
import com.bigcart.core.network.dto.CatalogResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import retrofit2.Response
import java.io.IOException
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody

/**
 * AI 장보기 화면 PNG(피그마 비교용). 기능 코드는 건드리지 않고 ViewModel 을 가짜 의존성으로 직접 만든다.
 * - 카탈로그 API 는 비행기 모드처럼 실패 → 시드 데이터로 규칙 기반 추천(모델 파일 없음).
 * 실행: ./gradlew :ai:recordPaparazziDebug → ai/src/test/snapshots/images
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AiShoppingScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private class OfflineApi : CatalogApi {
        override suspend fun getCatalog(version: Long?): Response<CatalogResponse> = throw IOException("offline")
    }

    /** 온라인 · 카탈로그 최신(304). */
    private class NotModifiedApi : CatalogApi {
        override suspend fun getCatalog(version: Long?): Response<CatalogResponse> = Response.error(
            "".toResponseBody(),
            okhttp3.Response.Builder().code(304).message("Not Modified").protocol(Protocol.HTTP_1_1)
                .request(Request.Builder().url("http://localhost/").build()).build(),
        )
    }

    private class HangingApi : CatalogApi {
        override suspend fun getCatalog(version: Long?): Response<CatalogResponse> = awaitCancellation()
    }

    private class MemCatalogDao : CatalogDao {
        private var items = emptyList<CatalogEntity>()
        override suspend fun getAll() = items
        override suspend fun currentVersion(): Long? = null
        override suspend fun clear() { items = emptyList() }
        override suspend fun insertAll(items: List<CatalogEntity>) { this.items = this.items + items }
        override suspend fun upsertMeta(meta: CatalogMetaEntity) = Unit
    }

    /** 생성 중 상태 확인용: 응답이 오지 않는 모델. */
    private object HangingEngine : LlmEngine {
        override suspend fun isAvailable() = true
        override suspend fun generate(prompt: String): String = awaitCancellation()
    }

    private fun vm(api: CatalogApi = NotModifiedApi(), engine: LlmEngine = NoModelEngine): AiShoppingViewModel {
        val dao = MemCatalogDao()
        return AiShoppingViewModel(CatalogRepository(api, dao), dao, engine).also { it.storeName = "코스트코 대구점" }
    }

    private fun waitUntil(what: String, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!cond()) {
            check(System.currentTimeMillis() < end) { "시간 초과: $what" }
            Thread.sleep(20)
        }
    }

    private fun ready(v: AiShoppingViewModel) = v.also { waitUntil("카탈로그 준비") { it.state.value.isReady } }

    private fun shot(name: String, v: AiShoppingViewModel) = paparazzi.snapshot(name) {
        BigCartTheme { AiShoppingScreen(onCandidateAdded = {}, onCandidateRemoved = {}, onGoCart = {}, onBack = null, storeName = "코스트코 대구점", viewModel = v) }
    }

    /** 시각 문구를 고정해 그린다(피그마 "오늘 오전 10:02"). */
    private fun shotState(name: String, state: AiShoppingUiState, expanded: Boolean = false) = paparazzi.snapshot(name) {
        BigCartTheme {
            AiShoppingContent(
                state = state, input = "", onInput = {}, onSend = {}, onToggle = {}, onGoCart = {}, onRetry = {}, onReset = {},
                onBack = {}, timeLabel = "오늘 오전 10:02", initialCartExpanded = expanded,
            )
        }
    }

    private fun recommended(request: String = "1인 일주일 장보기 5만원으로 해줘", api: CatalogApi = NotModifiedApi()) =
        ready(vm(api = api)).also { v ->
            v.send(request)
            waitUntil("응답") { !v.state.value.isGenerating }
        }

    /** 첫 화면(인사 + 예시 칩). */
    @Test fun ai_default() = shot("ai_default", ready(vm()))

    /** 카탈로그 동기화 중(입력 비활성). */
    @Test fun ai_preparing() = shot("ai_preparing", vm(api = HangingApi()))

    /** 추천 생성 중. */
    @Test fun ai_loading() {
        val v = ready(vm(engine = HangingEngine))
        v.send("일주일 장보기 10만원 1인")
        shot("ai_loading", v)
    }

    /** 장보기와 무관한 요청 거절(입력 가드). */
    @Test fun ai_rejected() {
        val v = ready(vm())
        v.send("파이썬 코드 짜줘")
        waitUntil("응답") { !v.state.value.isGenerating }
        shot("ai_rejected", v)
    }

    /** 추천 결과(규칙 기반) 있음. */
    @Test fun ai_result() {
        val v = ready(vm())
        v.send("1인 일주일 장보기 10만원으로 해줘")
        waitUntil("응답") { !v.state.value.isGenerating }
        shot("ai_result", v)
    }

    /** 피그마 aiCartState: 후보 2개를 담은 상태(담기 버튼 초록 체크 + 장바구니 바 금액). */
    @Test fun ai_cartState() {
        val v = recommended()
        v.state.value.candidates.take(2).forEach { v.toggle(it.productId) }
        shotState("ai_cartState", v.state.value)
    }

    /** 피그마 aiCartOverlay / aiShoppingCartExpandedExample: 장바구니 바를 펼친 상태. */
    @Test fun ai_cartExpanded() {
        val v = recommended()
        v.state.value.candidates.take(3).forEach { v.toggle(it.productId) }
        shotState("ai_cartExpanded", v.state.value, expanded = true)
    }

    /** 피그마 aiShoppingCatalogFallbackScreen: 카탈로그 동기화 실패(비행기 모드) → 저장된 상품으로 추천. */
    @Test fun ai_catalogFallback() = shotState("ai_catalogFallback", recommended(api = OfflineApi()).state.value)

    /** 피그마 aiShoppingLoadingScreen. */
    @Test fun ai_loadingFigma() = shotState(
        "ai_loadingFigma",
        AiShoppingUiState(messages = listOf(ChatMessage(true, "1인 일주일 장보기 5만원으로 해줘")), isGenerating = true, isReady = true),
    )

    /** 피그마 aiShoppingErrorScreen. */
    @Test fun ai_error() = shotState(
        "ai_error",
        AiShoppingUiState(messages = listOf(ChatMessage(true, "1인 일주일 장보기 5만원으로 해줘")), isReady = true, error = "잠시 후 다시 요청해 주세요."),
    )
}
