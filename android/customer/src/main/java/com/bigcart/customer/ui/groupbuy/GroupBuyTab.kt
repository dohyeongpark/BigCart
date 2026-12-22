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
import com.bigcart.customer.data.groupbuy.SplitProduct
import com.bigcart.customer.data.groupbuy.SplitQuote
import com.bigcart.customer.data.groupbuy.SplitRoom
import com.bigcart.customer.data.groupbuy.SplitStore
import com.bigcart.customer.ui.auth.userMessage
import com.bigcart.customer.ui.order.checkoutDateLabel
import dagger.hilt.android.lifecycle.HiltViewModel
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
 *  - 방 만들기: 방 목록 → 방 만들기(→ 매장 선택 / 상품 고르기) → 완료
 *  - 참여: 방 상세 → 수량 선택 → (장바구니·소액 주문서) → 참여 완료 → 내가 참여한 방
 *  - 방 관리: 내 방 상세 → 내 수량 수정(확인 창) / 방장은 방 삭제(확인 창)
 * 금액(소분 단가·상품 금액·배달비·합계)은 서버가 준 값만 표시한다.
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
    /** 05_내수량수정 / 09_방장_내수량설정 */
    data class EditQuantity(val roomId: Long) : GroupBuyPage
}

/** 방 관리 확인 창: 07_수정확인 / 02_방장_방삭제_확인. 참여 취소는 시안에 없어 같은 모양으로 더했다. */
enum class GroupBuyConfirm { EditQuantity, DeleteRoom, Leave }

/** 방 만들기 입력값. */
data class CreateForm(
    val title: String = "",
    val store: SplitStore? = null,
    /** 방 하나에 상품은 하나다. */
    val product: SplitProduct? = null,
) {
    val canCreate: Boolean get() = store != null && product != null
}

data class GroupBuyUiState(
    val page: GroupBuyPage = GroupBuyPage.List,
    val stores: kotlin.collections.List<SplitStore> = emptyList(),
    val form: CreateForm = CreateForm(),
    /** 상품 추가의 검색 칸에 적은 글자. 돋보기를 눌러야 [searched] 가 되어 목록이 걸러진다. */
    val query: String = "",
    val searched: String = "",
    val storesError: String? = null,
    /** 방 목록을 한 번도 받지 못했을 때의 이유. */
    val roomsError: String? = null,
    /** 나눌 수 있는 상품 전체(서버가 고른 것). */
    val products: kotlin.collections.List<SplitProduct> = emptyList(),
    val productsLoading: Boolean = false,
    val productsError: String? = null,
    val quantity: Int = 1,
    val quote: SplitQuote? = null,
    val confirm: GroupBuyConfirm? = null,
    val busy: Boolean = false,
) {
    /** 상품 목록: 지금 고른 상품을 빼고 검색어로 거른 것. */
    val candidates: kotlin.collections.List<SplitProduct> get() {
        return products.filter { p -> p.id != form.product?.id && p.fullName.contains(searched, ignoreCase = true) }
    }
}

@HiltViewModel
class GroupBuyViewModel @Inject constructor(
    private val repo: GroupBuyRepository,
    private val storeSelection: StoreSelection,
    cart: CartRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(GroupBuyUiState())
    val state = _state.asStateFlow()
    /** null 이면 아직 받지 못했다. */
    val rooms = repo.rooms
    /** 오른쪽 위 장바구니 배지. 홈·카테고리·마이 탭과 같은 장바구니 저장소를 봐서 어느 탭에서나 숫자가 같다. */
    val cartCount = cart.items.map { list -> list.sumOf { it.quantity } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    init {
        loadStores()
        // 방이 다 차거나 취소되면 주문 알림이 온다. 어느 방인지는 알림에 없어 목록을 다시 받는다.
        viewModelScope.launch { FcmEventBus.events.collect { refreshRooms() } }
    }

    /** 방 목록을 다시 받는다. 이미 보여 준 목록이 있으면 실패해도 그대로 둔다. */
    fun refreshRooms() {
        _state.update { it.copy(roomsError = null) }
        viewModelScope.launch { repo.refreshRooms().onFailure { e -> _state.update { it.copy(roomsError = e.userMessage()) } } }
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

    /** 나눌 수 있는 상품은 두 매장이 같아, 매장을 바꿔도 고른 상품은 그대로 둔다. */
    fun selectStore(store: SplitStore) = _state.update { it.copy(page = GroupBuyPage.Create, form = it.form.copy(store = store)) }

    fun setTitle(t: String) = _state.update { it.copy(form = it.form.copy(title = t.take(MAX_TITLE))) }

    /** 상품 고르기를 열고, 상품을 아직 받지 않았으면 받는다(실패 화면의 [다시 시도]도 이것을 부른다). */
    fun openPick() {
        _state.update { it.copy(page = GroupBuyPage.Pick, query = "", searched = "") }
        if (_state.value.products.isNotEmpty() || _state.value.productsLoading) return
        _state.update { it.copy(productsLoading = true, productsError = null) }
        viewModelScope.launch {
            val result = repo.products()
            _state.update {
                it.copy(productsLoading = false, products = result.getOrDefault(emptyList()), productsError = result.exceptionOrNull()?.userMessage())
            }
        }
    }

    /** 검색어 입력. 칸을 모두 지우면 바로 전체 목록으로 돌아간다. */
    fun setQuery(q: String) = _state.update { it.copy(query = q, searched = if (q.isBlank()) "" else it.searched) }

    /** 돋보기 또는 키보드의 검색. */
    fun search() = _state.update { it.copy(searched = it.query.trim()) }

    /** 상품을 골라 방 만들기로 돌아간다. 이미 고른 상품이 있으면 바꾼다. */
    fun pickProduct(product: SplitProduct) = _state.update { it.copy(page = GroupBuyPage.Create, form = it.form.copy(product = product)) }

    fun create() {
        val f = _state.value.form
        val store = f.store ?: return
        val product = f.product ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            repo.createRoom(f.title.trim(), store.id, product.id)
                .onSuccess { room ->
                    go(GroupBuyPage.Published(room))
                    refreshRooms()
                }
                .onFailure { e -> messages.tryEmit(e.userMessage()) }
            _state.update { it.copy(busy = false) }
        }
    }

    // ---- 방 상세 · 수량 ----
    /** 받아 둔 방을 바로 보여 주고, 그사이 모인 수량이 바뀌었을 수 있어 다시 받는다. */
    fun openRoom(id: Long) {
        go(GroupBuyPage.Detail(id))
        reloadRoom(id)
    }

    private fun reloadRoom(id: Long) = viewModelScope.launch { repo.room(id) }

    /** [수량 고르기] 또는 장바구니 [수량 변경]. 장바구니에 같은 방이 담겨 있으면 그 수량부터. */
    fun openQuantity(roomId: Long, fromCart: Boolean = false) {
        val cart = repo.smallCart.value
        val start = if (cart?.room?.id == roomId) cart.quote.quantity else 1
        _state.update { it.copy(page = GroupBuyPage.Quantity(roomId, fromCart), quantity = start, quote = null) }
        reloadRoom(roomId)
        requote(roomId, start)
    }

    fun setQuantity(q: Int) {
        val roomId = when (val page = _state.value.page) {
            is GroupBuyPage.Quantity -> page.roomId
            is GroupBuyPage.EditQuantity -> page.roomId
            else -> return
        }
        _state.update { it.copy(quantity = q) }
        requote(roomId, q)
    }

    private fun requote(roomId: Long, q: Int) = viewModelScope.launch {
        repo.quote(roomId, q)
            .onSuccess { quote -> _state.update { if (it.quantity == q) it.copy(quote = quote) else it } }
            .onFailure { e -> messages.tryEmit(e.userMessage()) }
    }

    /** [소액 구매에 담기]: 담고 장바구니(소액 구매 탭)를 연다. 탭은 방 상세로 돌려 둔다. */
    fun putSmallCart(onDone: () -> Unit) {
        val page = _state.value.page as? GroupBuyPage.Quantity ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            repo.putSmallCart(page.roomId, _state.value.quantity)
                .onSuccess {
                    go(GroupBuyPage.Detail(page.roomId))
                    onDone()
                }
                .onFailure { e -> messages.tryEmit(e.userMessage()) }
            _state.update { it.copy(busy = false) }
        }
    }

    // ---- 방 관리(내 방) ----

    /** 소액 주문서 결제 뒤 참여 완료를 연다. */
    fun showJoined(roomId: Long) {
        go(GroupBuyPage.Joined(roomId))
        refreshRooms()
    }

    /** [내 수량 수정]. 지금 내 수량부터 시작하고, 확인하기 전에는 바뀌지 않는다. */
    fun openEditQuantity(room: SplitRoom) {
        _state.update { it.copy(page = GroupBuyPage.EditQuantity(room.id), quantity = room.myQuantity, quote = null) }
        requote(room.id, room.myQuantity)
    }

    fun ask(confirm: GroupBuyConfirm?) = _state.update { it.copy(confirm = confirm) }

    /** 확인 창의 [수정하기] / [삭제하기] / [참여 취소]. */
    fun confirmed() {
        val s = _state.value
        val confirm = s.confirm ?: return
        if (s.busy) return
        val roomId = (s.page as? GroupBuyPage.EditQuantity)?.roomId ?: (s.page as? GroupBuyPage.Detail)?.roomId ?: return
        _state.update { it.copy(confirm = null, busy = true) }
        viewModelScope.launch {
            when (confirm) {
                GroupBuyConfirm.EditQuantity -> repo.changeMyQuantity(roomId, s.quantity).onSuccess { go(GroupBuyPage.Detail(roomId)) }
                GroupBuyConfirm.DeleteRoom -> repo.deleteRoom(roomId).onSuccess { go(GroupBuyPage.List) }
                GroupBuyConfirm.Leave -> repo.leave(roomId)
            }.onFailure { e ->
                messages.tryEmit(e.userMessage())
                // 그사이 방이 다 찼거나 닫혔을 수 있어 버튼을 맞춘다.
                reloadRoom(roomId)
            }
            _state.update { it.copy(busy = false) }
        }
    }

    fun showList() = go(GroupBuyPage.List)

    /** 뒤로 가기. 탭 첫 화면(방 목록)이면 false. */
    fun back(): Boolean {
        when (val p = _state.value.page) {
            GroupBuyPage.List -> return false
            GroupBuyPage.StoreSelect -> go(GroupBuyPage.Create)
            GroupBuyPage.Create -> go(GroupBuyPage.List)
            GroupBuyPage.Pick -> go(GroupBuyPage.Create)
            is GroupBuyPage.Published -> go(GroupBuyPage.List)
            is GroupBuyPage.Detail, is GroupBuyPage.Joined -> go(GroupBuyPage.List)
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
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshRooms() } // 탭을 다시 열거나 앱으로 돌아오면 다시 받는다.
    LaunchedEffect(Unit) { vm.messages.collect { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() } }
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
            onCreate = vm::startCreate,
            onSelectStore = vm::selectStore,
            onChangeStore = vm::changeStore,
            onTitle = vm::setTitle,
            onRetryStores = vm::loadStores,
            onOpenPick = vm::openPick,
            onQuery = vm::setQuery,
            onSearch = vm::search,
            onPickProduct = vm::pickProduct,
            onRetryRooms = vm::refreshRooms,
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
    val onCreate: () -> Unit = {},
    val onSelectStore: (SplitStore) -> Unit = {},
    val onChangeStore: () -> Unit = {},
    val onTitle: (String) -> Unit = {},
    val onRetryStores: () -> Unit = {},
    val onOpenPick: () -> Unit = {},
    val onQuery: (String) -> Unit = {},
    val onSearch: () -> Unit = {},
    val onPickProduct: (SplitProduct) -> Unit = {},
    val onRetryRooms: () -> Unit = {},
    val onCreateRoom: () -> Unit = {},
    val onShowList: () -> Unit = {},
    val onPickQuantity: (Long) -> Unit = {},
    val onQuantity: (Int) -> Unit = {},
    val onPutSmallCart: () -> Unit = {},
    val onEditQuantity: (SplitRoom) -> Unit = {},
    val onAsk: (GroupBuyConfirm?) -> Unit = {},
    val onConfirmed: () -> Unit = {},
    val onSplitOrder: (Long) -> Unit = {},
    val onCart: () -> Unit = {},
)

@Composable
fun GroupBuyContent(s: GroupBuyUiState, rooms: List<SplitRoom>?, a: GroupBuyActions, cartCount: Int = 0) {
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
    val room = roomId?.let { id -> rooms?.firstOrNull { it.id == id } }
    Box(Modifier.fillMaxSize().background(BcColor.Background)) {
        Column(Modifier.fillMaxSize()) {
            DetailTopAppBar(title, a.onBack, actions = { CartIconButton(cartCount, a.onCart) }, titleColor = BcColor.Navy)
            if (page == GroupBuyPage.Pick) PickProducts(s, a, Modifier.weight(1f))
            else Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp),
                verticalArrangement = Arrangement.spacedBy(BcSpace.lg.dp),
            ) {
                when (page) {
                    GroupBuyPage.List -> RoomList(rooms, s.roomsError, a)
                    GroupBuyPage.StoreSelect -> StoreSelect(s.stores, s.storesError, a)
                    GroupBuyPage.Create -> CreateForm(s.form, a)
                    GroupBuyPage.Pick -> Unit
                    is GroupBuyPage.Published -> Published(page.room)
                    is GroupBuyPage.Detail -> room?.let { if (it.isMine) MyRoomDetail(it) else RoomDetail(it) } ?: Missing(rooms == null, s.roomsError, a)
                    is GroupBuyPage.Quantity -> room?.let { QuantityBody(it, s, a) } ?: Missing(rooms == null, s.roomsError, a)
                    is GroupBuyPage.Joined -> room?.let { SplitNotice("소분 구매에 참여했어요", "${it.title} · 내 수량 ${it.myQuantity}개") } ?: Missing(rooms == null, s.roomsError, a)
                    is GroupBuyPage.EditQuantity -> room?.let { EditQuantityBody(it, s, a) } ?: Missing(rooms == null, s.roomsError, a)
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
                        // 모집이 끝나면 수량 수정·참여 취소 대신 일반 주문처럼 배달 과정을 본다.
                        room.isJoined && !room.isRecruiting() -> BcButton("배달 과정 보기", { a.onSplitOrder(room.id) }, wide)
                        room.isFull -> SplitDisabledBar("모집 완료 · 담을 수 없어요")
                        !room.isRecruiting() -> SplitDisabledBar("모집이 끝났어요")
                        room.isMine -> Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                            // 방장도 아직 주문하지 않았으면 배송지와 결제가 필요해 참여와 같은 길로 간다.
                            if (room.isJoined) {
                                BcButton("내 수량 수정", { a.onEditQuantity(room) }, wide, enabled = !s.busy)
                                BcButton("참여 취소", { a.onAsk(GroupBuyConfirm.Leave) }, wide, type = BcButtonType.Secondary, enabled = !s.busy)
                            } else BcButton("내 수량 설정", { a.onPickQuantity(room.id) }, wide, enabled = !s.busy)
                            if (room.isHost) BcButton("방 삭제", { a.onAsk(GroupBuyConfirm.DeleteRoom) }, wide, type = BcButtonType.Error, enabled = !s.busy)
                        }
                        else -> BcButton("수량 고르기", { a.onPickQuantity(room.id) }, wide)
                    }
                }
                is GroupBuyPage.Joined -> if (room != null) BottomActionBar(BcSpace.lg) { BcButton("내가 참여한 방 보기", { a.onRoom(room.id) }, wide) }
                is GroupBuyPage.EditQuantity -> if (room != null) BottomActionBar(BcSpace.lg) {
                    BcButton("확인", { a.onAsk(GroupBuyConfirm.EditQuantity) }, wide, enabled = s.quote?.quantity == s.quantity && !s.busy)
                }
                is GroupBuyPage.Quantity -> if (room != null) BottomActionBar(BcSpace.lg) {
                    BcButton("소액 구매에 담기", a.onPutSmallCart, wide, enabled = s.quote?.quantity == s.quantity && !s.busy)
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
            SplitConfirmDialog("방을 삭제할까요?", "삭제하면 방 목록에서 사라지고, 결제한 금액은 전액 환불돼요.", "삭제하기", danger = true, close, a.onConfirmed)
        GroupBuyConfirm.Leave ->
            SplitConfirmDialog("참여를 취소할까요?", "결제한 금액은 전액 환불돼요.", "참여 취소", danger = true, close, a.onConfirmed)
        GroupBuyConfirm.EditQuantity ->
            SplitConfirmDialog("수정하시겠습니까?", "${room?.product?.name.orEmpty()} 소분 수량을 ${s.quantity}개로 수정해요.", "수정하기", danger = false, close, a.onConfirmed)
        null -> Unit
    }
}

// ---------------- 방 목록 ----------------

@Composable
private fun ColumnScope.RoomList(rooms: List<SplitRoom>?, error: String?, a: GroupBuyActions) {
    SplitHeadline("필요한 만큼 나눠 사요", "묶음 상품에서 필요한 개수만 골라요.")
    if (rooms == null) {
        if (error != null) ErrorBox(error, a.onRetryRooms) else LoadingBox()
        return
    }
    if (rooms.isEmpty()) {
        ContentState(BcIcons.box, "아직 열린 방이 없어요", "＋ 버튼으로 방을 만들어 보세요")
        return
    }
    rooms.forEach { r ->
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface)
                .clickable(onClickLabel = "${r.title} 방 보기") { a.onRoom(r.id) }
                .padding(BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
        ) {
            Text(r.title, style = BcType.title20, color = BcColor.Navy)
            Text(r.store.name, style = BcType.caption12, color = BcColor.Sub)
            if (r.isFull) SplitFullLabel()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(r.product.fullName, style = BcType.label14, color = BcColor.Text, modifier = Modifier.weight(1f))
                Text("${r.collectedCount}/${r.totalCount}개", style = BcType.body14Regular, color = BcColor.Primary)
            }
            SplitProgressBar(r.collectedCount, r.totalCount)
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
private fun ColumnScope.CreateForm(f: CreateForm, a: GroupBuyActions) {
    BcFilledField(f.title, a.onTitle, label = "방 제목", placeholder = "방 제목을 입력해 주세요")
    SplitCard {
        SplitLine("구매 매장", f.store?.name.orEmpty())
        BcButton("매장 변경", a.onChangeStore, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
    }
    Text("나눌 상품", style = BcType.title20, color = BcColor.Navy)
    f.product?.let { p -> SplitLine(p.fullName, p.bundlePrice.toWon()) }
    BcButton(if (f.product == null) "＋ 상품 추가" else "상품 변경", a.onOpenPick, Modifier.fillMaxWidth(), type = BcButtonType.Secondary, enabled = f.store != null)
    SplitNotice("집으로 배달", "참여자마다 배달비를 내요. 금액은 방에서 확인할 수 있어요.")
}

/** 상품 추가. 상품이 수백 개라 검색 칸만 고정하고 목록은 LazyColumn 으로 그린다. */
@Composable
private fun PickProducts(s: GroupBuyUiState, a: GroupBuyActions, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Text("무엇을 나눌까요?", style = BcType.title20, color = BcColor.Navy)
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
                if (s.searched.isBlank()) "더 고를 상품이 없어요." else "'${s.searched}' 검색 결과가 없어요. 여러 개씩 묶인 상품 중 일부만 나눌 수 있어요.",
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

/** 카테고리 탭과 같은 상품 카드(사진·이름·가격)에 소분 단가를 더했다. 카드나 ＋ 를 누르면 고른다. */
@Composable
private fun PickRow(p: SplitProduct, onAdd: () -> Unit) = ProductCardList(
    name = p.fullName,
    priceText = p.bundlePrice.toWon(),
    orderCountText = "소분 ${p.unitPrice.toWon()} / 개",
    art = ProductVisual.art(p.name),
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
        SplitLine("나눌 상품", room.product.fullName)
    }
}

// ---------------- 방 상세 · 수량 선택 ----------------

@Composable
private fun ColumnScope.RoomDetail(room: SplitRoom) {
    Text(room.store.name, style = BcType.body14Regular, color = BcColor.Sub)
    SplitPriceCard(room.product)
    SplitCard {
        SplitLine("현재 모인 수량", "${room.collectedCount}/${room.totalCount}개")
        SplitProgressBar(room.collectedCount, room.totalCount)
        if (room.isFull) SplitFullLabel()
    }
    ScheduleCard(room)
    SplitDeliveryCard(room.deliveryFeePerMember)
}

/** 내 방 상세: 01_방장_방상세 / 04_참여자_방상세. */
@Composable
private fun ColumnScope.MyRoomDetail(room: SplitRoom) {
    Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
        Text(if (room.isHost) "방장" else "참여 중", style = BcType.caption12, color = BcColor.Primary)
        Text(room.title, style = BcType.title24, color = BcColor.Navy)
        Text(room.store.name, style = BcType.caption12, color = BcColor.Sub)
    }
    SplitCard {
        SplitInfoLine("현재 모인 수량", "${room.collectedCount}/${room.totalCount}개")
        SplitProgressBar(room.collectedCount, room.totalCount)
        if (room.isFull) SplitFullLabel()
    }
    SplitCard(info = true) {
        SplitInfoLine("내 소분 수량", "${room.myQuantity}개")
        SplitInfoLine("소분 단가", "${room.product.unitPrice.toWon()} / 개")
    }
    if (room.isFull) SplitNotice("모집 완료", "수량이 모두 모였어요. 이제 수량을 바꾸거나 참여를 취소할 수 없어요.")
    ScheduleCard(room)
}

/** 배달하는 날과 모집 마감. 다 모이지 않으면 서버가 방을 닫고 전액 환불한다. */
@Composable
private fun ScheduleCard(room: SplitRoom) = SplitCard {
    SplitLine("배달하는 날", checkoutDateLabel(room.deliveryDate))
    SplitLine("모집 마감", "${checkoutDateLabel(room.closesAt.toLocalDate())} %02d:%02d".format(room.closesAt.hour, room.closesAt.minute))
    if (!room.isFull) Text("마감까지 다 모이지 않으면 취소되고 전액 환불돼요.", style = BcType.caption12, color = BcColor.Sub)
}

/** 05_내수량수정 / 09_방장_내수량설정. 금액은 저장소가 준 값. */
@Composable
private fun ColumnScope.EditQuantityBody(room: SplitRoom, s: GroupBuyUiState, a: GroupBuyActions) {
    Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
        Text("나눠 살 수량을 바꿔요", style = BcType.title24, color = BcColor.Navy)
        Text(room.product.fullName, style = BcType.label14, color = BcColor.Navy)
    }
    SplitWideStepper(s.quantity, 1, room.maxMyQuantity, a.onQuantity)
    SplitCard {
        SplitInfoLine("소분 단가", "${room.product.unitPrice.toWon()} / 개")
        SplitInfoLine("상품 금액", s.quote?.itemsAmount?.toWon().orEmpty())
    }
    Text("확인 후에만 내 수량이 바뀌어요.", style = BcType.caption12, color = BcColor.Sub)
}

@Composable
private fun ColumnScope.QuantityBody(room: SplitRoom, s: GroupBuyUiState, a: GroupBuyActions) {
    SplitPriceCard(room.product)
    SplitQuantityStepper(s.quantity, room.remainingCount, onChange = a.onQuantity)
    s.quote?.let { SplitQuoteCard(it) }
    Text("집으로 배달해요.", style = BcType.body14Regular, color = BcColor.Sub)
}

@Composable
private fun ColumnScope.Missing(loading: Boolean, error: String?, a: GroupBuyActions) {
    if (loading) {
        if (error != null) ErrorBox(error, a.onRetryRooms) else LoadingBox()
        return
    }
    ContentState(BcIcons.warning, "방을 찾을 수 없어요", "방 목록에서 다시 골라 주세요")
}

// ---------------- 미리보기 ----------------

private val previewRooms = listOf(FakeGroupBuyData.ramenRoom, FakeGroupBuyData.yogurtRoom)

@Preview(showBackground = true, heightDp = 800, name = "접수된 방 상세")
@Composable
private fun PlacedDetailPreview() = ManagePreview(placedRoom, GroupBuyPage.Detail(1))

@Preview(showBackground = true, heightDp = 800, name = "01 방 목록")
@Composable
private fun RoomListPreview() = BigCartTheme { GroupBuyContent(GroupBuyUiState(), previewRooms, GroupBuyActions(), cartCount = 2) }

@Preview(showBackground = true, heightDp = 800, name = "방 목록 · 불러오는 중")
@Composable
private fun RoomListLoadingPreview() = BigCartTheme { GroupBuyContent(GroupBuyUiState(), null, GroupBuyActions()) }

@Preview(showBackground = true, heightDp = 800, name = "방 목록 · 오류")
@Composable
private fun RoomListErrorPreview() = BigCartTheme { GroupBuyContent(GroupBuyUiState(roomsError = "네트워크 연결을 확인해 주세요."), null, GroupBuyActions()) }

@Preview(showBackground = true, heightDp = 800, name = "방 목록 · 비어 있음")
@Composable
private fun RoomListEmptyPreview() = BigCartTheme { GroupBuyContent(GroupBuyUiState(), emptyList(), GroupBuyActions()) }

@Preview(showBackground = true, heightDp = 800, name = "02 매장 선택")
@Composable
private fun StoreSelectPreview() = BigCartTheme {
    GroupBuyContent(GroupBuyUiState(page = GroupBuyPage.StoreSelect, stores = FakeGroupBuyData.stores), previewRooms, GroupBuyActions())
}

@Preview(showBackground = true, heightDp = 900, name = "CreateCostco1")
@Composable
private fun CreatePreview() = BigCartTheme {
    val form = CreateForm("라면과 간식 나눠요", FakeGroupBuyData.costco, FakeGroupBuyData.ramen)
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
    val quote = FakeGroupBuyData.quote(FakeGroupBuyData.ramenRoom, 1)
    GroupBuyContent(GroupBuyUiState(page = GroupBuyPage.Quantity(1), quote = quote), previewRooms, GroupBuyActions())
}

@Preview(showBackground = true, heightDp = 800, name = "방 만들기 완료")
@Composable
private fun PublishedPreview() = BigCartTheme {
    GroupBuyContent(GroupBuyUiState(page = GroupBuyPage.Published(FakeGroupBuyData.ramenRoom)), previewRooms, GroupBuyActions())
}

private val hostRoom = FakeGroupBuyData.ramenRoom.copy(myOrderId = 5001, id = 9, title = "라면과 간식 나눠요", collectedCount = 1, isHost = true, myQuantity = 1)
private val joinedRoom = FakeGroupBuyData.ramenRoom.copy(myOrderId = 5000, collectedCount = 5, myQuantity = 1)
private val placedRoom = FakeGroupBuyData.ramenRoom.copy(collectedCount = 12, myQuantity = 8, myOrderId = 5000, status = SplitRoomStatus.FULL)
private val fullRoom = FakeGroupBuyData.ramenRoom.copy(collectedCount = 12, status = SplitRoomStatus.FULL)

@Composable
private fun ManagePreview(room: SplitRoom, page: GroupBuyPage, quote: SplitQuote? = null) = BigCartTheme {
    GroupBuyContent(GroupBuyUiState(page = page, quantity = quote?.quantity ?: 1, quote = quote), listOf(room), GroupBuyActions())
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
private fun EditQuantityPreview() = ManagePreview(joinedRoom, GroupBuyPage.EditQuantity(1), FakeGroupBuyData.quote(joinedRoom, 2))

@Preview(showBackground = true, name = "방 삭제 확인")
@Composable
private fun DeleteConfirmPreview() = BigCartTheme { SplitConfirmCard("방을 삭제할까요?", "삭제하면 소분 구매 방 목록에서 사라져요.", "삭제하기", danger = true, {}, {}) }
