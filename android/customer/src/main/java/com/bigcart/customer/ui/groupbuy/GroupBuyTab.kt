package com.bigcart.customer.ui.groupbuy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcFilledField
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSearchBar
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.ErrorBox
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.designsystem.toWon
import com.bigcart.customer.data.fake.FakeGroupBuyData
import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.data.groupbuy.SplitProduct
import com.bigcart.customer.data.groupbuy.SplitQuote
import com.bigcart.customer.data.groupbuy.SplitRoom
import com.bigcart.customer.data.groupbuy.SplitStore
import com.bigcart.customer.ui.auth.userMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/*
 * 하단 탭 "소분 구매"(피그마 2026-12-21 11_소분_구매와_장바구니).
 * 하단 탭이 계속 보이도록 방 목록 → 방 만들기(매장 선택 → 정보 입력 → 상품 추가 → 완료) / 방 상세 → 수량 선택을
 * 탭 안에서 바꿔 보여 준다. 금액(소분 단가·상품 금액·배달비·합계)은 저장소가 준 값만 표시한다.
 */

/** 탭 안의 화면. */
sealed interface GroupBuyPage {
    /** 01_방목록 */
    data object List : GroupBuyPage
    /** 02_방만들기_매장선택. [changing] 이면 방 만들기의 [매장 변경] 에서 연 것(뒤로 가면 방 만들기). */
    data class StoreSelect(val changing: Boolean = false) : GroupBuyPage
    /** CreateCostco0~2 */
    data object Create : GroupBuyPage
    /** PickCostcoFirst·More */
    data object Pick : GroupBuyPage
    /** PublishedCostco1·2 */
    data class Published(val room: SplitRoom) : GroupBuyPage
    /** 03_방상세_라면 / SimpleRoomBagel */
    data class Detail(val roomId: Long) : GroupBuyPage
    /** 04_수량선택_라면_1개 · RequestRamen2~8 / RequestBagel1~6. [fromCart] 면 장바구니 [수량 변경] 에서 연 것. */
    data class Quantity(val roomId: Long, val fromCart: Boolean = false) : GroupBuyPage
}

/** 방 만들기 입력값. */
data class CreateForm(
    val title: String = "",
    val store: SplitStore? = null,
    val products: kotlin.collections.List<SplitProduct> = emptyList(),
) {
    val canCreate: Boolean get() = store != null && products.isNotEmpty()
}

data class GroupBuyUiState(
    val page: GroupBuyPage = GroupBuyPage.List,
    val stores: kotlin.collections.List<SplitStore> = emptyList(),
    val form: CreateForm = CreateForm(),
    val query: String = "",
    val storesError: String? = null,
    /** 고른 매장에서 나눌 수 있는 상품 전체. */
    val products: kotlin.collections.List<SplitProduct> = emptyList(),
    val productsLoading: Boolean = false,
    val productsError: String? = null,
    val quantity: Int = 1,
    val quote: SplitQuote? = null,
    val busy: Boolean = false,
) {
    /** 상품 추가 목록: 이미 고른 상품을 빼고 검색어로 거른 것. */
    val candidates: kotlin.collections.List<SplitProduct> get() {
        val q = query.trim()
        return products.filter { p -> form.products.none { it.id == p.id } && p.fullName.contains(q, ignoreCase = true) }
    }
}

@HiltViewModel
class GroupBuyViewModel @Inject constructor(private val repo: GroupBuyRepository) : ViewModel() {
    private val _state = MutableStateFlow(GroupBuyUiState())
    val state = _state.asStateFlow()
    val rooms = repo.rooms.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    init { loadStores() }

    fun loadStores() {
        _state.update { it.copy(storesError = null) }
        viewModelScope.launch {
            repo.stores()
                .onSuccess { s -> _state.update { it.copy(stores = s) } }
                .onFailure { e -> _state.update { it.copy(storesError = e.userMessage()) } }
        }
    }

    private fun go(page: GroupBuyPage) = _state.update { it.copy(page = page) }

    // ---- 방 만들기 ----
    fun startCreate() = _state.update { it.copy(page = GroupBuyPage.StoreSelect(), form = CreateForm()) }
    fun changeStore() = go(GroupBuyPage.StoreSelect(changing = true))

    /** 매장을 바꾸면 그 매장 상품으로 다시 고른다. */
    fun selectStore(store: SplitStore) = _state.update {
        val keep = it.form.store?.id == store.id
        it.copy(
            page = GroupBuyPage.Create,
            form = it.form.copy(store = store, products = if (keep) it.form.products else emptyList()),
            products = if (keep) it.products else emptyList(),
        )
    }

    fun setTitle(t: String) = _state.update { it.copy(form = it.form.copy(title = t.take(MAX_TITLE))) }

    /** 상품 추가를 열고, 이 매장 상품을 아직 받지 않았으면 받는다(실패 화면의 [다시 시도]도 이것을 부른다). */
    fun openPick() {
        val storeId = _state.value.form.store?.id ?: return
        _state.update { it.copy(page = GroupBuyPage.Pick, query = "") }
        if (_state.value.products.isNotEmpty()) return
        _state.update { it.copy(productsLoading = true, productsError = null) }
        viewModelScope.launch {
            val result = repo.products(storeId)
            // 받는 사이 매장을 바꿨으면 버린다.
            _state.update { st ->
                if (st.form.store?.id != storeId) st
                else st.copy(productsLoading = false, products = result.getOrDefault(emptyList()), productsError = result.exceptionOrNull()?.userMessage())
            }
        }
    }

    fun search(q: String) = _state.update { it.copy(query = q) }

    /** 상품을 골라 방 만들기로 돌아간다(이미 고른 상품은 다시 넣지 않는다). */
    fun addProducts(products: kotlin.collections.List<SplitProduct>) = _state.update {
        val merged = (it.form.products + products).distinctBy { p -> p.id }
        it.copy(page = GroupBuyPage.Create, form = it.form.copy(products = merged))
    }

    fun create() {
        val f = _state.value.form
        val store = f.store ?: return
        if (!f.canCreate || _state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            repo.createRoom(f.title.trim(), store, f.products)
                .onSuccess { room -> go(GroupBuyPage.Published(room)) }
                .onFailure { e -> messages.tryEmit(e.message ?: "방을 만들지 못했어요.") }
            _state.update { it.copy(busy = false) }
        }
    }

    // ---- 방 상세 · 수량 ----
    fun openRoom(id: Long) = go(GroupBuyPage.Detail(id))

    /** [수량 고르기] 또는 장바구니 [수량 변경]. 장바구니에 같은 방이 담겨 있으면 그 수량부터. */
    fun openQuantity(roomId: Long, fromCart: Boolean = false) {
        val cart = repo.smallCart.value
        val start = if (cart?.room?.id == roomId) cart.quote.quantity else 1
        _state.update { it.copy(page = GroupBuyPage.Quantity(roomId, fromCart), quantity = start, quote = null) }
        requote(roomId, start)
    }

    fun setQuantity(q: Int) {
        val page = _state.value.page as? GroupBuyPage.Quantity ?: return
        _state.update { it.copy(quantity = q) }
        requote(page.roomId, q)
    }

    private fun requote(roomId: Long, q: Int) = viewModelScope.launch {
        repo.quote(roomId, q)
            .onSuccess { quote -> _state.update { if (it.quantity == q) it.copy(quote = quote) else it } }
            .onFailure { e -> messages.tryEmit(e.message ?: "금액을 불러오지 못했어요.") }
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
                .onFailure { e -> messages.tryEmit(e.message ?: "담지 못했어요.") }
            _state.update { it.copy(busy = false) }
        }
    }

    fun showList() = go(GroupBuyPage.List)

    /** 뒤로 가기. 탭 첫 화면(방 목록)이면 false. */
    fun back(): Boolean {
        when (val p = _state.value.page) {
            GroupBuyPage.List -> return false
            is GroupBuyPage.StoreSelect -> go(if (p.changing) GroupBuyPage.Create else GroupBuyPage.List)
            GroupBuyPage.Create -> go(GroupBuyPage.StoreSelect())
            GroupBuyPage.Pick -> go(GroupBuyPage.Create)
            is GroupBuyPage.Published -> go(GroupBuyPage.List)
            is GroupBuyPage.Detail -> go(GroupBuyPage.List)
            is GroupBuyPage.Quantity -> go(if (p.fromCart) GroupBuyPage.List else GroupBuyPage.Detail(p.roomId))
        }
        return true
    }

    private companion object { const val MAX_TITLE = 30 }
}

/**
 * 하단 탭 "소분 구매".
 * @param onSmallCart 수량 선택의 [소액 구매에 담기] 뒤 장바구니(소액 구매 탭)를 연다.
 * @param onExit 방 목록에서 뒤로 가기(홈 탭으로).
 * @param requestedRoomId 장바구니 [수량 변경] 처럼 밖에서 바로 열 방(수량 선택). 열고 나면 [onRoomConsumed].
 */
@Composable
fun GroupBuyTab(
    onSmallCart: () -> Unit,
    onExit: () -> Unit = {},
    requestedRoomId: Long? = null,
    onRoomConsumed: () -> Unit = {},
    vm: GroupBuyViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val rooms by vm.rooms.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.messages.collect { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() } }
    LaunchedEffect(requestedRoomId) {
        if (requestedRoomId != null) {
            vm.openQuantity(requestedRoomId, fromCart = true)
            onRoomConsumed()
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
            onSearch = vm::search,
            onAddProducts = vm::addProducts,
            onCreateRoom = vm::create,
            onShowList = vm::showList,
            onPickQuantity = { vm.openQuantity(it) },
            onQuantity = vm::setQuantity,
            onPutSmallCart = { vm.putSmallCart(onSmallCart) },
        ),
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
    val onSearch: (String) -> Unit = {},
    val onAddProducts: (List<SplitProduct>) -> Unit = {},
    val onCreateRoom: () -> Unit = {},
    val onShowList: () -> Unit = {},
    val onPickQuantity: (Long) -> Unit = {},
    val onQuantity: (Int) -> Unit = {},
    val onPutSmallCart: () -> Unit = {},
)

@Composable
fun GroupBuyContent(s: GroupBuyUiState, rooms: List<SplitRoom>, a: GroupBuyActions) {
    val page = s.page
    val title = when (page) {
        GroupBuyPage.List -> "소분 구매"
        is GroupBuyPage.StoreSelect, GroupBuyPage.Create -> "방 만들기"
        GroupBuyPage.Pick -> "상품 추가"
        is GroupBuyPage.Published -> "방 만들기 완료"
        is GroupBuyPage.Detail -> "방 상세"
        is GroupBuyPage.Quantity -> "소분 수량 선택"
    }
    val room = when (page) {
        is GroupBuyPage.Detail -> rooms.firstOrNull { it.id == page.roomId }
        is GroupBuyPage.Quantity -> rooms.firstOrNull { it.id == page.roomId }
        else -> null
    }
    Box(Modifier.fillMaxSize().background(BcColor.Background)) {
        Column(Modifier.fillMaxSize()) {
            DetailTopAppBar(title, a.onBack)
            if (page == GroupBuyPage.Pick) PickProducts(s, a, Modifier.weight(1f))
            else Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp),
                verticalArrangement = Arrangement.spacedBy(BcSpace.lg.dp),
            ) {
                when (page) {
                    GroupBuyPage.List -> RoomList(rooms, a)
                    is GroupBuyPage.StoreSelect -> StoreSelect(s.stores, s.storesError, s.form.store, a)
                    GroupBuyPage.Create -> CreateForm(s.form, a)
                    GroupBuyPage.Pick -> Unit
                    is GroupBuyPage.Published -> Published(page.room)
                    is GroupBuyPage.Detail -> room?.let { RoomDetail(it) } ?: Missing()
                    is GroupBuyPage.Quantity -> room?.let { QuantityBody(it, s, a) } ?: Missing()
                }
            }
            val wide = Modifier.fillMaxWidth()
            when (page) {
                GroupBuyPage.Create -> BottomActionBar {
                    BcButton(if (s.busy) "만드는 중…" else "방 만들기", a.onCreateRoom, wide, enabled = s.form.canCreate && !s.busy)
                }
                is GroupBuyPage.Published -> BottomActionBar { BcButton("방 목록 보기", a.onShowList, wide) }
                is GroupBuyPage.Detail -> if (room != null) BottomActionBar {
                    // 다 모인 방은 더 고를 수 없다.
                    if (room.remainingCount > 0) BcButton("수량 고르기", { a.onPickQuantity(room.id) }, wide)
                    else SplitDisabledBar("수량이 모두 모였어요")
                }
                is GroupBuyPage.Quantity -> if (room != null) BottomActionBar {
                    BcButton("소액 구매에 담기", a.onPutSmallCart, wide, enabled = s.quote != null && !s.busy)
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
}

// ---------------- 방 목록 ----------------

@Composable
private fun ColumnScope.RoomList(rooms: List<SplitRoom>, a: GroupBuyActions) {
    SplitHeadline("필요한 만큼 나눠 사요", "묶음 상품에서 필요한 개수만 골라요.")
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
            Text("${r.store.name} · ${r.memberCount}명 참여 중", style = BcType.body14Regular, color = BcColor.Sub)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(r.mainProduct.fullName, style = BcType.label14, color = BcColor.Text, modifier = Modifier.weight(1f))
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
private fun ColumnScope.StoreSelect(stores: List<SplitStore>, error: String?, current: SplitStore?, a: GroupBuyActions) {
    Text("어느 매장에서 살까요?", style = BcType.title20, color = BcColor.Navy)
    if (stores.isEmpty()) {
        if (error != null) ErrorBox(error, a.onRetryStores) else LoadingBox()
    }
    stores.forEach { store ->
        val selected = store.id == current?.id
        val shape = RoundedCornerShape(BcRadius.card.dp)
        Text(
            store.name,
            style = BcType.body15Medium,
            color = if (selected) BcColor.Primary else BcColor.Navy,
            modifier = Modifier.fillMaxWidth().clip(shape)
                .background(if (selected) BcColor.InfoSurface else BcColor.Surface)
                .border(1.dp, if (selected) BcColor.Primary else BcColor.Surface, shape)
                .clickable(onClickLabel = "${store.name} 고르기") { a.onSelectStore(store) }
                .padding(BcSpace.lg.dp),
        )
    }
}

@Composable
private fun ColumnScope.CreateForm(f: CreateForm, a: GroupBuyActions) {
    BcFilledField(f.title, a.onTitle, label = "방 제목")
    SplitCard {
        SplitLine("구매 매장", f.store?.name.orEmpty())
        BcButton("매장 변경", a.onChangeStore, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
    }
    Text("나눌 상품", style = BcType.title20, color = BcColor.Navy)
    if (f.products.isEmpty()) {
        Text("상품을 추가하면 방을 만들 수 있어요.", style = BcType.body14Regular, color = BcColor.Sub)
    }
    f.products.forEach { p -> SplitLine(p.fullName, p.bundlePrice.toWon()) }
    BcButton("＋ 상품 추가", a.onOpenPick, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
    SplitDeliveryCard(FakeGroupBuyData.DELIVERY_FEE_PER_MEMBER)
}

/** 상품 추가. 상품이 수백 개라 검색 칸만 고정하고 목록은 LazyColumn 으로 그린다. */
@Composable
private fun PickProducts(s: GroupBuyUiState, a: GroupBuyActions, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Text(s.form.store?.name.orEmpty(), style = BcType.title20, color = BcColor.Navy)
        Text("여러 개씩 묶인 상품(예: 120g x 30개)만 나눌 수 있어요.", style = BcType.body14Regular, color = BcColor.Sub)
        BcSearchBar(s.query, a.onSearch, onSearch = { a.onSearch(s.query) }, placeholder = "상품 이름을 입력해 주세요")
        val list = s.candidates
        when {
            s.productsLoading -> LoadingBox()
            s.productsError != null -> ErrorBox(s.productsError, a.onOpenPick)
            list.isEmpty() -> Text(
                if (s.query.isBlank()) "더 고를 상품이 없어요." else "검색 결과가 없어요.",
                style = BcType.body14Regular, color = BcColor.Sub,
            )
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                items(list, key = { it.id }) { p -> PickRow(p) { a.onAddProducts(listOf(p)) } }
            }
        }
    }
}

@Composable
private fun PickRow(p: SplitProduct, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.button.dp)).background(BcColor.Surface)
            .clickable(onClickLabel = "${p.fullName} 추가", onClick = onClick).padding(BcSpace.lg.dp),
        horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(p.fullName, style = BcType.label14, color = BcColor.Text, modifier = Modifier.weight(1f))
        Text(p.bundlePrice.toWon(), style = BcType.body14Regular, color = BcColor.Primary)
    }
}

@Composable
private fun ColumnScope.Published(room: SplitRoom) {
    NoticeCard("소분 구매 방을 만들었어요", room.store.name, NoticeTone.Success)
    SplitCard {
        SplitLine("방 제목", room.title)
        SplitLine("나눌 상품", "${room.products.size}종")
    }
}

// ---------------- 방 상세 · 수량 선택 ----------------

@Composable
private fun ColumnScope.RoomDetail(room: SplitRoom) {
    Text(room.store.name, style = BcType.body14Regular, color = BcColor.Sub)
    SplitPriceCard(room.mainProduct)
    SplitCard {
        SplitLine("현재 모인 수량", "${room.collectedCount}/${room.totalCount}개")
        SplitProgressBar(room.collectedCount, room.totalCount)
    }
    // 방에 상품이 여럿이면 함께 나누는 상품도 보여 준다(수량 선택은 첫 상품 기준, 확인 필요).
    if (room.products.size > 1) {
        SplitCard {
            Text("함께 나누는 상품", style = BcType.label14, color = BcColor.Navy)
            room.products.drop(1).forEach { SplitLine(it.fullName, it.bundlePrice.toWon(), bold = false) }
        }
    }
    SplitDeliveryCard(room.deliveryFeePerMember)
}

@Composable
private fun ColumnScope.QuantityBody(room: SplitRoom, s: GroupBuyUiState, a: GroupBuyActions) {
    SplitPriceCard(room.mainProduct)
    SplitQuantityStepper(s.quantity, room.remainingCount, onChange = a.onQuantity)
    s.quote?.let { SplitQuoteCard(it) }
    Text("집으로 배달해요.", style = BcType.body14Regular, color = BcColor.Sub)
}

@Composable
private fun ColumnScope.Missing() {
    ContentState(BcIcons.warning, "방을 찾을 수 없어요", "방 목록에서 다시 골라 주세요")
}

// ---------------- 미리보기 ----------------

private val previewRooms = listOf(FakeGroupBuyData.ramenRoom, FakeGroupBuyData.yogurtRoom)

@Preview(showBackground = true, heightDp = 800, name = "01 방 목록")
@Composable
private fun RoomListPreview() = BigCartTheme { GroupBuyContent(GroupBuyUiState(), previewRooms, GroupBuyActions()) }

@Preview(showBackground = true, heightDp = 800, name = "02 매장 선택")
@Composable
private fun StoreSelectPreview() = BigCartTheme {
    GroupBuyContent(GroupBuyUiState(page = GroupBuyPage.StoreSelect(), stores = FakeGroupBuyData.stores), previewRooms, GroupBuyActions())
}

@Preview(showBackground = true, heightDp = 900, name = "CreateCostco1")
@Composable
private fun CreatePreview() = BigCartTheme {
    val form = CreateForm("라면과 간식 나눠요", FakeGroupBuyData.costco, listOf(FakeGroupBuyData.ramen))
    GroupBuyContent(GroupBuyUiState(page = GroupBuyPage.Create, form = form), previewRooms, GroupBuyActions())
}

private fun pickState(loading: Boolean = false, error: String? = null) = GroupBuyUiState(
    page = GroupBuyPage.Pick, form = CreateForm(store = FakeGroupBuyData.costco),
    products = if (loading || error != null) emptyList() else FakeGroupBuyData.products, productsLoading = loading, productsError = error,
)

@Preview(showBackground = true, heightDp = 800, name = "상품 추가")
@Composable
private fun PickPreview() = BigCartTheme { GroupBuyContent(pickState(), previewRooms, GroupBuyActions()) }

@Preview(showBackground = true, heightDp = 800, name = "상품 추가 · 불러오는 중")
@Composable
private fun PickLoadingPreview() = BigCartTheme { GroupBuyContent(pickState(loading = true), previewRooms, GroupBuyActions()) }

@Preview(showBackground = true, heightDp = 800, name = "상품 추가 · 오류")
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
