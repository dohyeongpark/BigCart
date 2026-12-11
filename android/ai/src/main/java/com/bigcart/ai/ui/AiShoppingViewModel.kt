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
    /** 사용자 확인 단계: 체크된 후보만 장바구니에 담는다. */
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
)

@HiltViewModel
class AiShoppingViewModel @Inject constructor(
    private val catalogRepository: CatalogRepository,
    private val catalogDao: CatalogDao,
    private val engine: LlmEngine,
) : ViewModel() {

    private val _state = MutableStateFlow(AiShoppingUiState())
    val state: StateFlow<AiShoppingUiState> = _state.asStateFlow()

    private var agent: ShoppingAgent? = null

    init {
        viewModelScope.launch {
            catalogRepository.sync() // 오프라인이면 기존 캐시 사용
            FakeCatalogSeeder.seedIfEmpty(catalogDao) // TODO: 서버 준비 후 제거
            agent = ShoppingAgent(engine, catalogRepository.items())
            _state.update { it.copy(isReady = true) }
        }
    }

    fun send(text: String) {
        val a = agent ?: return
        if (_state.value.isGenerating) return
        _state.update { it.copy(messages = it.messages + ChatMessage(true, text), isGenerating = true) }
        viewModelScope.launch {
            // 추론은 메인 스레드를 막지 않는다.
            val outcome = withContext(Dispatchers.Default) { a.run(text) }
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
                        selectedIds = outcome.candidates.map { it.productId }.toSet(),
                        source = outcome.source,
                        isGenerating = false,
                    )
                }
            }
        }
    }

    /** 기획서 ② 문구: "{매장}에 있는 상품으로 N개를 골랐어요. 1인 기준 일주일 분량이에요." */
    private fun recommendMessage(o: ShoppingAgent.Outcome.Recommended): String {
        val people = o.constraints.people ?: 1
        val days = o.constraints.days
        val period = when (days) { null -> null; 7 -> "일주일"; else -> "${days}일" }
        val head = "${storeName}에 있는 상품으로 ${o.candidates.size}개를 골랐어요."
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
        _state.update { AiShoppingUiState(isReady = it.isReady) }
    }
}
