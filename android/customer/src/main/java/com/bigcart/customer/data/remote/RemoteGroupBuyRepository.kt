package com.bigcart.customer.data.remote

import com.bigcart.core.datastore.TokenStore
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.api.OrderApi
import com.bigcart.core.network.api.SplitRoomApi
import com.bigcart.core.network.apiCall
import com.bigcart.core.network.dto.ChangeSplitItemsRequest
import com.bigcart.core.network.dto.CreateSplitRoomRequest
import com.bigcart.core.network.dto.JoinSplitRoomRequest
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.SplitItemRequest
import com.bigcart.core.network.dto.SplitQuoteRequest
import com.bigcart.core.network.dto.SplitRoomStatus
import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.data.groupbuy.MoreRooms
import com.bigcart.customer.data.groupbuy.SPLIT_ROOM_ORDER
import com.bigcart.customer.data.groupbuy.SPLIT_ROOM_PAGE_SIZE
import com.bigcart.customer.data.groupbuy.SmallCartItem
import com.bigcart.customer.data.groupbuy.SplitProduct
import com.bigcart.customer.data.groupbuy.SplitQuote
import com.bigcart.customer.data.groupbuy.SplitRoom
import com.bigcart.customer.data.groupbuy.SplitRoomCursor
import com.bigcart.customer.data.groupbuy.SplitStore
import com.bigcart.customer.data.groupbuy.toSplitProduct
import com.bigcart.customer.data.groupbuy.toSplitQuote
import com.bigcart.customer.data.groupbuy.toSplitRoom
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.data.repository.ProductRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** 방 목록을 다시 받을 때, 받은 범위에서 빠진 방을 하나씩 확인하는 최대 수. */
private const val MAX_FILLED_CHECKS = 3

/** 소분 구매 실제 서버 구현(서버 SplitRoomController). */
@Singleton
class RemoteGroupBuyRepository internal constructor(
    private val api: SplitRoomApi,
    private val orderApi: OrderApi,
    private val productRepo: ProductRepository,
    memberId: StateFlow<Long?>,
    scope: CoroutineScope,
) : GroupBuyRepository {
    @Inject constructor(api: SplitRoomApi, orderApi: OrderApi, productRepo: ProductRepository, tokenStore: TokenStore) :
        this(api, orderApi, productRepo, tokenStore.memberId, CoroutineScope(SupervisorJob() + Dispatchers.Default))

    private val _rooms = MutableStateFlow<List<SplitRoom>?>(null)
    override val rooms: StateFlow<List<SplitRoom>?> = _rooms.asStateFlow()

    private val _smallCart = MutableStateFlow<SmallCartItem?>(null)
    override val smallCart: StateFlow<SmallCartItem?> = _smallCart.asStateFlow()

    private val _moreRooms = MutableStateFlow(MoreRooms.None)
    override val moreRooms: StateFlow<MoreRooms> = _moreRooms.asStateFlow()

    /** 다음 묶음을 받을 자리. 다 받았으면 null. */
    @Volatile private var after: SplitRoomCursor? = null
    /** 묶음으로 받은 방(내 방 제외) 수. 다시 받을 때 이만큼은 다시 읽는다. */
    @Volatile private var pagedCount = 0
    /** 다시 받기와 이어 받기는 하나씩 한다. 섞이면 이어 받을 자리가 어긋난다. */
    private val roomsLock = Mutex()

    init {
        // 방 목록에는 내 수량이 들어 있고 소액 장바구니도 내 것이라, 계정이 바뀌면 앞 사람 것을 비운다.
        scope.launch {
            memberId.drop(1).collect {
                _rooms.value = null
                _smallCart.value = null
                moved(null, 0)
            }
        }
    }

    /**
     * 첫 묶음(내 방 전부 + 그 밖의 방 한 묶음)을 받고, 앞서 이어 받은 만큼 다음 묶음도 다시 받는다.
     * 10초마다 다시 받아도 내려가서 보던 방이 목록에서 사라지지 않고, 그 방의 모인 수량도 새 값이 된다.
     */
    override suspend fun refreshRooms(): Result<Unit> = roomsLock.withLock {
        apiCall {
            var page = api.getRooms(SPLIT_ROOM_PAGE_SIZE).map { it.toSplitRoom() }
            var next = nextCursor(page, null)
            val fresh = LinkedHashMap<Long, SplitRoom>()
            var others = 0
            while (true) {
                page.forEach { fresh[it.id] = it } // 읽는 사이 다 차서 다시 온 방은 나중 것으로 바꾼다
                others += page.count { !it.isMine }
                val from = next
                if (from == null || others >= pagedCount) break
                page = api.getRooms(SPLIT_ROOM_PAGE_SIZE, from.status, from.id).map { it.toSplitRoom() }
                next = nextCursor(page, from)
            }
            filledSince(fresh.keys, next).forEach { fresh[it.id] = it }
            Triple(fresh, next, others)
        }.map { (fresh, next, others) ->
            _rooms.update { old ->
                // 받은 범위 안에서 빠진 방은 닫힌 방이다. 아직 받지 않은 뒤쪽의 방(방 하나만 따로 받아 둔 것)은 알 수 없어 남긴다.
                val beyond = if (next == null) emptyList() else old.orEmpty().filter { it.id !in fresh && !it.isMine && next.isBefore(it) }
                (fresh.values + beyond).sortedWith(SPLIT_ROOM_ORDER)
            }
            moved(next, others)
        }
    }

    /**
     * 받아 둔 모집 중인 방이 다시 받은 범위에서 빠졌으면 닫혔거나, 다 차서 아직 받지 않은 아래쪽으로 내려간 것이다.
     * 보고 있던 방이 "방을 찾을 수 없어요"로 바뀌지 않게 몇 개만 따로 확인해 다 찬 방을 돌려준다. 끝까지 받았으면 확인할 것이 없다.
     */
    private suspend fun filledSince(freshIds: Set<Long>, next: SplitRoomCursor?): List<SplitRoom> {
        if (next == null) return emptyList()
        return _rooms.value.orEmpty()
            .filter { it.id !in freshIds && !it.isMine && it.status == SplitRoomStatus.OPEN && !next.isBefore(it) }
            .take(MAX_FILLED_CHECKS)
            .mapNotNull { gone -> apiCall { api.getRoom(gone.id).toSplitRoom() }.getOrNull()?.takeIf { it.isFull } }
    }

    override suspend fun loadMoreRooms(): Result<Unit> = roomsLock.withLock {
        val from = after ?: return@withLock Result.success(Unit)
        apiCall { api.getRooms(SPLIT_ROOM_PAGE_SIZE, from.status, from.id).map { it.toSplitRoom() } }.map { page ->
            // 이미 있는 방은 새로 받은 값으로 바꾸고(나눠 주지 않는 이전 서버는 전체를 다시 준다) 없는 방만 붙인다.
            _rooms.update { old -> (old.orEmpty().associateBy { it.id } + page.associateBy { it.id }).values.sortedWith(SPLIT_ROOM_ORDER) }
            moved(nextCursor(page, from), pagedCount + page.count { !it.isMine })
        }
    }

    /**
     * [page] 다음에 받을 자리. 내 방을 뺀 방이 한 묶음을 채워 왔을 때만 더 있다.
     * 자리가 [from] 에서 나아가지 않았으면 끝으로 본다(자리를 모르는 이전 서버는 전체를 다시 준다).
     */
    private fun nextCursor(page: List<SplitRoom>, from: SplitRoomCursor?): SplitRoomCursor? {
        val others = page.filterNot { it.isMine }
        if (others.size < SPLIT_ROOM_PAGE_SIZE) return null
        val last = others.last().let { SplitRoomCursor(it.status, it.id) }
        return last.takeIf { from == null || from.isBefore(last) }
    }

    private fun moved(next: SplitRoomCursor?, count: Int) {
        after = next
        pagedCount = count
        _moreRooms.value = when (next?.status) {
            null -> MoreRooms.None
            SplitRoomStatus.OPEN -> MoreRooms.Recruiting
            else -> MoreRooms.FullOnly
        }
    }

    override suspend fun room(roomId: Long): Result<SplitRoom> = apiCall { api.getRoom(roomId).toSplitRoom() }.onSuccess(::merge)

    /** 받은 방을 목록에 반영한다. 닫힌 방은 서버 목록에서도 빠지므로 지운다. */
    private fun merge(room: SplitRoom) = _rooms.update { old ->
        val list = old ?: return@update null // 목록을 아직 못 받았으면 이 방만 있는 목록으로 보이지 않게 둔다
        when {
            room.status == SplitRoomStatus.CANCELED -> list.filterNot { it.id == room.id }
            list.any { it.id == room.id } -> list.map { if (it.id == room.id) room else it }
            else -> (list + room).sortedWith(SPLIT_ROOM_ORDER)
        }
    }

    override suspend fun stores(): Result<List<SplitStore>> =
        productRepo.getStores().map { stores -> stores.map { SplitStore(it.id, it.name) } }

    override suspend fun products(): Result<List<SplitProduct>> = apiCall { api.getProducts().map { it.toSplitProduct() } }

    override suspend fun createRoom(title: String, storeId: Long, productIds: List<Long>): Result<SplitRoom> =
        apiCall { api.createRoom(CreateSplitRoomRequest(title, storeId, productIds)).toSplitRoom() }.onSuccess(::merge)

    override suspend fun deleteRoom(roomId: Long): Result<Unit> =
        apiCall { api.deleteRoom(roomId) }.onSuccess { _rooms.update { list -> list?.filterNot { it.id == roomId } } }

    override suspend fun changeMyQuantity(roomId: Long, quantities: Map<Long, Int>): Result<SplitRoom> =
        apiCall { api.changeItems(roomId, ChangeSplitItemsRequest(quantities.toRequest())).toSplitRoom() }.onSuccess(::merge)

    override suspend fun leave(roomId: Long): Result<Unit> = apiCall { api.leave(roomId) }.onSuccess { room(roomId) }

    override suspend fun quote(roomId: Long, quantities: Map<Long, Int>, point: LatLng?): Result<SplitQuote> =
        apiCall { api.quote(roomId, SplitQuoteRequest(quantities.toRequest(), point?.latitude, point?.longitude)).toSplitQuote() }

    override suspend fun putSmallCart(roomId: Long, quantities: Map<Long, Int>): Result<SmallCartItem> {
        val room = room(roomId).getOrElse { return Result.failure(it) }
        return quote(roomId, quantities).map { q -> SmallCartItem(room, q).also { _smallCart.value = it } }
    }

    override suspend fun placeSmallOrder(address: String, point: LatLng, expectedAmount: Int?): Result<Long> {
        val item = _smallCart.value ?: return Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
        val request = JoinSplitRoomRequest(item.quote.quantities.toRequest(), address, point.latitude, point.longitude, expectedAmount)
        return apiCall { api.join(item.room.id, request).orderId }
            .onSuccess {
                _smallCart.value = null
                // 참여 완료 화면이 내 수량을 보여 준다. 실패해도 주문은 됐으므로 넘어간다(목록은 화면이 다시 받는다).
                room(item.room.id)
            }
    }

    override suspend fun splitOrder(roomId: Long): Result<OrderDetailDto> {
        val room = apiCall { api.getRoom(roomId) }.getOrElse { return Result.failure(it) }
        val orderId = room.myOrderId ?: return Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
        return apiCall { orderApi.getOrder(orderId) }
    }

    private fun Map<Long, Int>.toRequest() = map { (productId, quantity) -> SplitItemRequest(productId, quantity) }
}
