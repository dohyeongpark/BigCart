package com.bigcart.ai.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bigcart.ai.data.CatalogDao
import com.bigcart.ai.data.CatalogRepository
import com.bigcart.ai.data.FakeCatalogSeeder
import com.bigcart.ai.harness.Candidate
import com.bigcart.ai.harness.LlmEngine
import com.bigcart.ai.harness.RecommendationSource
import com.bigcart.ai.harness.ShoppingAgent
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class ChatMessage(val fromUser: Boolean, val text: String)

data class AiShoppingUiState(
    val messages: List<ChatMessage> = emptyList(),
    val candidates: List<Candidate> = emptyList(),
    /** 사용자 확인 단계: 상품마다 담기 버튼으로 고른 후보만 장바구니에 담는다. */
    val selectedIds: Set<Long> = emptySet(),
    val source: RecommendationSource? = null,
    val isGenerating: Boolean = false,
    val isReady: Boolean = false,
    /** 후보 카드 합계·예산 사용률. A01 출력 검증 결과(카탈로그 가격) 기준이며 주문 금액은 서버 quote 가 정한다. */
    val estimatedTotal: Int = 0,
    val budget: Int? = null,
    val budgetUsagePercent: Int? = null,
    val days: Int? = null,
    val people: Int? = null,
    /** 카탈로그 동기화가 안 돼서(비행기 모드 등) 기기에 저장된 상품으로 추천 중. 피그마 aiShoppingCatalogFallbackScreen. */
    val offlineCatalog: Boolean = false,
    /** 추천 도중 예외가 나면 오류 카드(피그마 aiShoppingErrorScreen)를 보여 준다. */
    val error: String? = null,
    /** 상단 안내 카드 문구. 엔진이 기기 밖(GMS)으로 보내면 클라우드용 문구. */
    val privacyNotice: String = ShoppingAgent.PRIVACY_NOTICE,
) {
    /** 담은 후보의 카탈로그 가격 합(표시용 추정치, 출력 검증에서 덮어쓴 값). 주문 금액은 서버 quote 가 정한다. */
    val selectedTotal: Int get() = candidates.filter { it.productId in selectedIds }.sumOf { it.unitPrice * it.quantity }

    /** 예산 대비 남은 금액(카탈로그 가격 기준 추정치). 예산이 없으면 null. */
    val budgetLeft: Int? get() = budget?.let { it - estimatedTotal }
}

@HiltViewModel
class AiShoppingViewModel @Inject constructor(
    private val catalogRepository: CatalogRepository,
    private val catalogDao: CatalogDao,
    private val engine: LlmEngine,
) : ViewModel() {

    private val _state = MutableStateFlow(
        AiShoppingUiState(
            privacyNotice = if (engine.runsOnDevice) ShoppingAgent.PRIVACY_NOTICE else ShoppingAgent.PRIVACY_NOTICE_CLOUD,
        ),
    )
    val state: StateFlow<AiShoppingUiState> = _state.asStateFlow()

    private var agent: ShoppingAgent? = null
    private var lastRequest: String? = null

    init {
        viewModelScope.launch {
            val sync = catalogRepository.sync() // 오프라인이면 기존 캐시 사용
            FakeCatalogSeeder.seedIfEmpty(catalogDao) // TODO: 서버 준비 후 제거
            agent = ShoppingAgent(engine, catalogRepository.items())
            _state.update { it.copy(isReady = true, offlineCatalog = sync == CatalogRepository.SyncResult.OFFLINE) }
        }
    }

    fun send(text: String) {
        val a = agent ?: return
        if (_state.value.isGenerating) return
        lastRequest = text
        _state.update { it.copy(messages = it.messages + ChatMessage(true, text), isGenerating = true, error = null) }
        run(a, text)
    }

    /** 오류 카드의 "다시 시도": 같은 요청을 말풍선 추가 없이 다시 돌린다. */
    fun retry() {
        val a = agent ?: return
        val text = lastRequest ?: return
        if (_state.value.isGenerating) return
        _state.update { it.copy(isGenerating = true, error = null) }
        run(a, text)
    }

    private fun run(a: ShoppingAgent, text: String) {
        viewModelScope.launch {
            // 추론은 메인 스레드를 막지 않는다.
            val outcome = runCatching { withContext(Dispatchers.Default) { a.run(text) } }.getOrElse {
                _state.update { s -> s.copy(isGenerating = false, error = "잠시 후 다시 요청해 주세요.") }
                return@launch
            }
            _state.update { s ->
                when (outcome) {
                    is ShoppingAgent.Outcome.Rejected -> s.copy(
                        messages = s.messages + ChatMessage(false, outcome.message),
                        isGenerating = false,
                    )
                    is ShoppingAgent.Outcome.Recommended -> s.copy(
                        messages = s.messages + ChatMessage(
                            false,
                            if (outcome.candidates.isEmpty()) "조건에 맞는 상품을 찾지 못했어요. 조건을 바꿔 다시 말해 주세요."
                            else recommendMessage(outcome),
                        ),
                        estimatedTotal = outcome.estimatedTotal,
                        budget = outcome.constraints.budget,
                        budgetUsagePercent = outcome.budgetUsagePercent,
                        days = outcome.constraints.days,
                        people = outcome.constraints.people,
                        candidates = outcome.candidates,
                        // 처음에는 아무것도 담지 않는다. 상품마다 담기 버튼으로 고른다(피그마 aiCartState01~15).
                        selectedIds = emptySet(),
                        source = outcome.source,
                        isGenerating = false,
                    )
                }
            }
        }
    }

    /**
     * 피그마 문구: "{매장}에서 판매하는 상품으로 N개를 골랐어요. 1인 기준 일주일 분량이에요."
     * 오프라인(저장된 카탈로그): "기기에 저장된 매장 상품에서 N개를 골랐어요."
     */
    private fun recommendMessage(o: ShoppingAgent.Outcome.Recommended): String {
        val people = o.constraints.people ?: 1
        val days = o.constraints.days
        val period = when (days) { null -> null; 7 -> "일주일"; else -> "${days}일" }
        val head = if (_state.value.offlineCatalog) "기기에 저장된 매장 상품에서 ${o.candidates.size}개를 골랐어요."
        else "${storeName}에서 판매하는 상품으로 ${o.candidates.size}개를 골랐어요."
        return if (period == null) head else "$head ${people}인 기준 $period 분량이에요."
    }

    /** 매장 이름은 호출하는 쪽(customer)이 알려 준다. */
    var storeName: String = "매장"

    fun toggle(productId: Long) {
        _state.update { s ->
            s.copy(selectedIds = if (productId in s.selectedIds) s.selectedIds - productId else s.selectedIds + productId)
        }
    }

    fun selectedCandidates(): List<Candidate> = _state.value.let { s -> s.candidates.filter { it.productId in s.selectedIds } }

    fun reset() {
        agent?.resetSession()
        lastRequest = null
        _state.update { AiShoppingUiState(isReady = it.isReady, offlineCatalog = it.offlineCatalog, privacyNotice = it.privacyNotice) }
    }
}
