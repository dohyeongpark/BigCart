package com.bigcart.ai.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bigcart.ai.data.CatalogRepository
import com.bigcart.ai.harness.Candidate
import com.bigcart.ai.harness.LlmEngine
import com.bigcart.ai.harness.RecommendationSource
import com.bigcart.ai.harness.ShoppingAgent
import com.bigcart.core.designsystem.toWon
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

/** 장바구니에 담긴 상품 한 줄. [unitPrice] 는 표시용 단가. */
data class CartLine(val productId: Long, val name: String, val unitPrice: Int, val quantity: Int)

/** 회원의 실제 장바구니(호출하는 쪽이 준다). [amount] 는 서버 견적의 상품 금액이고, 받지 못했으면 null 이라 금액을 비운다. */
data class CartUi(val lines: List<CartLine> = emptyList(), val amount: Int? = null, val updating: Boolean = false) {
    /** 홈 장바구니 바와 같이 수량을 모두 더한 개수. */
    val count: Int get() = lines.sumOf { it.quantity }
    /** 화면에 쓸 금액. 비어 있으면 견적 없이도 0원이다. */
    val amountText: String? get() = (if (lines.isEmpty()) 0 else amount)?.toWon()
}

data class AiShoppingUiState(
    val messages: List<ChatMessage> = emptyList(),
    val candidates: List<Candidate> = emptyList(),
    /** 사용자 확인 단계: 체크한 후보. 기본은 아무것도 체크하지 않는다(설계안 2-1c). */
    val selectedIds: Set<Long> = emptySet(),
    /** 처음 [ShoppingAgent.VISIBLE_COUNT]개 아래를 펼쳤는지(∨/∧ 토글). */
    val expanded: Boolean = false,
    val source: RecommendationSource? = null,
    val isGenerating: Boolean = false,
    /** 답을 기다리는 동안의 안내. 찾은 종류가 정해지면 바뀐다. */
    val progress: String = PROGRESS_SEARCHING,
    val isReady: Boolean = false,
    /** 후보 카드 합계·예산 사용률. A01 출력 검증 결과(카탈로그 가격) 기준이며 주문 금액은 서버 quote 가 정한다. */
    val estimatedTotal: Int = 0,
    val budget: Int? = null,
    val budgetUsagePercent: Int? = null,
    val days: Int? = null,
    val people: Int? = null,
    /** 카탈로그 동기화가 안 돼서(비행기 모드 등) 기기에 저장된 상품으로 추천 중. 피그마 aiShoppingCatalogFallbackScreen. */
    val offlineCatalog: Boolean = false,
    /** 기기에 저장된 카탈로그도 없음(첫 실행 + 오프라인). 추천을 못 하므로 다시 시도 카드를 띄운다. */
    val catalogMissing: Boolean = false,
    /** AI 모델 파일이 없거나 못 불러와서 정해 둔 규칙으로만 답하는 중. 사용자가 알 수 있게 화면에 적는다. */
    val modelMissing: Boolean = false,
    /** 추천 도중 예외가 나면 오류 카드(피그마 aiShoppingErrorScreen)를 보여 준다. */
    val error: String? = null,
    /** 상단 안내 카드 문구. */
    val privacyNotice: String = ShoppingAgent.PRIVACY_NOTICE,
) {
    /** 체크한 후보의 카탈로그 가격 합(표시용 추정치, 출력 검증에서 덮어쓴 값). 주문 금액은 서버 quote 가 정한다. */
    val selectedTotal: Int get() = candidates.filter { it.productId in selectedIds }.sumOf { it.unitPrice * it.quantity }

    /** 예산 대비 남은 금액(카탈로그 가격 기준 추정치). 예산이 없으면 null. */
    val budgetLeft: Int? get() = budget?.let { it - estimatedTotal }

    /** 접어 둔 후보 수(“N개 더 보기”). */
    val hiddenCount: Int get() = (candidates.size - ShoppingAgent.VISIBLE_COUNT).coerceAtLeast(0)

    val visibleCandidates: List<Candidate> get() = if (expanded) candidates else candidates.take(ShoppingAgent.VISIBLE_COUNT)
}

const val PROGRESS_SEARCHING = "매장에서 살 수 있는 상품을 찾고 있어요"

@HiltViewModel
class AiShoppingViewModel @Inject constructor(
    private val catalogRepository: CatalogRepository,
    private val engine: LlmEngine,
) : ViewModel() {

    private val _state = MutableStateFlow(AiShoppingUiState())
    val state: StateFlow<AiShoppingUiState> = _state.asStateFlow()

    private var agent: ShoppingAgent? = null
    private var lastRequest: String? = null

    init {
        // 첫 답이 늦지 않게 화면을 열 때 모델을 불러온다(S23 에서 5~10초).
        prepareModel()
        loadCatalog()
    }

    private fun prepareModel() {
        viewModelScope.launch { engine.prepare(ShoppingAgent.FIRST_PROMPT) }
    }

    /** 서버 카탈로그 동기화 → 기기 캐시로 하네스 준비. 오프라인이면 기존 캐시, 캐시도 없으면 다시 시도 카드. */
    fun loadCatalog() {
        _state.update { it.copy(isReady = false, catalogMissing = false) }
        viewModelScope.launch {
            val sync = catalogRepository.sync()
            val items = catalogRepository.items()
            if (items.isEmpty()) {
                agent = null
                _state.update { it.copy(isReady = false, catalogMissing = true) }
                return@launch
            }
            agent = ShoppingAgent(engine, items).apply {
                onSearched = { labels -> _state.update { it.copy(progress = "${labels.take(3).joinToString(", ")} 중에서 고르고 있어요") } }
            }
            val modelMissing = !engine.isAvailable()
            _state.update { it.copy(isReady = true, catalogMissing = false, modelMissing = modelMissing, offlineCatalog = sync == CatalogRepository.SyncResult.OFFLINE) }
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
            _state.update { it.copy(progress = PROGRESS_SEARCHING) }
            val outcome = runCatching { withContext(Dispatchers.Default) { a.run(text) } }.getOrElse {
                _state.update { s -> s.copy(isGenerating = false, error = "잠시 후 다시 요청해 주세요.") }
                return@launch
            }
            // 첫 요청에서 모델을 불러오다 실패할 수 있어 답할 때마다 다시 본다.
            val modelMissing = !engine.isAvailable()
            _state.update { it.copy(modelMissing = modelMissing) }
            _state.update { s ->
                when (outcome) {
                    is ShoppingAgent.Outcome.Rejected -> s.copy(
                        messages = s.messages + ChatMessage(false, outcome.message),
                        isGenerating = false,
                    )
                    // 말로만 답한 경우. 앞에서 추천한 목록은 그대로 두어 이어서 담을 수 있다.
                    is ShoppingAgent.Outcome.Reply -> s.copy(
                        messages = s.messages + ChatMessage(false, outcome.message),
                        isGenerating = false,
                    )
                    is ShoppingAgent.Outcome.Recommended -> {
                        val replies = outcome.notices.map { ChatMessage(false, it) } + ChatMessage(
                            false,
                            if (outcome.candidates.isEmpty()) emptyReply(outcome) else recommendMessage(outcome),
                        )
                        s.copy(
                            messages = s.messages + replies,
                            estimatedTotal = outcome.estimatedTotal,
                            budget = outcome.constraints.budget,
                            budgetUsagePercent = outcome.budgetUsagePercent,
                            days = outcome.constraints.days,
                            people = outcome.constraints.people,
                            candidates = outcome.candidates,
                            selectedIds = emptySet(),
                            expanded = false,
                            source = outcome.source,
                            isGenerating = false,
                        )
                    }
                }
            }
            // 사용자가 답을 읽는 동안 다음 요청을 준비한다.
            prepareModel()
        }
    }

    private fun emptyReply(o: ShoppingAgent.Outcome.Recommended): String {
        // "김은 매장 상품에 없어요" 안내가 이미 나갔으면 "찾지 못했어요"를 겹쳐 말하지 않는다.
        if (o.notices.isNotEmpty()) return "다른 상품 이름이나 $EXAMPLE_HINT"
        val head = o.emptyMessage ?: ShoppingAgent.MSG_NOT_FOUND
        return if (head == ShoppingAgent.MSG_NO_MORE) "$head. 다른 요청을 말해 주세요." else "$head. $EXAMPLE_HINT"
    }

    /**
     * 피그마 문구: "{매장}에서 판매하는 상품으로 N개를 골랐어요. 1인 기준 일주일 분량이에요."
     * 오프라인(저장된 카탈로그): "기기에 저장된 매장 상품에서 N개를 골랐어요."
     */
    private fun recommendMessage(o: ShoppingAgent.Outcome.Recommended): String {
        o.answer?.let { return it }
        val people = o.constraints.people ?: 1
        val days = o.constraints.days
        val period = when (days) { null -> null; 7 -> "일주일"; else -> "${days}일" }
        val head = if (_state.value.offlineCatalog) "기기에 저장된 매장 상품에서 ${o.candidates.size}개를 골랐어요."
        else "${storeName}에서 판매하는 상품으로 ${o.candidates.size}개를 골랐어요."
        val amount = if (period == null) head else "$head ${people}인 기준 $period 분량이에요."
        // 모델이 쓴 설명(숫자·가격은 걸러진 문장)이 있으면 그것을, 없으면 고른 기준 한 줄("고기·소시지·채소 위주예요").
        // 개수·인원·기간은 모델이 아니라 하네스 값이다.
        o.modelMessage?.let { return "$amount $it" }
        return if (o.basis.size < 2) amount else "$amount ${o.basis.joinToString("·")} 위주예요."
    }

    private companion object {
        const val EXAMPLE_HINT = "'김치찌개 재료', '캠핑 2박3일 10만원'처럼 요리나 상황을 말해 주세요."
    }

    /** 매장 이름은 호출하는 쪽(customer)이 알려 준다. */
    var storeName: String = "매장"

    fun toggle(productId: Long) {
        _state.update { s ->
            s.copy(selectedIds = if (productId in s.selectedIds) s.selectedIds - productId else s.selectedIds + productId)
        }
    }

    fun toggleExpanded() = _state.update { it.copy(expanded = !it.expanded) }

    /** [모두 담기]: 접어 둔 것까지 이번 추천 전부. 담을 목록을 돌려주고 체크를 푼다. */
    fun takeAll(): List<Candidate> = take(_state.value.candidates)

    /** [선택한 것만 담기]: 체크한 후보만. 체크가 없으면 빈 목록. */
    fun takeSelected(): List<Candidate> = _state.value.let { s -> take(s.candidates.filter { it.productId in s.selectedIds }) }

    private fun take(list: List<Candidate>): List<Candidate> {
        if (list.isNotEmpty()) _state.update { it.copy(selectedIds = emptySet()) }
        return list
    }

    fun reset() {
        agent?.resetSession()
        lastRequest = null
        _state.update {
            AiShoppingUiState(
                isReady = it.isReady, offlineCatalog = it.offlineCatalog, catalogMissing = it.catalogMissing,
                privacyNotice = it.privacyNotice, modelMissing = it.modelMissing,
            )
        }
    }
}
