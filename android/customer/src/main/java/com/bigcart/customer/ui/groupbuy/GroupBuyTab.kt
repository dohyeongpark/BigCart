package com.bigcart.customer.ui.groupbuy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcFilledField
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcSubTabs
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.CartIconButton
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.ErrorBox
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.designsystem.ProductCardList
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.fcm.FcmEventBus
import com.bigcart.core.network.dto.SplitRoomStatus
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.fake.FakeGroupBuyData
import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.data.groupbuy.MAX_SPLIT_PRODUCTS
import com.bigcart.customer.data.groupbuy.SplitProduct
import com.bigcart.customer.data.groupbuy.SplitQuote
import com.bigcart.customer.data.groupbuy.SplitRoom
import com.bigcart.customer.data.groupbuy.SplitRoomItem
import com.bigcart.customer.data.groupbuy.SplitStore
import com.bigcart.customer.ui.auth.userMessage
import com.bigcart.customer.ui.common.orderCountText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/*
 * 하단 탭 "소분 구매"(피그마 docs/figma/update, 2026-12-22).
 * 하단 탭이 계속 보이도록 탭 안에서 화면을 바꿔 보여 준다.
 *  - 방 만들기: 방 목록 → 방 만들기(→ 매장 선택 / 상품 추가) → 완료
 *  - 참여: 방 상세 → 수량 선택 → (장바구니·소액 주문서) → 참여 완료 → 내가 참여한 방
 *  - 방 관리: 내 방 상세 → 내 수량 수정(확인 창) / 방장은 방 삭제(확인 창)
 * 금액(소분 단가·상품 금액·배달비·합계)은 서버가 준 값만 표시한다.
 * 다른 사람의 참여는 화면을 열 때와 알림이 왔을 때 다시 불러와 보여 준다.
 */

/** 탭 안의 화면. 주석은 시안 PNG 이름. */
sealed interface GroupBuyPage {
    /** 01_소분구매_방목록 */
    data object List : GroupBuyPage
    /** 02_방만들기_매장선택. 방 만들기의 [매장 변경] 에서만 연다. */
    data object StoreSelect : GroupBuyPage
    /** 03_방만들기_상품선택전 / 05_방만들기_상품2종 */
    data object Create : GroupBuyPage
    /** 04_방만들기_상품고르기 */
    data object Pick : GroupBuyPage
    /** 방개설완료_코스트코_상품1종 */
    data class Published(val room: SplitRoom) : GroupBuyPage
    /** 06_방상세_라면. 내 방이면 01_방장_방상세 / 04_참여자_방상세. */
    data class Detail(val roomId: Long) : GroupBuyPage
    /** 07_수량선택_라면. [fromCart] 면 장바구니 [수량 변경] 에서 연 것. */
    data class Quantity(val roomId: Long, val fromCart: Boolean = false) : GroupBuyPage
    /** 03_참여완료(소액 주문서 결제 뒤) */
    data class Joined(val roomId: Long) : GroupBuyPage
    /** 05_내수량수정. 이미 참여한 방만. */
    data class EditQuantity(val roomId: Long) : GroupBuyPage
}

/** 방 관리 확인 창: 07_수정확인 / 나가기(시안에 없어 더함) / 02_방장_방삭제_확인. */
enum class GroupBuyConfirm { EditQuantity, Leave, DeleteRoom }

/** 방 만들기 입력값. */
data class CreateForm(
    val title: String = "",
    val store: SplitStore? = null,
    val products: kotlin.collections.List<SplitProduct> = emptyList(),
) {
    val canCreate: Boolean get() = store != null && products.isNotEmpty()
    val canAddProduct: Boolean get() = products.size < MAX_SPLIT_PRODUCTS
}

data class GroupBuyUiState(
    val page: GroupBuyPage = GroupBuyPage.List,
    /** 방 목록에서 내 방(방장이거나 참여한 방)만 본다. */
    val mineOnly: Boolean = false,
    /** 방 목록을 아직 한 번도 못 받았다. */
    val roomsLoading: Boolean = false,
    val roomsError: String? = null,
    val stores: kotlin.collections.List<SplitStore> = emptyList(),
    val form: CreateForm = CreateForm(),
    /** 상품 추가의 검색 칸에 적은 글자. 돋보기를 눌러야 [searched] 가 되어 목록이 걸러진다. */
    val query: String = "",
    val searched: String = "",
    val storesError: String? = null,
    /** 나눌 수 있는 상품 전체. */
    val products: kotlin.collections.List<SplitProduct> = emptyList(),
    val productsLoading: Boolean = false,
    val productsError: String? = null,
    /** 수량 선택·내 수량 수정에서 고른 개수(상품 id → 1부터). 고르지 않은 상품은 없다. */
    val quantities: Map<Long, Int> = emptyMap(),
    val quote: SplitQuote? = null,
    val confirm: GroupBuyConfirm? = null,
    val busy: Boolean = false,
) {
    /** 상품 고르기 목록: 이미 담은 상품을 빼고 검색어로 거른 것. */
    val candidates: kotlin.collections.List<SplitProduct>
        get() = products.filter { p -> form.products.none { it.id == p.id } && p.fullName.contains(searched, ignoreCase = true) }
    /** 고른 수량의 금액을 서버에서 받았다. 받기 전에는 담거나 바꿀 수 없다. */
    val quoted: Boolean get() = quantities.isNotEmpty() && quote?.quantities == quantities
}

@HiltViewModel
class GroupBuyViewModel @Inject constructor(
    private val repo: GroupBuyRepository,
    private val storeSelection: StoreSelection,
    cart: CartRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(GroupBuyUiState(roomsLoading = true))
    val state = _state.asStateFlow()
    val rooms = repo.rooms.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    /** 오른쪽 위 장바구니 배지. 홈·카테고리·마이 탭과 같은 장바구니 저장소를 봐서 어느 탭에서나 숫자가 같다. */
    val cartCount = cart.items.map { list -> list.sumOf { it.quantity } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    init {
        loadStores()
        // 방이 다 찼거나 쇼퍼가 진행하면 푸시가 온다.
        viewModelScope.launch { FcmEventBus.events.collect { refreshRooms() } }
    }

    private var roomsJob: Job? = null

    /** 방 목록을 다시 받는다. 이미 보여 준 목록이 있으면 실패해도 그대로 둔다. */
    fun refreshRooms() {
        roomsJob?.cancel()
        roomsJob = viewModelScope.launch {
            val error = repo.refresh().exceptionOrNull()
            _state.update { it.copy(roomsLoading = false, roomsError = error?.userMessage()) }
        }
    }

    fun retryRooms() {
        _state.update { it.copy(roomsLoading = true, roomsError = null) }
        refreshRooms()
    }

    fun showMine(mineOnly: Boolean) = _state.update { it.copy(mineOnly = mineOnly) }

    /** 방에 대한 요청이 거절되면 그사이 방이 바뀐 것일 수 있어(다 참, 삭제됨) 이유를 알리고 다시 불러온다. */
    private fun roomFailed(e: Throwable) {
        messages.tryEmit(e.userMessage())
        refreshRooms()
    }

    fun loadStores() {
        _state.update { it.copy(storesError = null) }
        viewModelScope.launch {
            repo.stores()
                .onSuccess { list ->
                    // 매장을 받기 전에 방 만들기를 열었으면 이제 기본 매장을 채운다.
                    _state.update { it.copy(stores = list, form = it.form.copy(store = it.form.store ?: defaultStore(list))) }
                }
                .onFailure { e -> _state.update { it.copy(storesError = e.userMessage()) } }
        }
    }

    private fun go(page: GroupBuyPage) = _state.update { it.copy(page = page) }

    // ---- 방 만들기 ----
    /** [＋]: 홈에서 고른 매장으로 바로 방 만들기를 연다. */
    fun startCreate() {
        _state.update { it.copy(page = GroupBuyPage.Create, form = CreateForm(store = defaultStore(it.stores))) }
        if (_state.value.stores.isEmpty()) loadStores()
    }

    private fun defaultStore(stores: kotlin.collections.List<SplitStore>) =
        stores.firstOrNull { it.id == storeSelection.storeId.value } ?: stores.firstOrNull()

    fun changeStore() = go(GroupBuyPage.StoreSelect)

    fun selectStore(store: SplitStore) = _state.update { it.copy(page = GroupBuyPage.Create, form = it.form.copy(store = store)) }

    fun setTitle(t: String) = _state.update { it.copy(form = it.form.copy(title = t.take(MAX_TITLE))) }

    /** 상품 고르기를 열고, 상품을 아직 받지 않았으면 받는다(실패 화면의 [다시 시도]도 이것을 부른다). */
    fun openPick() {
        _state.update { it.copy(page = GroupBuyPage.Pick, query = "", searched = "") }
        if (_state.value.products.isNotEmpty()) return
        _state.update { it.copy(productsLoading = true, productsError = null) }
        viewModelScope.launch {
            val result = repo.products()
            _state.update { it.copy(productsLoading = false, products = result.getOrDefault(emptyList()), productsError = result.exceptionOrNull()?.userMessage()) }
        }
    }

    /** 검색어 입력. 칸을 모두 지우면 바로 전체 목록으로 돌아간다. */
    fun setQuery(q: String) = _state.update { it.copy(query = q, searched = if (q.isBlank()) "" else it.searched) }

    /** 돋보기 또는 키보드의 검색. */
    fun search() = _state.update { it.copy(searched = it.query.trim()) }

    /** 상품을 담고 방 만들기로 돌아간다. */
    fun pickProduct(product: SplitProduct) = _state.update {
        val products = if (it.form.canAddProduct) (it.form.products + product).distinctBy { p -> p.id } else it.form.products
        it.copy(page = GroupBuyPage.Create, form = it.form.copy(products = products))
    }

    fun removeProduct(product: SplitProduct) = _state.update { it.copy(form = it.form.copy(products = it.form.products - product)) }

    fun create() {
        val f = _state.value.form
        val store = f.store ?: return
        if (f.products.isEmpty() || _state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            repo.createRoom(f.title.trim(), store, f.products)
                .onSuccess { room -> go(GroupBuyPage.Published(room)) }
                .onFailure { e -> messages.tryEmit(e.userMessage()) }
            _state.update { it.copy(busy = false) }
        }
    }

    // ---- 방 상세 · 수량 ----
    fun openRoom(id: Long) {
        go(GroupBuyPage.Detail(id))
        refreshRooms()
    }

    /** [수량 고르기] 또는 장바구니 [수량 변경]. 장바구니에 같은 방이 담겨 있으면 그 수량부터, 상품이 하나뿐인 방은 1개부터. */
    fun openQuantity(roomId: Long, fromCart: Boolean = false) {
        val cart = repo.smallCart.value
        val only = repo.rooms.value.firstOrNull { it.id == roomId }?.items?.singleOrNull()
        val start = when {
            cart?.room?.id == roomId -> cart.quote.quantities
            only != null -> mapOf(only.product.id to 1)
            else -> emptyMap()
        }
        _state.update { it.copy(page = GroupBuyPage.Quantity(roomId, fromCart), quantities = start, quote = null) }
        requote(roomId, start)
    }

    /** 0 이면 그 상품은 사지 않는다. */
    fun setQuantity(productId: Long, q: Int) {
        val roomId = when (val page = _state.value.page) {
            is GroupBuyPage.Quantity -> page.roomId
            is GroupBuyPage.EditQuantity -> page.roomId
            else -> return
        }
        val quantities = _state.value.quantities.let { if (q > 0) it + (productId to q) else it - productId }
        // 모두 0 이면 물어볼 금액이 없다.
        _state.update { it.copy(quantities = quantities, quote = it.quote.takeIf { quantities.isNotEmpty() }) }
        requote(roomId, quantities)
    }

    private fun requote(roomId: Long, quantities: Map<Long, Int>) {
        if (quantities.isEmpty()) return
        viewModelScope.launch {
            repo.quote(roomId, quantities)
                .onSuccess { quote -> _state.update { if (it.quantities == quantities) it.copy(quote = quote) else it } }
                .onFailure(::roomFailed)
        }
    }

    /** [소액 구매에 담기]: 담고 장바구니(소액 구매 탭)를 연다. 탭은 방 상세로 돌려 둔다. */
    fun putSmallCart(onDone: () -> Unit) {
        val page = _state.value.page as? GroupBuyPage.Quantity ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            repo.putSmallCart(page.roomId, _state.value.quantities)
                .onSuccess {
                    go(GroupBuyPage.Detail(page.roomId))
                    onDone()
                }
                .onFailure(::roomFailed)
            _state.update { it.copy(busy = false) }
        }
    }

    // ---- 방 관리(내 방) ----

    /** 소액 주문서 결제 뒤 참여 완료를 연다. */
    fun showJoined(roomId: Long) = go(GroupBuyPage.Joined(roomId))

    /**
     * [내 수량 수정]. 지금 내 수량부터 시작하고, 확인하기 전에는 바뀌지 않는다.
     * 아직 참여하지 않은 방장의 [내 수량 고르기] 는 배송지와 결제가 필요해 다른 참여자와 같은 수량 선택을 연다.
     */
    fun openEditQuantity(room: SplitRoom) {
        if (!room.isJoined) return openQuantity(room.id)
        _state.update { it.copy(page = GroupBuyPage.EditQuantity(room.id), quantities = room.myQuantities, quote = null) }
        requote(room.id, room.myQuantities)
    }

    fun ask(confirm: GroupBuyConfirm?) = _state.update { it.copy(confirm = confirm) }

    /** 확인 창의 [수정하기] / [나가기] / [삭제하기]. */
    fun confirmed() {
        val s = _state.value
        val confirm = s.confirm ?: return
        if (s.busy) return
        val roomId = (s.page as? GroupBuyPage.EditQuantity)?.roomId ?: (s.page as? GroupBuyPage.Detail)?.roomId ?: return
        _state.update { it.copy(confirm = null, busy = true) }
        viewModelScope.launch {
            when (confirm) {
                GroupBuyConfirm.EditQuantity -> repo.changeMyQuantity(roomId, s.quantities).onSuccess { go(GroupBuyPage.Detail(roomId)) }
                GroupBuyConfirm.Leave -> repo.leave(roomId).onSuccess { messages.tryEmit("방에서 나왔어요. 결제한 금액은 모두 환불돼요.") }
                GroupBuyConfirm.DeleteRoom -> repo.deleteRoom(roomId).onSuccess { go(GroupBuyPage.List) }
            }.onFailure(::roomFailed)
            _state.update { it.copy(busy = false) }
        }
    }

    fun showList() {
        go(GroupBuyPage.List)
        refreshRooms()
    }

    /** 뒤로 가기. 탭 첫 화면(방 목록)이면 false. */
    fun back(): Boolean {
        when (val p = _state.value.page) {
            GroupBuyPage.List -> return false
            GroupBuyPage.StoreSelect -> go(GroupBuyPage.Create)
            GroupBuyPage.Create -> go(GroupBuyPage.List)
            GroupBuyPage.Pick -> go(GroupBuyPage.Create)
            is GroupBuyPage.Published, is GroupBuyPage.Detail, is GroupBuyPage.Joined -> showList()
            is GroupBuyPage.EditQuantity -> go(GroupBuyPage.Detail(p.roomId))
            is GroupBuyPage.Quantity -> go(if (p.fromCart) GroupBuyPage.List else GroupBuyPage.Detail(p.roomId))
        }
        return true
    }

    private companion object { const val MAX_TITLE = 30 }
}

/**
 * 하단 탭 "소분 구매".
 * @param onSmallCart 수량 선택의 [소액 구매에 담기] 뒤 장바구니(소액 구매 탭)를 연다.
 * @param onCart 오른쪽 위 장바구니 아이콘. 다른 탭과 같은 장바구니를 연다.
 * @param onSplitOrder 접수된 내 방의 [배달 과정 보기].
 * @param onExit 방 목록에서 뒤로 가기(홈 탭으로).
 * @param joinedRoomId 소액 주문서에서 결제한 방(참여 완료). 열고 나면 [onJoinedConsumed].
 * @param requestedRoomId 장바구니 [수량 변경] 처럼 밖에서 바로 열 방(수량 선택). 열고 나면 [onRoomConsumed].
 */
@Composable
fun GroupBuyTab(
    onSmallCart: () -> Unit,
    onCart: () -> Unit,
    onExit: () -> Unit = {},
    requestedRoomId: Long? = null,
    onRoomConsumed: () -> Unit = {},
    joinedRoomId: Long? = null,
    onJoinedConsumed: () -> Unit = {},
    onSplitOrder: (Long) -> Unit = {},
    vm: GroupBuyViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val cartCount by vm.cartCount.collectAsStateWithLifecycle()
    val rooms by vm.rooms.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.messages.collect { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshRooms() } // 탭에 다시 들어와도 재조회
    LaunchedEffect(requestedRoomId) {
        if (requestedRoomId != null) {
            vm.openQuantity(requestedRoomId, fromCart = true)
            onRoomConsumed()
        }
    }
    LaunchedEffect(joinedRoomId) {
        if (joinedRoomId != null) {
            vm.showJoined(joinedRoomId)
            onJoinedConsumed()
        }
    }
    BackHandler(enabled = s.page != GroupBuyPage.List) { vm.back() }
    GroupBuyContent(
        s, rooms,
        GroupBuyActions(
            onBack = { if (!vm.back()) onExit() },
            onRoom = vm::openRoom,
            onMineOnly = vm::showMine,
            onRetryRooms = vm::retryRooms,
            onCreate = vm::startCreate,
            onSelectStore = vm::selectStore,
            onChangeStore = vm::changeStore,
            onTitle = vm::setTitle,
            onRetryStores = vm::loadStores,
            onOpenPick = vm::openPick,
            onQuery = vm::setQuery,
            onSearch = vm::search,
            onPickProduct = vm::pickProduct,
            onRemoveProduct = vm::removeProduct,
            onCreateRoom = vm::create,
            onShowList = vm::showList,
            onPickQuantity = { vm.openQuantity(it) },
            onQuantity = vm::setQuantity,
            onEditQuantity = vm::openEditQuantity,
            onAsk = vm::ask,
            onConfirmed = vm::confirmed,
            onPutSmallCart = { vm.putSmallCart(onSmallCart) },
            onSplitOrder = onSplitOrder,
            onCart = onCart,
        ),
        cartCount = cartCount,
    )
}

/** 화면 버튼 묶음(미리보기에서는 비워 둔다). */
data class GroupBuyActions(
    val onBack: () -> Unit = {},
    val onRoom: (Long) -> Unit = {},
    val onMineOnly: (Boolean) -> Unit = {},
    val onRetryRooms: () -> Unit = {},
    val onCreate: () -> Unit = {},
    val onSelectStore: (SplitStore) -> Unit = {},
    val onChangeStore: () -> Unit = {},
    val onTitle: (String) -> Unit = {},
    val onRetryStores: () -> Unit = {},
    val onOpenPick: () -> Unit = {},
    val onQuery: (String) -> Unit = {},
    val onSearch: () -> Unit = {},
    val onPickProduct: (SplitProduct) -> Unit = {},
    val onRemoveProduct: (SplitProduct) -> Unit = {},
    val onCreateRoom: () -> Unit = {},
    val onShowList: () -> Unit = {},
    val onPickQuantity: (Long) -> Unit = {},
    val onQuantity: (productId: Long, quantity: Int) -> Unit = { _, _ -> },
    val onPutSmallCart: () -> Unit = {},
    val onEditQuantity: (SplitRoom) -> Unit = {},
    val onAsk: (GroupBuyConfirm?) -> Unit = {},
    val onConfirmed: () -> Unit = {},
    val onSplitOrder: (Long) -> Unit = {},
    val onCart: () -> Unit = {},
)

@Composable
fun GroupBuyContent(s: GroupBuyUiState, rooms: List<SplitRoom>, a: GroupBuyActions, cartCount: Int = 0) {
    val page = s.page
    val title = when (page) {
        GroupBuyPage.List -> "소분 구매"
        GroupBuyPage.StoreSelect -> "매장 선택"
        GroupBuyPage.Create -> "방 만들기"
        GroupBuyPage.Pick -> "상품 고르기"
        is GroupBuyPage.Published -> "방 만들기 완료"
        is GroupBuyPage.Detail -> "방 상세"
        is GroupBuyPage.Quantity -> "소분 수량 선택"
        is GroupBuyPage.Joined -> "참여 완료"
        is GroupBuyPage.EditQuantity -> "내 수량 수정"
    }
    val roomId = when (page) {
        is GroupBuyPage.Detail -> page.roomId
        is GroupBuyPage.Quantity -> page.roomId
        is GroupBuyPage.Joined -> page.roomId
        is GroupBuyPage.EditQuantity -> page.roomId
        else -> null
    }
    val room = roomId?.let { id -> rooms.firstOrNull { it.id == id } }
    Box(Modifier.fillMaxSize().background(BcColor.Background)) {
        Column(Modifier.fillMaxSize()) {
            DetailTopAppBar(title, a.onBack, actions = { CartIconButton(cartCount, a.onCart) }, titleColor = BcColor.Navy)
            if (page == GroupBuyPage.Pick) PickProducts(s, a, Modifier.weight(1f))
            else Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp),
                verticalArrangement = Arrangement.spacedBy(BcSpace.lg.dp),
            ) {
                when (page) {
                    GroupBuyPage.List -> RoomList(rooms, s, a)
                    GroupBuyPage.StoreSelect -> StoreSelect(s.stores, s.storesError, a)
                    // 배달비는 방마다 같은 서버 값이라 이미 열린 방의 것을 보여 준다. 열린 방이 없으면 적지 않는다.
                    GroupBuyPage.Create -> CreateForm(s.form, rooms.firstOrNull()?.deliveryFeePerMember, a)
                    GroupBuyPage.Pick -> Unit
                    is GroupBuyPage.Published -> Published(page.room)
                    is GroupBuyPage.Detail -> room?.let { if (it.isMine) MyRoomDetail(it) else RoomDetail(it) } ?: Missing(s, a)
                    is GroupBuyPage.Quantity -> room?.let { QuantityBody(it, s, a) } ?: Missing(s, a)
                    is GroupBuyPage.Joined -> room?.let { SplitNotice("소분 구매에 참여했어요", "${it.title} · 내 수량 ${it.myQuantity}개") } ?: Missing(s, a)
                    is GroupBuyPage.EditQuantity -> room?.let { EditQuantityBody(it, s, a) } ?: Missing(s, a)
                }
            }
            val wide = Modifier.fillMaxWidth()
            when (page) {
                GroupBuyPage.Create -> BottomActionBar(BcSpace.lg) {
                    BcButton(if (s.busy) "만드는 중…" else "방 만들기", a.onCreateRoom, wide, enabled = s.form.canCreate && !s.busy)
                }
                is GroupBuyPage.Published -> BottomActionBar(BcSpace.lg) { BcButton("방 목록 보기", a.onShowList, wide) }
                is GroupBuyPage.Detail -> if (room != null) BottomActionBar(BcSpace.lg) {
                    when {
                        // 접수된 뒤에는 수량 수정·방 삭제 대신 일반 주문처럼 배달 과정을 본다.
                        room.orderStatus != null -> BcButton("배달 과정 보기", { a.onSplitOrder(room.id) }, wide)
                        room.isFull -> SplitDisabledBar("모집 완료 · 담을 수 없어요")
                        room.isMine -> Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                            BcButton(if (room.isJoined) "내 수량 수정" else "내 수량 고르기", { a.onEditQuantity(room) }, wide, enabled = !s.busy)
                            if (room.isJoined) BcButton("방에서 나가기", { a.onAsk(GroupBuyConfirm.Leave) }, wide, type = BcButtonType.Secondary, enabled = !s.busy)
                            if (room.isHost) BcButton("방 삭제", { a.onAsk(GroupBuyConfirm.DeleteRoom) }, wide, type = BcButtonType.Error, enabled = !s.busy)
                        }
                        else -> BcButton("수량 고르기", { a.onPickQuantity(room.id) }, wide)
                    }
                }
                is GroupBuyPage.Joined -> if (room != null) BottomActionBar(BcSpace.lg) { BcButton("내가 참여한 방 보기", { a.onRoom(room.id) }, wide) }
                is GroupBuyPage.EditQuantity -> if (room != null) BottomActionBar(BcSpace.lg) {
                    BcButton("확인", { a.onAsk(GroupBuyConfirm.EditQuantity) }, wide, enabled = s.quoted && !s.busy)
                }
                is GroupBuyPage.Quantity -> if (room != null) BottomActionBar(BcSpace.lg) {
                    BcButton("소액 구매에 담기", a.onPutSmallCart, wide, enabled = s.quoted && !s.busy)
                }
                else -> Unit
            }
        }
        if (page == GroupBuyPage.List) {
            FloatingActionButton(
                onClick = a.onCreate,
                shape = CircleShape,
                containerColor = BcColor.Primary,
                contentColor = BcColor.OnPrimary,
                modifier = Modifier.align(Alignment.BottomEnd).padding(BcSpace.lg.dp),
            ) { Icon(Icons.Default.Add, "방 만들기") }
        }
    }
    val close = { a.onAsk(null) }
    when (s.confirm) {
        GroupBuyConfirm.DeleteRoom ->
            SplitConfirmDialog(
                "방을 삭제할까요?", "삭제하면 소분 구매 방 목록에서 사라져요." + if (room?.isJoined == true) " 내가 결제한 금액은 모두 환불돼요." else "",
                "삭제하기", danger = true, close, a.onConfirmed,
            )
        GroupBuyConfirm.Leave ->
            SplitConfirmDialog("방에서 나갈까요?", "내 주문을 취소하고 결제한 금액을 모두 환불해요.", "나가기", danger = true, close, a.onConfirmed)
        GroupBuyConfirm.EditQuantity ->
            SplitConfirmDialog("수정하시겠습니까?", "소분 수량을 ${room?.pickedText(s.quantities).orEmpty()}로 수정해요.", "수정하기", danger = false, close, a.onConfirmed)
        null -> Unit
    }
}

/** "매운라면 2개, 그릭요거트 1개" */
private fun SplitRoom.pickedText(quantities: Map<Long, Int>) =
    items.mapNotNull { item -> quantities[item.product.id]?.let { "${item.product.name} ${it}개" } }.joinToString(", ")

// ---------------- 방 목록 ----------------

/** 내 방 표시: "방장 · 참여 중 3개", "방장", "참여 중 3개". */
private val SplitRoom.myLabel: String
    get() = listOfNotNull("방장".takeIf { isHost }, "참여 중 ${myQuantity}개".takeIf { isJoined }).joinToString(" · ")

@Composable
private fun ColumnScope.RoomList(rooms: List<SplitRoom>, s: GroupBuyUiState, a: GroupBuyActions) {
    SplitHeadline("필요한 만큼 나눠 사요", "묶음 상품에서 필요한 개수만 골라요.")
    BcSubTabs(listOf("전체 방", "내 방"), if (s.mineOnly) 1 else 0, { a.onMineOnly(it == 1) })
    val shown = if (s.mineOnly) rooms.filter { it.isMine } else rooms
    when {
        shown.isNotEmpty() -> Unit
        s.roomsError != null -> return ErrorBox(s.roomsError, a.onRetryRooms)
        s.roomsLoading -> return LoadingBox()
        s.mineOnly -> return ContentState(BcIcons.box, "참여 중인 방이 없어요", "배달이 끝난 소분 구매는 주문내역에서 볼 수 있어요")
        else -> return ContentState(BcIcons.box, "아직 열린 방이 없어요", "＋ 버튼으로 방을 만들어 보세요")
    }
    shown.forEach { r ->
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface)
                .clickable(onClickLabel = "${r.title} 방 보기") { a.onRoom(r.id) }
                .padding(BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
        ) {
            if (r.isMine) Text(r.myLabel, style = BcType.label12, color = BcColor.Primary)
            Text(r.title, style = BcType.title20, color = BcColor.Navy)
            Text(r.store.name, style = BcType.caption12, color = BcColor.Sub)
            if (r.isFull) SplitFullLabel()
            r.items.forEach { item ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item.product.fullName, style = BcType.label14, color = BcColor.Text, modifier = Modifier.weight(1f))
                    Text("${item.collectedCount}/${item.product.bundleCount}개", style = BcType.body14Regular, color = BcColor.Primary)
                }
                SplitProgressBar(item.collectedCount, item.product.bundleCount)
            }
        }
    }
    // 오른쪽 아래 ＋ 버튼에 가리지 않게 여백.
    VSpace(BcSpace.lg * 4)
}

// ---------------- 방 만들기 ----------------

@Composable
private fun ColumnScope.StoreSelect(stores: List<SplitStore>, error: String?, a: GroupBuyActions) {
    Text("어느 매장에서 살까요?", style = BcType.title20, color = BcColor.Navy)
    if (stores.isEmpty()) {
        if (error != null) ErrorBox(error, a.onRetryStores) else LoadingBox()
    }
    stores.forEach { store -> BcButton(store.name, { a.onSelectStore(store) }, Modifier.fillMaxWidth(), type = BcButtonType.Secondary) }
}

@Composable
private fun ColumnScope.CreateForm(f: CreateForm, deliveryFee: Int?, a: GroupBuyActions) {
    BcFilledField(f.title, a.onTitle, label = "방 제목", placeholder = "방 제목을 입력해 주세요")
    SplitCard {
        SplitLine("구매 매장", f.store?.name.orEmpty())
        BcButton("매장 변경", a.onChangeStore, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
    }
    Text("나눌 상품", style = BcType.title20, color = BcColor.Navy)
    f.products.forEach { p ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.fullName, style = BcType.label14, color = BcColor.Text)
                Text(p.bundlePrice.toWon(), style = BcType.body14Regular, color = BcColor.Sub)
            }
            IconButton({ a.onRemoveProduct(p) }) { Icon(BcIcons.close, "${p.name} 빼기", tint = BcColor.Sub) }
        }
    }
    BcButton(
        if (f.products.isEmpty()) "상품 고르기" else "＋ 상품 추가", a.onOpenPick, Modifier.fillMaxWidth(),
        type = BcButtonType.Secondary, enabled = f.canAddProduct,
    )
    if (!f.canAddProduct) Text("상품은 ${MAX_SPLIT_PRODUCTS}개까지 담을 수 있어요.", style = BcType.caption12, color = BcColor.Sub)
    if (f.products.size > 1) AllProductsNotice()
    deliveryFee?.let { SplitDeliveryCard(it) }
}

/** 상품 고르기. 검색 칸만 고정하고 목록은 LazyColumn 으로 그린다. */
@Composable
private fun PickProducts(s: GroupBuyUiState, a: GroupBuyActions, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Text(s.form.store?.name.orEmpty(), style = BcType.title20, color = BcColor.Navy)
        val focus = LocalFocusManager.current
        BcFilledField(
            s.query, a.onQuery, label = "상품 검색", placeholder = "상품 이름을 입력해 주세요",
            // 결과가 키보드에 가리지 않게 검색하면 키보드를 내린다.
            onSearch = { focus.clearFocus(); a.onSearch() },
        )
        val list = s.candidates
        when {
            s.productsLoading -> LoadingBox()
            s.productsError != null -> ErrorBox(s.productsError, a.onOpenPick)
            list.isEmpty() -> Text(
                if (s.searched.isBlank()) "더 고를 상품이 없어요." else "'${s.searched}' 검색 결과가 없어요. 라면·생수처럼 낱개로 나눌 수 있는 상품만 보여요.",
                style = BcType.body14Regular, color = BcColor.Sub,
            )
            else -> {
                Text(if (s.searched.isBlank()) "${list.size}개 상품" else "'${s.searched}' 검색 결과 ${list.size}개", style = BcType.label14, color = BcColor.Text)
                // 검색어가 바뀌면 맨 위부터 보여 준다.
                key(s.searched) {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                        items(list, key = { it.id }) { p -> PickRow(p) { a.onPickProduct(p) } }
                    }
                }
            }
        }
    }
}

/** 카테고리 탭과 같은 상품 카드(사진·이름·가격·누적 주문)에 소분 단가를 더했다. 카드나 ＋ 를 누르면 고른다. */
@Composable
private fun PickRow(p: SplitProduct, onAdd: () -> Unit) = ProductCardList(
    name = p.fullName,
    priceText = p.bundlePrice.toWon(),
    orderCountText = listOfNotNull("소분 ${p.unitPrice.toWon()} / 개", orderCountText(p.orderCount)).joinToString(" · "),
    art = ProductVisual.art(p.name, p.category),
    imageUrl = p.imageUrl,
    onClick = onAdd,
    onAdd = onAdd,
    nameMaxLines = 2,
    addIcon = Icons.Default.Add,
    addLabel = "나눌 상품으로 고르기",
)

@Composable
private fun ColumnScope.Published(room: SplitRoom) {
    NoticeCard("소분 구매 방을 만들었어요", room.store.name, NoticeTone.Success)
    SplitCard {
        SplitLine("방 제목", room.title)
        SplitLine("나눌 상품", "${room.items.size}종")
        room.items.forEach { Text(it.product.fullName, style = BcType.body14Regular, color = BcColor.Sub) }
    }
    SplitNotice("아직 내 수량은 없어요", "방 상세의 [내 수량 고르기] 에서 필요한 개수를 정하고 결제해 주세요.")
}

// ---------------- 방 상세 · 수량 선택 ----------------

@Composable
private fun ColumnScope.RoomDetail(room: SplitRoom) {
    Text(room.store.name, style = BcType.body14Regular, color = BcColor.Sub)
    room.items.forEach { item ->
        ProductGroup {
            SplitPriceCard(item.product)
            SplitCard {
                SplitLine("현재 모인 수량", "${item.collectedCount}/${item.product.bundleCount}개")
                SplitProgressBar(item.collectedCount, item.product.bundleCount)
                FullLabel(room, item)
            }
        }
    }
    if (room.items.size > 1 && !room.isFull) AllProductsNotice()
    SplitDeliveryCard(room.deliveryFeePerMember)
}

/** 한 상품의 카드들을 다른 상품과 구분되게 붙여 놓는다. */
@Composable
private fun ProductGroup(content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) { content() }

@Composable
private fun AllProductsNotice() = SplitNotice("모든 상품이 다 모여야 접수돼요", "모집이 끝날 때까지 하나라도 다 모이지 않으면 자동으로 취소되고 전액 환불돼요.")

@Composable
private fun FullLabel(room: SplitRoom, item: SplitRoomItem) {
    if (room.isFull) SplitFullLabel() else if (item.remainingCount == 0) SplitFullLabel("이 상품은 다 모였어요")
}

/** 내 방 상세: 01_방장_방상세 / 04_참여자_방상세. */
@Composable
private fun ColumnScope.MyRoomDetail(room: SplitRoom) {
    Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
        Text(room.myLabel, style = BcType.caption12, color = BcColor.Primary)
        Text(room.title, style = BcType.title24, color = BcColor.Navy)
        Text(room.store.name, style = BcType.caption12, color = BcColor.Sub)
    }
    room.items.forEach { item ->
        ProductGroup {
            Text(item.product.fullName, style = BcType.label14, color = BcColor.Navy)
            SplitCard {
                SplitInfoLine("현재 모인 수량", "${item.collectedCount}/${item.product.bundleCount}개")
                SplitProgressBar(item.collectedCount, item.product.bundleCount)
                FullLabel(room, item)
            }
            SplitCard(info = true) {
                SplitInfoLine("내 소분 수량", "${item.myQuantity}개")
                SplitInfoLine("소분 단가", "${item.product.unitPrice.toWon()} / 개")
            }
        }
    }
    if (room.items.size > 1 && !room.isFull) AllProductsNotice()
    if (room.orderStatus != null) SplitNotice("소분 구매가 접수됐어요", "지금 단계: ${room.orderStatus.label}")
    else if (room.isFull) SplitNotice("모집 완료", "수량이 모두 모여 주문을 접수했어요.")
    else if (!room.isJoined) SplitNotice("아직 내 수량은 없어요", "나도 나눠 사려면 [내 수량 고르기] 에서 개수를 정해 주세요.")
}

/** 상품이 하나뿐이면 1개부터, 여러 개면 사지 않을 상품을 0 으로 둘 수 있다. */
private val SplitRoom.minQuantity: Int get() = if (items.size == 1) 1 else 0

/** 05_내수량수정. 금액은 서버가 준 값. */
@Composable
private fun ColumnScope.EditQuantityBody(room: SplitRoom, s: GroupBuyUiState, a: GroupBuyActions) {
    Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
        Text("나눠 살 수량을 바꿔요", style = BcType.title24, color = BcColor.Navy)
    }
    room.items.forEach { item ->
        ProductGroup {
            Text(item.product.fullName, style = BcType.label14, color = BcColor.Navy)
            SplitWideStepper(s.quantities[item.product.id] ?: 0, room.minQuantity, item.maxMyQuantity, { a.onQuantity(item.product.id, it) })
            SplitCard { SplitInfoLine("소분 단가", "${item.product.unitPrice.toWon()} / 개") }
        }
    }
    SplitCard { SplitInfoLine("상품 금액", s.quote?.itemsAmount?.toWon().orEmpty()) }
    if (s.quantities.isEmpty()) Text("모두 빼려면 방 상세에서 [방에서 나가기] 를 눌러 주세요.", style = BcType.caption12, color = BcColor.ErrorText)
    Text("확인 후에만 내 수량이 바뀌어요.", style = BcType.caption12, color = BcColor.Sub)
}

@Composable
private fun ColumnScope.QuantityBody(room: SplitRoom, s: GroupBuyUiState, a: GroupBuyActions) {
    if (room.items.size > 1) Text("필요한 상품만 골라 담으세요.", style = BcType.body14Regular, color = BcColor.Sub)
    room.items.forEach { item ->
        ProductGroup {
            SplitPriceCard(item.product)
            if (item.remainingCount == 0) FullLabel(room, item)
            else SplitQuantityStepper(s.quantities[item.product.id] ?: 0, room.minQuantity, item.remainingCount, { a.onQuantity(item.product.id, it) })
        }
    }
    s.quote?.let { SplitQuoteCard(it) }
    Text("집으로 배달해요.", style = BcType.body14Regular, color = BcColor.Sub)
}

@Composable
private fun ColumnScope.Missing(s: GroupBuyUiState, a: GroupBuyActions) = when {
    s.roomsError != null -> ErrorBox(s.roomsError, a.onRetryRooms)
    s.roomsLoading -> LoadingBox()
    else -> ContentState(BcIcons.warning, "방을 찾을 수 없어요", "모집이 끝났거나 방장이 지운 방이에요. 내 주문은 주문내역에서 볼 수 있어요.")
}

// ---------------- 미리보기 ----------------

private val previewRooms = listOf(FakeGroupBuyData.ramenRoom, FakeGroupBuyData.yogurtRoom, FakeGroupBuyData.duoRoom)

@Preview(showBackground = true, heightDp = 800, name = "접수된 방 상세")
@Composable
private fun PlacedDetailPreview() = ManagePreview(placedRoom, GroupBuyPage.Detail(1))

@Preview(showBackground = true, heightDp = 800, name = "01 방 목록")
@Composable
private fun RoomListPreview() = BigCartTheme { GroupBuyContent(GroupBuyUiState(), previewRooms, GroupBuyActions(), cartCount = 2) }

@Preview(showBackground = true, heightDp = 800, name = "방 목록 · 내 방")
@Composable
private fun MyRoomListPreview() = BigCartTheme { GroupBuyContent(GroupBuyUiState(mineOnly = true), listOf(hostRoom, joinedRoom, fullRoom), GroupBuyActions()) }

@Preview(showBackground = true, heightDp = 600, name = "방 목록 · 오류")
@Composable
private fun RoomListErrorPreview() = BigCartTheme { GroupBuyContent(GroupBuyUiState(roomsError = "네트워크 연결을 확인해 주세요."), emptyList(), GroupBuyActions()) }

@Preview(showBackground = true, heightDp = 800, name = "02 매장 선택")
@Composable
private fun StoreSelectPreview() = BigCartTheme {
    GroupBuyContent(GroupBuyUiState(page = GroupBuyPage.StoreSelect, stores = FakeGroupBuyData.stores), previewRooms, GroupBuyActions())
}

@Preview(showBackground = true, heightDp = 900, name = "CreateCostco1")
@Composable
private fun CreatePreview() = BigCartTheme {
    val form = CreateForm("라면과 간식 나눠요", FakeGroupBuyData.costco, FakeGroupBuyData.products)
    GroupBuyContent(GroupBuyUiState(page = GroupBuyPage.Create, form = form), previewRooms, GroupBuyActions())
}

private fun pickState(loading: Boolean = false, error: String? = null) = GroupBuyUiState(
    page = GroupBuyPage.Pick, form = CreateForm(store = FakeGroupBuyData.costco),
    products = if (loading || error != null) emptyList() else FakeGroupBuyData.products, productsLoading = loading, productsError = error,
)

@Preview(showBackground = true, heightDp = 800, name = "상품 고르기")
@Composable
private fun PickPreview() = BigCartTheme { GroupBuyContent(pickState(), previewRooms, GroupBuyActions()) }

@Preview(showBackground = true, heightDp = 800, name = "상품 고르기 · 불러오는 중")
@Composable
private fun PickLoadingPreview() = BigCartTheme { GroupBuyContent(pickState(loading = true), previewRooms, GroupBuyActions()) }

@Preview(showBackground = true, heightDp = 800, name = "상품 고르기 · 오류")
@Composable
private fun PickErrorPreview() = BigCartTheme { GroupBuyContent(pickState(error = "잠시 후 다시 시도해 주세요."), previewRooms, GroupBuyActions()) }

@Preview(showBackground = true, heightDp = 800, name = "03 방 상세")
@Composable
private fun DetailPreview() = BigCartTheme {
    GroupBuyContent(GroupBuyUiState(page = GroupBuyPage.Detail(1)), previewRooms, GroupBuyActions())
}

@Preview(showBackground = true, heightDp = 800, name = "04 수량 선택")
@Composable
private fun QuantityPreview() = BigCartTheme {
    val quote = FakeGroupBuyData.quote(FakeGroupBuyData.ramenRoom, ramen(1))
    GroupBuyContent(GroupBuyUiState(page = GroupBuyPage.Quantity(1), quantities = quote.quantities, quote = quote), previewRooms, GroupBuyActions())
}

@Preview(showBackground = true, heightDp = 800, name = "방 만들기 완료")
@Composable
private fun PublishedPreview() = BigCartTheme {
    GroupBuyContent(GroupBuyUiState(page = GroupBuyPage.Published(FakeGroupBuyData.ramenRoom)), previewRooms, GroupBuyActions())
}

private fun ramen(quantity: Int) = mapOf(FakeGroupBuyData.ramen.id to quantity)
private val hostRoom = FakeGroupBuyData.ramenRoom.copy(id = 9, title = "라면과 간식 나눠요", items = listOf(SplitRoomItem(FakeGroupBuyData.ramen, 1, 1)), isHost = true)
private val joinedRoom = FakeGroupBuyData.withMine(FakeGroupBuyData.ramenRoom, ramen(1))
private val placedRoom = FakeGroupBuyData.withMine(FakeGroupBuyData.ramenRoom, ramen(8)).copy(orderStatus = com.bigcart.core.model.OrderStatus.SHOPPING)
private val fullRoom = FakeGroupBuyData.ramenRoom.copy(items = listOf(SplitRoomItem(FakeGroupBuyData.ramen, 12)), status = SplitRoomStatus.FULL)
private val joinedDuoRoom = FakeGroupBuyData.withMine(FakeGroupBuyData.duoRoom, ramen(2) + (FakeGroupBuyData.yogurt.id to 1))

@Composable
private fun ManagePreview(room: SplitRoom, page: GroupBuyPage, quote: SplitQuote? = null) = BigCartTheme {
    GroupBuyContent(GroupBuyUiState(page = page, quantities = quote?.quantities.orEmpty(), quote = quote), listOf(room), GroupBuyActions())
}

@Preview(showBackground = true, heightDp = 800, name = "방 상세 · 모집 완료")
@Composable
private fun FullPreview() = ManagePreview(fullRoom, GroupBuyPage.Detail(1))

@Preview(showBackground = true, heightDp = 800, name = "방장 방 상세")
@Composable
private fun HostPreview() = ManagePreview(hostRoom, GroupBuyPage.Detail(9))

@Preview(showBackground = true, heightDp = 800, name = "참여 완료")
@Composable
private fun JoinedPreview() = ManagePreview(joinedRoom, GroupBuyPage.Joined(1))

@Preview(showBackground = true, heightDp = 800, name = "참여자 방 상세")
@Composable
private fun JoinedDetailPreview() = ManagePreview(joinedRoom, GroupBuyPage.Detail(1))

@Preview(showBackground = true, heightDp = 800, name = "내 수량 수정")
@Composable
private fun EditQuantityPreview() = ManagePreview(joinedRoom, GroupBuyPage.EditQuantity(1), FakeGroupBuyData.quote(joinedRoom, ramen(2)))

@Preview(showBackground = true, heightDp = 1000, name = "방 상세 · 상품 2종")
@Composable
private fun DuoDetailPreview() = ManagePreview(FakeGroupBuyData.duoRoom, GroupBuyPage.Detail(3))

@Preview(showBackground = true, heightDp = 1000, name = "참여자 방 상세 · 상품 2종")
@Composable
private fun DuoJoinedPreview() = ManagePreview(joinedDuoRoom, GroupBuyPage.Detail(3))

@Preview(showBackground = true, heightDp = 1000, name = "수량 선택 · 상품 2종")
@Composable
private fun DuoQuantityPreview() = ManagePreview(FakeGroupBuyData.duoRoom, GroupBuyPage.Quantity(3), FakeGroupBuyData.quote(FakeGroupBuyData.duoRoom, ramen(2)))

@Preview(showBackground = true, heightDp = 900, name = "내 수량 수정 · 상품 2종")
@Composable
private fun DuoEditPreview() = ManagePreview(joinedDuoRoom, GroupBuyPage.EditQuantity(3), FakeGroupBuyData.quote(joinedDuoRoom, joinedDuoRoom.myQuantities))

@Preview(showBackground = true, name = "방 삭제 확인")
@Composable
private fun DeleteConfirmPreview() = BigCartTheme { SplitConfirmCard("방을 삭제할까요?", "삭제하면 소분 구매 방 목록에서 사라져요.", "삭제하기", danger = true, {}, {}) }
