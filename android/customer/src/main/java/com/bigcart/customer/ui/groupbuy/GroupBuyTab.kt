package com.bigcart.customer.ui.groupbuy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.ScrollState
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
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
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcChip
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
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.SplitRoomStatus
import com.bigcart.core.util.PlainTextRule
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.fake.FakeGroupBuyData
import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.data.groupbuy.MAX_SPLIT_PRODUCTS
import com.bigcart.customer.data.groupbuy.MoreRooms
import com.bigcart.customer.data.groupbuy.SplitProduct
import com.bigcart.customer.data.groupbuy.SplitQuote
import com.bigcart.customer.data.groupbuy.SplitRoom
import com.bigcart.customer.data.groupbuy.SplitRoomItem
import com.bigcart.customer.data.groupbuy.SplitStore
import com.bigcart.customer.ui.auth.userMessage
import com.bigcart.customer.ui.order.OrderDetailViewModel
import com.bigcart.customer.ui.order.checkoutDateLabel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId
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

/** 수량을 고르는 화면이면 그 방. */
private val GroupBuyPage.quantityRoomId: Long? get() = when (this) {
    is GroupBuyPage.Quantity -> roomId
    is GroupBuyPage.EditQuantity -> roomId
    else -> null
}

/** 방 관리 확인 창: 07_수정확인 / 02_방장_방삭제_확인. 참여 취소는 시안에 없어 같은 모양으로 더했다. */
enum class GroupBuyConfirm { EditQuantity, DeleteRoom, Leave }

/** 방 목록 위의 걸러 보기. */
enum class RoomFilter(val label: String) { All("전체"), Mine("내가 속한 방"), Recruiting("모집 중인 방") }

/** 방 카드 오른쪽 위에 보이는 모집 상태. 서버 상태와 모집 마감 시각을 그대로 옮긴 것이다. */
enum class RoomBadge(val label: String) { Recruiting("모집 중"), Full("모집 완료"), Closed("모집 마감"), Canceled("취소됨") }

private fun seoulNow() = LocalDateTime.now(ZoneId.of("Asia/Seoul"))

fun SplitRoom.badge(now: LocalDateTime = seoulNow()): RoomBadge = when {
    status == SplitRoomStatus.CANCELED -> RoomBadge.Canceled
    isFull -> RoomBadge.Full
    isRecruiting(now) -> RoomBadge.Recruiting
    else -> RoomBadge.Closed
}

/** [filter] 에 맞는 방만 서버가 준 순서 그대로 남긴다. */
fun kotlin.collections.List<SplitRoom>.filteredBy(filter: RoomFilter, now: LocalDateTime = seoulNow()): kotlin.collections.List<SplitRoom> = when (filter) {
    RoomFilter.All -> this
    RoomFilter.Mine -> filter { it.isMine }
    RoomFilter.Recruiting -> filter { it.isRecruiting(now) }
}

/** [filter] 로 걸러 본 목록 뒤에 아직 받지 않은 방이 있을 수 있는지. 내 방은 첫 묶음에 모두 온다. */
fun MoreRooms.hasMoreFor(filter: RoomFilter): Boolean = when (filter) {
    RoomFilter.All -> this != MoreRooms.None
    RoomFilter.Mine -> false
    RoomFilter.Recruiting -> this == MoreRooms.Recruiting
}

/** 방 만들기 입력값. */
data class CreateForm(
    val title: String = "",
    val store: SplitStore? = null,
    /** 고른 순서. [MAX_SPLIT_PRODUCTS] 개까지. */
    val products: kotlin.collections.List<SplitProduct> = emptyList(),
    /** 방장이 방을 만들면서 고른 내 수량(상품 id → 1부터). 고르지 않은 상품은 없다. */
    val myQuantities: Map<Long, Int> = emptyMap(),
) {
    val canCreate: Boolean get() = store != null && products.isNotEmpty()
    val canAddProduct: Boolean get() = store != null && products.size < MAX_SPLIT_PRODUCTS
}

data class GroupBuyUiState(
    val page: GroupBuyPage = GroupBuyPage.List,
    /** 방 목록에서 고른 걸러 보기. 방에 들어갔다 나와도 그대로 둔다. */
    val filter: RoomFilter = RoomFilter.All,
    val stores: kotlin.collections.List<SplitStore> = emptyList(),
    val form: CreateForm = CreateForm(),
    /** 상품 추가의 검색 칸에 적은 글자. 돋보기를 눌러야 [searched] 가 되어 목록이 걸러진다. */
    val query: String = "",
    val searched: String = "",
    val storesError: String? = null,
    /** 방 목록을 한 번도 받지 못했을 때의 이유. */
    val roomsError: String? = null,
    /** 방 목록 끝에서 다음 묶음을 받는 중. */
    val loadingMoreRooms: Boolean = false,
    /** 다음 묶음을 못 받았다. [방 더 보기]로 다시 시도한다. */
    val moreRoomsFailed: Boolean = false,
    /** 나눌 수 있는 상품 전체(서버가 고른 것). */
    val products: kotlin.collections.List<SplitProduct> = emptyList(),
    val productsLoading: Boolean = false,
    val productsError: String? = null,
    /** 수량 선택·내 수량 수정에서 고른 개수(상품 id → 1부터). 고르지 않은 상품은 없다. */
    val quantities: Map<Long, Int> = emptyMap(),
    val quote: SplitQuote? = null,
    val confirm: GroupBuyConfirm? = null,
    val busy: Boolean = false,
) {
    /** 상품 목록: 이미 고른 상품을 빼고 검색어로 거른 것. */
    val candidates: kotlin.collections.List<SplitProduct> get() {
        return products.filter { p -> form.products.none { it.id == p.id } && p.fullName.contains(searched, ignoreCase = true) }
    }
    /**
     * 담거나 바꿀 수 있다. 수량을 바꾼 뒤 새 금액을 기다리는 동안에도 켜 두어 버튼이 깜빡이지 않게 한다.
     * 금액과 남은 수량은 담기·수정 요청에서 서버가 다시 확인한다.
     */
    val canSubmit: Boolean get() = quantities.isNotEmpty() && quote != null && !busy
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
    /** 방 목록 뒤에 더 받을 방이 있는지. */
    val moreRooms = repo.moreRooms
    /** 오른쪽 위 장바구니 배지. 홈·카테고리·마이 탭과 같은 장바구니 저장소를 봐서 어느 탭에서나 숫자가 같다. */
    val cartCount = cart.items.map { list -> list.sumOf { it.quantity } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)
    private var quoteJob: Job? = null
    /** 방 목록을 다시 받아 달라는 요청. 받는 사이 여러 번 요청해도 끝난 뒤 한 번만 더 받는다. */
    private val roomsRequests = Channel<Unit>(Channel.CONFLATED)

    init {
        loadStores()
        // 방 목록은 여기서만 하나씩 받는다. 함께 받으면 먼저 보낸 요청의 예전 목록이 늦게 와서 새 목록을 덮어쓸 수 있다.
        viewModelScope.launch {
            for (request in roomsRequests) {
                val error = repo.refreshRooms().exceptionOrNull()?.userMessage()
                _state.update { it.copy(roomsError = error) }
            }
        }
        // 방이 다 차거나 취소되면 주문 알림이 온다. 어느 방인지는 알림에 없어 목록을 다시 받는다.
        viewModelScope.launch { FcmEventBus.events.collect { refreshRooms() } }
        // 수량을 고르는 사이 다른 사람이 참여해 남은 수량이 줄거나 모집이 끝날 수 있다. 내 요청으로 바뀐 것은 그 요청이 끝난 뒤 처리한다.
        viewModelScope.launch { repo.rooms.collect { if (!_state.value.busy) followRoom() } }
    }

    /** 방 목록을 다시 받게 요청한다. 이미 보여 준 목록이 있으면 실패해도 그대로 둔다. */
    fun refreshRooms() {
        roomsRequests.trySend(Unit)
    }

    /** 방 목록 끝에 닿았을 때 다음 묶음을 받아 붙인다. 받는 중이면 다시 부르지 않는다. */
    fun loadMoreRooms() {
        if (_state.value.loadingMoreRooms) return
        _state.update { it.copy(loadingMoreRooms = true, moreRoomsFailed = false) }
        viewModelScope.launch {
            val failed = repo.loadMoreRooms().isFailure
            _state.update { it.copy(loadingMoreRooms = false, moreRoomsFailed = failed) }
        }
    }

    /** 오류 화면의 [다시 시도]. 누른 것이 보이게 불러오는 중으로 바꾼다. 저절로 다시 받을 때는 오류 화면이 깜빡이지 않게 그대로 둔다. */
    fun retryRooms() {
        _state.update { it.copy(roomsError = null) }
        refreshRooms()
    }

    /**
     * 탭이 보이는 동안 다른 폰에서 바뀐 방을 따라간다. 내가 있는 방(방장이거나 참여한 방)이 바뀌었다는 FCM 신호가 오면 바로,
     * 내가 없는 방과 신호가 늦거나 오지 않은 때는 주문 상세처럼 10초마다 다시 받는다. 화면이 가려지면 호출한 쪽이 취소한다.
     * 목록 응답에 방마다 상품과 내 수량이 들어 있어 방 상세와 수량 화면도 함께 바뀐다.
     */
    suspend fun refreshWhileVisible() = coroutineScope {
        launch { FcmEventBus.splitRoomChanges.collect { refreshRooms() } }
        while (true) {
            delay(OrderDetailViewModel.POLL_INTERVAL_MS)
            refreshRooms()
        }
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

    fun setFilter(filter: RoomFilter) = _state.update { it.copy(filter = filter) }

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

    /** 상품을 더하고 방 만들기로 돌아간다. */
    fun pickProduct(product: SplitProduct) = _state.update {
        val products = if (it.form.canAddProduct) (it.form.products + product).distinctBy { p -> p.id } else it.form.products
        it.copy(page = GroupBuyPage.Create, form = it.form.copy(products = products))
    }

    fun removeProduct(product: SplitProduct) = _state.update {
        it.copy(form = it.form.copy(products = it.form.products - product, myQuantities = it.form.myQuantities - product.id))
    }

    /** 방 만들기에서 방장이 고르는 내 수량. [q] 가 0 이면 그 상품은 고르지 않고, 묶음 수량보다 크면 묶음 수량으로 낮춘다. */
    fun setCreateQuantity(productId: Long, q: Int) = _state.update { s ->
        val product = s.form.products.firstOrNull { it.id == productId } ?: return@update s
        val quantity = q.coerceIn(0, product.bundleCount)
        val quantities = s.form.myQuantities.let { if (quantity > 0) it + (productId to quantity) else it - productId }
        s.copy(form = s.form.copy(myQuantities = quantities))
    }

    /**
     * 방을 만든다. 방장이 내 수량을 골랐으면 그 수량을 소액 구매에 담고 [onSmallCart] 로 장바구니를 연다.
     * 내 수량은 참여와 같이 배송지와 결제가 있어야 확정된다. 담지 못하면 방은 만들어진 채로 완료 화면을 보여 준다.
     */
    fun create(onSmallCart: () -> Unit = {}) {
        val f = _state.value.form
        val store = f.store ?: return
        if (f.products.isEmpty() || _state.value.busy) return
        // 제목은 방이 다 찼을 때 다른 참여자의 알림에 들어가서 서버가 줄바꿈과 보이지 않는 글자를 거절한다(INVALID_INPUT).
        // 서버 오류는 어느 칸 때문인지 알려 주지 못해 보내기 전에 먼저 본다.
        val title = f.title.trim()
        if (!PlainTextRule.isPlain(title)) {
            messages.tryEmit(TITLE_CHARACTER_MESSAGE)
            return
        }
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            repo.createRoom(title, store.id, f.products.map { it.id })
                .onSuccess { room ->
                    refreshRooms()
                    if (f.myQuantities.isEmpty()) go(GroupBuyPage.Published(room))
                    else repo.putSmallCart(room.id, f.myQuantities)
                        .onSuccess {
                            go(GroupBuyPage.Detail(room.id))
                            messages.tryEmit("방을 만들었어요. 결제하면 내 수량이 확정돼요.")
                            onSmallCart()
                        }
                        .onFailure { e ->
                            go(GroupBuyPage.Published(room))
                            messages.tryEmit(e.userMessage())
                        }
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

    /** [수량 고르기] 또는 장바구니 [수량 변경]. 장바구니에 같은 방이 담겨 있으면 그 수량부터, 상품이 하나뿐인 방은 1개부터. */
    fun openQuantity(roomId: Long, fromCart: Boolean = false) {
        val cart = repo.smallCart.value
        val only = repo.rooms.value?.firstOrNull { it.id == roomId }?.items?.singleOrNull()
        val start = when {
            cart?.room?.id == roomId -> cart.quote.quantities
            only != null -> mapOf(only.product.id to 1)
            else -> emptyMap()
        }
        _state.update { it.copy(page = GroupBuyPage.Quantity(roomId, fromCart), quantities = start, quote = null) }
        reloadRoom(roomId)
        if (!followRoom()) requote(roomId, start)
    }

    /** [q] 가 0 이면 그 상품은 사지 않는다. 고를 수 있는 수량보다 크면 최대 수량으로 낮춘다. */
    fun setQuantity(productId: Long, q: Int) {
        val roomId = _state.value.page.quantityRoomId ?: return
        val quantities = _state.value.quantities.let { if (q > 0) it + (productId to q) else it - productId }
        // 모두 0 이면 물어볼 금액이 없다.
        _state.update { it.copy(quantities = quantities, quote = it.quote.takeIf { quantities.isNotEmpty() }) }
        if (!followRoom()) requote(roomId, quantities)
    }

    /** 수량을 고르는 화면을 지금 방 상태에 맞춘다. 모집이 끝났으면 방 상세로 가고, 아니면 [fitQuantities]. 바꾼 것이 있으면 true. */
    private fun followRoom(): Boolean {
        val roomId = _state.value.page.quantityRoomId ?: return false
        val room = repo.rooms.value?.firstOrNull { it.id == roomId }
        if (room == null) {
            ask(null) // 방이 없어졌으면 화면이 "방을 찾을 수 없어요"로 바뀐다. 수정할 방이 없는 확인 창도 닫는다.
            return false
        }
        if (room.isRecruiting()) return fitQuantities()
        showClosed(roomId)
        return true
    }

    /** 수량을 고르던 방의 모집이 끝났다. 더 고를 수 없으니 방 상세를 열고 한 번만 알린다. */
    private fun showClosed(roomId: Long) {
        if (_state.value.page.quantityRoomId != roomId) return // 이미 옮겼다.
        quoteJob?.cancel()
        _state.update { it.copy(page = GroupBuyPage.Detail(roomId), confirm = null) }
        messages.tryEmit(ApiErrorCode.SPLIT_ROOM_CLOSED.message)
    }

    /**
     * 고른 수량이 고를 수 있는 수량보다 많으면 최대 수량으로 낮추고 한 번만 알린다. 낮췄으면 true.
     * 넘친 수량을 그대로 두면 수량을 바꿀 때마다 서버가 거절해 같은 안내가 반복된다.
     * 수정 확인 창이 떠 있었으면 닫는다. 창의 수량이 저절로 바뀌면 확인한 것과 다른 수량으로 수정될 수 있다.
     */
    private fun fitQuantities(): Boolean {
        val s = _state.value
        val (roomId, max) = when (val page = s.page) {
            is GroupBuyPage.Quantity -> page.roomId to SplitRoomItem::remainingCount
            is GroupBuyPage.EditQuantity -> page.roomId to SplitRoomItem::maxMyQuantity
            else -> return false
        }
        val over = repo.rooms.value?.firstOrNull { it.id == roomId }?.items.orEmpty().filter { (s.quantities[it.product.id] ?: 0) > max(it) }
        if (over.isEmpty()) return false
        val quantities = (s.quantities + over.associate { it.product.id to max(it) }).filterValues { it > 0 }
        _state.update { it.copy(quantities = quantities, quote = it.quote.takeIf { quantities.isNotEmpty() }, confirm = null) }
        val only = over.singleOrNull()
        messages.tryEmit(
            when {
                only == null -> "남은 수량에 맞춰 고른 수량을 줄였어요."
                max(only) == 0 -> "${only.product.name} 상품은 다 모여서 고를 수 없어요."
                else -> "${only.product.name} 상품은 최대 ${max(only)}개까지 고를 수 있어요."
            },
        )
        requote(roomId, quantities)
        return true
    }

    /** [quantities] 로 보낸 요청이 실패했다. 남은 수량을 넘겼거나 모집이 끝났으면 방을 다시 받아 [followRoom] 의 안내만 보여 준다. */
    private suspend fun quantityFailed(roomId: Long, quantities: Map<Long, Int>, e: Throwable) {
        when ((e as? ApiException)?.code) {
            ApiErrorCode.SPLIT_ROOM_CLOSED -> {
                repo.room(roomId)
                showClosed(roomId)
                return
            }
            ApiErrorCode.SPLIT_QUANTITY_EXCEEDED -> {
                if (_state.value.quantities != quantities) return // 그사이 수량이 바뀌어 지난 요청이다.
                repo.room(roomId)
                if (followRoom() || _state.value.quantities != quantities || _state.value.page.quantityRoomId != roomId) return
            }
            else -> Unit
        }
        messages.tryEmit(e.userMessage())
    }

    /** 고른 수량의 금액을 서버에 묻는다. −, + 를 이어서 누르는 동안은 기다렸다가 마지막 수량만 묻는다. */
    private fun requote(roomId: Long, quantities: Map<Long, Int>) {
        quoteJob?.cancel()
        if (quantities.isEmpty()) return
        quoteJob = viewModelScope.launch {
            if (_state.value.quote != null) delay(QUOTE_DELAY_MS) // 보여 줄 금액이 없으면 바로 묻는다.
            repo.quote(roomId, quantities)
                .onSuccess { quote -> _state.update { if (it.quantities == quantities) it.copy(quote = quote) else it } }
                .onFailure { e -> quantityFailed(roomId, quantities, e) }
        }
    }

    /** [소액 구매에 담기]: 담고 장바구니(소액 구매 탭)를 연다. 탭은 방 상세로 돌려 둔다. */
    fun putSmallCart(onDone: () -> Unit) {
        val page = _state.value.page as? GroupBuyPage.Quantity ?: return
        if (_state.value.busy) return
        val quantities = _state.value.quantities
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            repo.putSmallCart(page.roomId, quantities)
                .onSuccess {
                    go(GroupBuyPage.Detail(page.roomId))
                    onDone()
                }
                .onFailure { e -> quantityFailed(page.roomId, quantities, e) }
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
        _state.update { it.copy(page = GroupBuyPage.EditQuantity(room.id), quantities = room.myQuantities, quote = null) }
        requote(room.id, room.myQuantities)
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
                GroupBuyConfirm.EditQuantity -> repo.changeMyQuantity(roomId, s.quantities).onSuccess { go(GroupBuyPage.Detail(roomId)) }
                GroupBuyConfirm.DeleteRoom -> repo.deleteRoom(roomId).onSuccess { go(GroupBuyPage.List) }
                GroupBuyConfirm.Leave -> repo.leave(roomId)
            }.onSuccess {
                refreshRooms() // 바꾸기 전에 받기 시작한 목록이 늦게 와도, 바꾼 뒤에 받은 목록이 마지막에 남는다.
            }.onFailure { e ->
                if (confirm == GroupBuyConfirm.EditQuantity) quantityFailed(roomId, s.quantities, e) else messages.tryEmit(e.userMessage())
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

    private companion object {
        const val MAX_TITLE = 30
        const val TITLE_CHARACTER_MESSAGE = "방 제목에 쓸 수 없는 글자가 있어요. 보이지 않는 글자나 줄바꿈은 빼 주세요."
        const val QUOTE_DELAY_MS = 300L
    }
}

/**
 * 하단 탭 "소분 구매".
 * @param onSmallCart 수량 선택의 [소액 구매에 담기] 뒤 장바구니(소액 구매 탭)를 연다.
 * @param onCart 오른쪽 위 장바구니 아이콘. 다른 탭과 같은 장바구니를 연다.
 * @param onSplitOrder 접수된 내 방의 [배달 과정 보기].
 * @param onExit 방 목록에서 뒤로 가기(홈 탭으로).
 * @param joinedRoomId 소액 주문서에서 결제한 방(참여 완료). 열고 나면 [onJoinedConsumed].
 * @param listRequested 하단 탭을 눌러 들어왔다. 보던 화면 대신 방 목록을 연다. 열고 나면 [onListConsumed].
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
    listRequested: Boolean = false,
    onListConsumed: () -> Unit = {},
    vm: GroupBuyViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val cartCount by vm.cartCount.collectAsStateWithLifecycle()
    val rooms by vm.rooms.collectAsStateWithLifecycle()
    val moreRooms by vm.moreRooms.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshRooms() } // 탭을 다시 열거나 앱으로 돌아오면 다시 받는다.
    // 화면이 보이는 동안만 다른 폰에서 바뀐 방을 따라간다. 다른 탭·백그라운드로 가면 멈추고 돌아오면 다시 시작한다.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(vm, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) { vm.refreshWhileVisible() }
    }
    LaunchedEffect(Unit) { vm.messages.collect { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() } }
    LaunchedEffect(listRequested) {
        if (listRequested) {
            vm.showList()
            onListConsumed()
        }
    }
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
    // 목록으로 바뀌기 전의 안쪽 화면이 잠깐 비치지 않게 한다.
    if (listRequested && s.page != GroupBuyPage.List) return
    GroupBuyContent(
        s, rooms,
        GroupBuyActions(
            onBack = { if (!vm.back()) onExit() },
            onRoom = vm::openRoom,
            onFilter = vm::setFilter,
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
            onRetryRooms = vm::retryRooms,
            onLoadMoreRooms = vm::loadMoreRooms,
            onCreateRoom = { vm.create(onSmallCart) },
            onCreateQuantity = vm::setCreateQuantity,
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
        moreRooms = moreRooms,
    )
}

/** 화면 버튼 묶음(미리보기에서는 비워 둔다). */
data class GroupBuyActions(
    val onBack: () -> Unit = {},
    val onRoom: (Long) -> Unit = {},
    val onFilter: (RoomFilter) -> Unit = {},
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
    val onRetryRooms: () -> Unit = {},
    val onLoadMoreRooms: () -> Unit = {},
    val onCreateRoom: () -> Unit = {},
    val onCreateQuantity: (productId: Long, quantity: Int) -> Unit = { _, _ -> },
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
fun GroupBuyContent(
    s: GroupBuyUiState,
    rooms: List<SplitRoom>?,
    a: GroupBuyActions,
    cartCount: Int = 0,
    /** 방 목록 뒤에 더 받을 방이 있는지. */
    moreRooms: MoreRooms = MoreRooms.None,
) {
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
    // 떠 있는 하단 탭 바 높이. 아래 버튼이 있는 화면은 버튼을 탭 바 위에 두고, 없는 화면은 목록이 탭 바 밑으로 지나가게 끝에 여백만 준다.
    val navInset = com.bigcart.core.designsystem.LocalBottomNavInset.current
    val hasActions = when (page) {
        GroupBuyPage.Create, is GroupBuyPage.Published -> true
        is GroupBuyPage.Detail, is GroupBuyPage.Joined, is GroupBuyPage.EditQuantity, is GroupBuyPage.Quantity -> room != null
        else -> false
    }
    val listEnd = if (hasActions) 0.dp else navInset
    Box(Modifier.fillMaxSize().background(BcColor.Background)) {
        Column(Modifier.fillMaxSize().padding(bottom = if (hasActions) navInset else 0.dp)) {
            DetailTopAppBar(title, a.onBack, actions = { CartIconButton(cartCount, a.onCart) }, titleColor = BcColor.Navy)
            if (page == GroupBuyPage.Pick) PickProducts(s, a, Modifier.weight(1f))
            // 방 목록이 끝까지 내려갔는지 보려고 스크롤 상태를 꺼내 둔다.
            val scroll = if (page == GroupBuyPage.Pick) null else rememberScrollState()
            if (scroll != null) Column(
                Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp).padding(bottom = listEnd),
                verticalArrangement = Arrangement.spacedBy(BcSpace.lg.dp),
            ) {
                when (page) {
                    GroupBuyPage.List -> RoomList(rooms, s, moreRooms, scroll, a)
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
                    BcButton(if (s.busy) "만드는 중…" else if (s.form.myQuantities.isEmpty()) "방 만들기" else "방 만들고 내 수량 담기", a.onCreateRoom, wide, enabled = s.form.canCreate && !s.busy)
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
                                // 방장은 참여를 취소할 수 없다(서버도 거절). 다른 참여자가 없을 때 [방 삭제] 로만 빠진다.
                                if (!room.isHost) BcButton("참여 취소", { a.onAsk(GroupBuyConfirm.Leave) }, wide, type = BcButtonType.Secondary, enabled = !s.busy)
                            } else BcButton("내 수량 설정", { a.onPickQuantity(room.id) }, wide, enabled = !s.busy)
                            if (room.isHost) BcButton("방 삭제", { a.onAsk(GroupBuyConfirm.DeleteRoom) }, wide, type = BcButtonType.Error, enabled = !s.busy)
                        }
                        else -> BcButton("수량 고르기", { a.onPickQuantity(room.id) }, wide)
                    }
                }
                is GroupBuyPage.Joined -> if (room != null) BottomActionBar(BcSpace.lg) { BcButton("내가 참여한 방 보기", { a.onRoom(room.id) }, wide) }
                is GroupBuyPage.EditQuantity -> if (room != null) BottomActionBar(BcSpace.lg) {
                    BcButton("확인", { a.onAsk(GroupBuyConfirm.EditQuantity) }, wide, enabled = s.canSubmit)
                }
                is GroupBuyPage.Quantity -> if (room != null) BottomActionBar(BcSpace.lg) {
                    BcButton("소액 구매에 담기", a.onPutSmallCart, wide, enabled = s.canSubmit)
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
                modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = navInset).padding(BcSpace.lg.dp),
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
            SplitConfirmDialog("수정하시겠습니까?", "소분 수량을 ${room?.pickedText(s.quantities).orEmpty()}로 수정해요.", "수정하기", danger = false, close, a.onConfirmed)
        null -> Unit
    }
}

/** "매운라면 2개, 무가당 그릭요거트 1개" */
private fun SplitRoom.pickedText(quantities: Map<Long, Int>) =
    items.mapNotNull { item -> quantities[item.product.id]?.let { "${item.product.name} ${it}개" } }.joinToString(", ")

// ---------------- 방 목록 ----------------

@Composable
private fun ColumnScope.RoomList(rooms: List<SplitRoom>?, s: GroupBuyUiState, moreRooms: MoreRooms, scroll: ScrollState, a: GroupBuyActions) {
    val filter = s.filter
    val error = s.roomsError
    SplitHeadline("필요한 만큼 나눠 사요", "묶음 상품에서 필요한 개수만 골라요.")
    if (rooms == null) {
        if (error != null) ErrorBox(error, a.onRetryRooms) else LoadingBox()
        return
    }
    if (rooms.isEmpty()) {
        ContentState(BcIcons.box, "아직 열린 방이 없어요", "＋ 버튼으로 방을 만들어 보세요")
        return
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
        RoomFilter.entries.forEach { f ->
            // 아직 다 받지 않았으면 지금까지 받은 수에 + 를 붙인다.
            val more = if (moreRooms.hasMoreFor(f)) "+" else ""
            BcChip("${f.label} ${rooms.filteredBy(f).size}$more", selected = f == filter, onClick = { a.onFilter(f) })
        }
    }
    val shown = rooms.filteredBy(filter)
    val hasMore = moreRooms.hasMoreFor(filter)
    if (shown.isEmpty() && !hasMore) {
        when (filter) {
            RoomFilter.Mine -> ContentState(BcIcons.box, "내가 속한 방이 없어요", "방에 참여하거나 ＋ 버튼으로 방을 만들어 보세요")
            else -> ContentState(BcIcons.box, "모집 중인 방이 없어요", "＋ 버튼으로 방을 만들어 보세요")
        }
        return
    }
    shown.forEach { r -> RoomCard(r) { a.onRoom(r.id) } }
    if (hasMore) MoreRoomsRow(s, scroll, a.onLoadMoreRooms)
    // 오른쪽 아래 ＋ 버튼에 가리지 않게 여백.
    VSpace(BcSpace.lg * 4)
}

/**
 * 방 목록 맨 아래 줄. 목록을 끝까지 내리면 다음 묶음을 받고, 묶음이 붙은 뒤에도 끝이 보이면 또 받는다.
 * 못 받았으면 [방 더 보기]로 다시 시도한다.
 */
@Composable
private fun MoreRoomsRow(s: GroupBuyUiState, scroll: ScrollState, onLoadMore: () -> Unit) {
    if (s.moreRoomsFailed) {
        BcButton("방 더 보기", onLoadMore, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
        return
    }
    LaunchedEffect(scroll, s.loadingMoreRooms) {
        if (s.loadingMoreRooms) return@LaunchedEffect
        // 방금 붙은 묶음이 화면에 놓여 끝 위치가 바뀐 뒤에 본다.
        withFrameNanos { }
        snapshotFlow { !scroll.canScrollForward }.first { it }
        onLoadMore()
    }
    Box(Modifier.fillMaxWidth().padding(BcSpace.md.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

/** 방 목록의 카드. 오른쪽 위에 모집 상태, 내가 속한 방이면 제목 위에 [방장]·[참여 중] 표시. */
@Composable
private fun RoomCard(r: SplitRoom, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface)
            .clickable(onClickLabel = "${r.title} 방 보기", onClick = onClick)
            .padding(BcSpace.lg.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                if (r.isMine) SplitMineTag(host = r.isHost)
                Text(r.title, style = BcType.title20, color = BcColor.Navy)
                Text(r.store.name, style = BcType.caption12, color = BcColor.Sub)
            }
            SplitRoomBadge(r.badge())
        }
        r.items.forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.product.fullName, style = BcType.label14, color = BcColor.Text, modifier = Modifier.weight(1f))
                Text("${item.collectedCount}/${item.totalCount}개", style = BcType.body14Regular, color = BcColor.Primary)
            }
            SplitProgressBar(item.collectedCount, item.totalCount)
        }
        if (r.myQuantity > 0) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.thumbnail.dp)).background(BcColor.InfoSurface)
                    .padding(horizontal = BcSpace.md.dp, vertical = BcSpace.sm.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("내가 고른 수량", style = BcType.caption12, color = BcColor.NeutralText, modifier = Modifier.weight(1f))
                Text("${r.myQuantity}개", style = BcType.label14, color = BcColor.Primary)
            }
        }
    }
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
    if (f.products.isNotEmpty()) Text("내가 살 수량도 함께 고를 수 있어요. 0개로 두면 나중에 방에서 골라요.", style = BcType.caption12, color = BcColor.Sub)
    f.products.forEach { p ->
        Column(verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.fullName, style = BcType.label14, color = BcColor.Text)
                    Text("${p.bundlePrice.toWon()} · 소분 ${p.unitPrice.toWon()} / 개", style = BcType.body14Regular, color = BcColor.Sub)
                }
                IconButton({ a.onRemoveProduct(p) }) { Icon(BcIcons.close, "${p.name} 빼기", tint = BcColor.Sub) }
            }
            SplitQuantityStepper(f.myQuantities[p.id] ?: 0, 0, p.bundleCount, { a.onCreateQuantity(p.id, it) }, label = "내 수량")
        }
    }
    BcButton("＋ 상품 추가", a.onOpenPick, Modifier.fillMaxWidth(), type = BcButtonType.Secondary, enabled = f.canAddProduct)
    if (f.products.size >= MAX_SPLIT_PRODUCTS) Text("상품은 ${MAX_SPLIT_PRODUCTS}개까지 고를 수 있어요.", style = BcType.caption12, color = BcColor.Sub)
    if (f.products.size > 1) AllProductsNotice()
    if (f.myQuantities.isNotEmpty()) SplitNotice("내 수량은 결제하면 확정돼요", "방을 만든 뒤 소액 구매 장바구니에서 금액을 확인하고 결제해요.")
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
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = com.bigcart.core.designsystem.LocalBottomNavInset.current),
                    ) {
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
        if (room.items.size == 1) SplitLine("나눌 상품", room.items.single().product.fullName)
        else {
            SplitLine("나눌 상품", "${room.items.size}종")
            room.items.forEach { Text(it.product.fullName, style = BcType.body14Regular, color = BcColor.Sub) }
        }
    }
}

// ---------------- 방 상세 · 수량 선택 ----------------

@Composable
private fun ColumnScope.RoomDetail(room: SplitRoom) {
    Text(room.store.name, style = BcType.body14Regular, color = BcColor.Sub)
    room.items.forEach { item ->
        ProductGroup(room) {
            SplitPriceCard(item.product)
            SplitCard {
                SplitLine("현재 모인 수량", "${item.collectedCount}/${item.totalCount}개")
                SplitProgressBar(item.collectedCount, item.totalCount)
                FullLabel(room, item)
            }
        }
    }
    if (room.items.size > 1 && !room.isFull) AllProductsNotice()
    ScheduleCard(room)
    SplitDeliveryCard(room.deliveryFeePerMember)
}

/** 상품이 여러 개면 한 상품의 카드들을 다른 상품과 구분되게 붙여 놓는다. */
@Composable
private fun ProductGroup(room: SplitRoom, content: @Composable () -> Unit) {
    if (room.items.size == 1) content() else Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) { content() }
}

@Composable
private fun AllProductsNotice() = SplitNotice("모든 상품이 다 모여야 해요", "상품이 하나라도 다 모이지 않으면 방 전체가 취소되고 전액 환불돼요.")

@Composable
private fun FullLabel(room: SplitRoom, item: SplitRoomItem) {
    if (room.isFull) SplitFullLabel() else if (item.remainingCount == 0) SplitFullLabel("이 상품은 다 모였어요")
}

/** 내 방 상세: 01_방장_방상세 / 04_참여자_방상세. */
@Composable
private fun ColumnScope.MyRoomDetail(room: SplitRoom) {
    Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
        Text(if (room.isHost) "방장" else "참여 중", style = BcType.caption12, color = BcColor.Primary)
        Text(room.title, style = BcType.title24, color = BcColor.Navy)
        Text(room.store.name, style = BcType.caption12, color = BcColor.Sub)
    }
    room.items.forEach { item ->
        ProductGroup(room) {
            if (room.items.size > 1) Text(item.product.fullName, style = BcType.label14, color = BcColor.Navy)
            SplitCard {
                SplitInfoLine("현재 모인 수량", "${item.collectedCount}/${item.totalCount}개")
                SplitProgressBar(item.collectedCount, item.totalCount)
                FullLabel(room, item)
            }
            SplitCard(info = true) {
                SplitInfoLine("내 소분 수량", "${item.myQuantity}개")
                SplitInfoLine("소분 단가", "${item.product.unitPrice.toWon()} / 개")
            }
        }
    }
    if (room.items.size > 1 && !room.isFull) AllProductsNotice()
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

/** 상품이 하나뿐이면 1개부터, 여러 개면 사지 않을 상품을 0 으로 둘 수 있다. */
private val SplitRoom.minQuantity: Int get() = if (items.size == 1) 1 else 0

/** 05_내수량수정 / 09_방장_내수량설정. 금액은 저장소가 준 값. */
@Composable
private fun ColumnScope.EditQuantityBody(room: SplitRoom, s: GroupBuyUiState, a: GroupBuyActions) {
    Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
        Text("나눠 살 수량을 바꿔요", style = BcType.title24, color = BcColor.Navy)
        room.items.singleOrNull()?.let { Text(it.product.fullName, style = BcType.label14, color = BcColor.Navy) }
    }
    room.items.forEach { item ->
        ProductGroup(room) {
            if (room.items.size > 1) {
                Text(item.product.fullName, style = BcType.label14, color = BcColor.Navy)
                Text("소분 단가 ${item.product.unitPrice.toWon()} / 개", style = BcType.caption12, color = BcColor.Sub)
            }
            SplitWideStepper(s.quantities[item.product.id] ?: 0, room.minQuantity, item.maxMyQuantity, { a.onQuantity(item.product.id, it) })
        }
    }
    SplitCard {
        room.items.singleOrNull()?.let { SplitInfoLine("소분 단가", "${it.product.unitPrice.toWon()} / 개") }
        SplitInfoLine("상품 금액", s.quote?.itemsAmount?.toWon().orEmpty())
    }
    if (s.quantities.isEmpty()) Text(if (room.isHost) "방장은 한 개 이상 골라야 해요. 그만두려면 방 상세에서 [방 삭제]를 눌러 주세요." else "모두 빼려면 방 상세에서 [참여 취소]를 눌러 주세요.", style = BcType.caption12, color = BcColor.ErrorText)
    Text("확인 후에만 내 수량이 바뀌어요.", style = BcType.caption12, color = BcColor.Sub)
}

@Composable
private fun ColumnScope.QuantityBody(room: SplitRoom, s: GroupBuyUiState, a: GroupBuyActions) {
    if (room.items.size > 1) Text("필요한 상품만 골라 담으세요.", style = BcType.body14Regular, color = BcColor.Sub)
    room.items.forEach { item ->
        ProductGroup(room) {
            SplitPriceCard(item.product)
            if (item.remainingCount == 0) FullLabel(room, item)
            else SplitQuantityStepper(s.quantities[item.product.id] ?: 0, room.minQuantity, item.remainingCount, { a.onQuantity(item.product.id, it) })
        }
    }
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

private val previewRooms = listOf(FakeGroupBuyData.ramenRoom, FakeGroupBuyData.yogurtRoom, FakeGroupBuyData.duoRoom)

/** 방 목록의 모든 표시: 방장·참여 중·남의 방, 모집 중·모집 완료·모집 마감. */
private val previewMixedRooms: List<SplitRoom> get() = listOf(
    hostRoom,
    FakeGroupBuyData.run { duoRoom.withMine(9001, 2) },
    FakeGroupBuyData.yogurtRoom,
    placedRoom.copy(id = 4, title = "라면 다 모였어요"),
    FakeGroupBuyData.yogurtRoom.copy(id = 5, title = "어제 마감한 요거트", closesAt = LocalDateTime.of(2026, 1, 1, 0, 0)),
)

@Preview(showBackground = true, heightDp = 1300, name = "방 목록 · 내 방과 모집 상태")
@Composable
private fun RoomListMixedPreview() = BigCartTheme { GroupBuyContent(GroupBuyUiState(), previewMixedRooms, GroupBuyActions()) }

@Preview(showBackground = true, heightDp = 800, name = "방 목록 · 내가 속한 방")
@Composable
private fun RoomListMinePreview() = BigCartTheme { GroupBuyContent(GroupBuyUiState(filter = RoomFilter.Mine), previewMixedRooms, GroupBuyActions()) }

@Preview(showBackground = true, heightDp = 800, name = "방 목록 · 내가 속한 방 없음")
@Composable
private fun RoomListMineEmptyPreview() = BigCartTheme { GroupBuyContent(GroupBuyUiState(filter = RoomFilter.Mine), previewRooms, GroupBuyActions()) }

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

@Preview(showBackground = true, heightDp = 800, name = "방 목록 · 다음 묶음 받는 중")
@Composable
private fun RoomListMorePreview() = BigCartTheme {
    GroupBuyContent(GroupBuyUiState(loadingMoreRooms = true), previewRooms, GroupBuyActions(), moreRooms = MoreRooms.Recruiting)
}

@Preview(showBackground = true, heightDp = 800, name = "방 목록 · 다음 묶음 실패")
@Composable
private fun RoomListMoreFailedPreview() = BigCartTheme {
    GroupBuyContent(GroupBuyUiState(moreRoomsFailed = true), previewRooms, GroupBuyActions(), moreRooms = MoreRooms.FullOnly)
}

@Preview(showBackground = true, heightDp = 800, name = "02 매장 선택")
@Composable
private fun StoreSelectPreview() = BigCartTheme {
    GroupBuyContent(GroupBuyUiState(page = GroupBuyPage.StoreSelect, stores = FakeGroupBuyData.stores), previewRooms, GroupBuyActions())
}

@Preview(showBackground = true, heightDp = 1100, name = "방 만들기 · 내 수량 고름")
@Composable
private fun CreateWithMinePreview() = BigCartTheme {
    val form = CreateForm("라면과 간식 나눠요", FakeGroupBuyData.costco, FakeGroupBuyData.products, mapOf(9001L to 2))
    GroupBuyContent(GroupBuyUiState(page = GroupBuyPage.Create, form = form), previewRooms, GroupBuyActions())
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
    val quote = FakeGroupBuyData.quote(FakeGroupBuyData.ramenRoom, mapOf(9001L to 1))
    GroupBuyContent(GroupBuyUiState(page = GroupBuyPage.Quantity(1), quantities = quote.quantities, quote = quote), previewRooms, GroupBuyActions())
}

@Preview(showBackground = true, heightDp = 800, name = "방 만들기 완료")
@Composable
private fun PublishedPreview() = BigCartTheme {
    GroupBuyContent(GroupBuyUiState(page = GroupBuyPage.Published(FakeGroupBuyData.ramenRoom)), previewRooms, GroupBuyActions())
}

private val hostRoom = FakeGroupBuyData.run { room(9, "라면과 간식 나눠요", costco, SplitRoomItem(ramen)).withMine(9001, 1) }.copy(isHost = true)
private val joinedRoom = FakeGroupBuyData.run { ramenRoom.withMine(9001, 1) }
private val placedRoom = FakeGroupBuyData.run { ramenRoom.withMine(9001, 8) }.copy(status = SplitRoomStatus.FULL)
private val fullRoom = placedRoom.copy(myOrderId = null, items = placedRoom.items.map { it.copy(myQuantity = 0) })
private val joinedDuo = FakeGroupBuyData.run { duoRoom.withMine(9001, 2) }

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
private fun EditQuantityPreview() = ManagePreview(joinedRoom, GroupBuyPage.EditQuantity(1), FakeGroupBuyData.quote(joinedRoom, mapOf(9001L to 2)))

@Preview(showBackground = true, heightDp = 1000, name = "상품 2개 방 · 상세")
@Composable
private fun DuoDetailPreview() = ManagePreview(joinedDuo, GroupBuyPage.Detail(3))

@Preview(showBackground = true, heightDp = 1000, name = "상품 2개 방 · 내 수량 수정")
@Composable
private fun DuoEditPreview() = ManagePreview(joinedDuo, GroupBuyPage.EditQuantity(3), FakeGroupBuyData.quote(joinedDuo, mapOf(9001L to 1)))

@Preview(showBackground = true, name = "방 삭제 확인")
@Composable
private fun DeleteConfirmPreview() = BigCartTheme { SplitConfirmCard("방을 삭제할까요?", "삭제하면 소분 구매 방 목록에서 사라져요.", "삭제하기", danger = true, {}, {}) }
