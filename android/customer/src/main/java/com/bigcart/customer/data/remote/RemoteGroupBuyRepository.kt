package com.bigcart.customer.data.remote

import com.bigcart.core.datastore.TokenStore
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.api.OrderApi
import com.bigcart.core.network.api.ProductApi
import com.bigcart.core.network.api.SplitRoomApi
import com.bigcart.core.network.apiCall
import com.bigcart.core.network.dto.ChangeSplitItemsRequest
import com.bigcart.core.network.dto.CreateSplitRoomRequest
import com.bigcart.core.network.dto.JoinSplitRoomRequest
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.SplitItemRequest
import com.bigcart.core.network.dto.SplitProductDto
import com.bigcart.core.network.dto.SplitQuoteRequest
import com.bigcart.core.network.dto.SplitQuoteResponse
import com.bigcart.core.network.dto.SplitRoomDto
import com.bigcart.core.network.dto.SplitRoomStatus
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.data.groupbuy.SmallCartItem
import com.bigcart.customer.data.groupbuy.SplitProduct
import com.bigcart.customer.data.groupbuy.SplitQuote
import com.bigcart.customer.data.groupbuy.SplitQuoteItem
import com.bigcart.customer.data.groupbuy.SplitRoom
import com.bigcart.customer.data.groupbuy.SplitRoomItem
import com.bigcart.customer.data.groupbuy.SplitStore
import com.bigcart.customer.data.location.LatLng
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/** 소분 구매 실제 서버 구현(서버 SplitRoomController). 소액 장바구니만 서버에 없어 앱 메모리에 둔다. */
@Singleton
class RemoteGroupBuyRepository internal constructor(
    private val api: SplitRoomApi,
    private val orderApi: OrderApi,
    private val stores: suspend () -> List<StoreDto>,
    private val memberId: StateFlow<Long?>,
    scope: CoroutineScope,
) : GroupBuyRepository {
    @Inject constructor(api: SplitRoomApi, orderApi: OrderApi, productApi: ProductApi, tokenStore: TokenStore) :
        this(api, orderApi, productApi::getStores, tokenStore.memberId, CoroutineScope(SupervisorJob() + Dispatchers.IO))

    private val _rooms = MutableStateFlow<List<SplitRoom>>(emptyList())
    override val rooms: StateFlow<List<SplitRoom>> = _rooms.asStateFlow()

    private val _smallCart = MutableStateFlow<SmallCartItem?>(null)
    override val smallCart: StateFlow<SmallCartItem?> = _smallCart.asStateFlow()

    /** 방 번호 → 내 주문 번호. 주문이 취소되면 방 응답에서 빠지므로, 보던 주문을 끝까지 따라가려고 기억한다. */
    private val myOrderIds = ConcurrentHashMap<Long, Long>()

    init {
        // 계정이 바뀌면 앞 사람의 방장·참여 표시와 담은 것이 보이지 않게 비운다.
        scope.launch {
            memberId.collect {
                _rooms.value = emptyList()
                _smallCart.value = null
                myOrderIds.clear()
            }
        }
    }

    /** 방을 만들거나 지운 횟수. 그 전에 보낸 목록 요청의 응답은 낡은 것이라 쓰지 않는다. */
    private val changes = AtomicInteger()

    override suspend fun refresh(): Result<Unit> {
        val member = memberId.value
        val change = changes.get()
        val result = apiCall {
            val list = api.getRooms()
            // 방 응답에는 내 주문의 상태가 없다. 접수된 내 방이 있을 때만 주문 목록에서 찾는다.
            val statuses = if (list.none { it.status == SplitRoomStatus.FULL && it.myOrderId != null }) emptyMap()
            else orderApi.getMyOrders().associate { it.id to it.status }
            list.map { room -> room.remembered().toSplitRoom(statuses[room.myOrderId].takeIf { room.status == SplitRoomStatus.FULL }) }
        }
        // 받는 사이 계정이나 방이 바뀌었으면 다시 받는다.
        if (memberId.value != member || changes.get() != change) return refresh()
        return result.map { _rooms.value = it }
    }

    private fun SplitRoomDto.remembered() = also { room -> room.myOrderId?.let { myOrderIds[room.id] = it } }

    override suspend fun stores() = apiCall { stores.invoke().map { SplitStore(it.id, it.name) } }

    override suspend fun products() = apiCall { api.getProducts().map { it.toSplitProduct() } }

    override suspend fun createRoom(title: String, store: SplitStore, products: List<SplitProduct>) =
        apiCall { api.createRoom(CreateSplitRoomRequest(title, store.id, products.map { it.id })).toSplitRoom() }
            .onSuccess { room -> changes.incrementAndGet(); _rooms.update { listOf(room) + it } }

    override suspend fun deleteRoom(roomId: Long) =
        apiCall { api.deleteRoom(roomId) }.onSuccess { changes.incrementAndGet(); _rooms.update { rooms -> rooms.filterNot { it.id == roomId } } }

    override suspend fun changeMyQuantity(roomId: Long, quantities: Map<Long, Int>) =
        apiCall { api.changeItems(roomId, ChangeSplitItemsRequest(quantities.toItems())).toSplitRoom() }.onSuccess { refresh() }

    override suspend fun leave(roomId: Long) = apiCall { api.leave(roomId) }.onSuccess { refresh() }

    override suspend fun quote(roomId: Long, quantities: Map<Long, Int>, at: LatLng?) =
        apiCall { api.quote(roomId, SplitQuoteRequest(quantities.toItems(), at?.latitude, at?.longitude)).toSplitQuote() }

    override suspend fun putSmallCart(roomId: Long, quantities: Map<Long, Int>): Result<SmallCartItem> {
        val quote = quote(roomId, quantities).getOrElse { return Result.failure(it) }
        val room = _rooms.value.firstOrNull { it.id == roomId } ?: return Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
        return Result.success(SmallCartItem(room, quote).also { _smallCart.value = it })
    }

    override suspend fun placeSmallOrder(address: String, at: LatLng): Result<Long> {
        val item = _smallCart.value ?: return Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
        return apiCall {
            api.join(item.room.id, JoinSplitRoomRequest(item.quote.quantities.toItems(), address, at.latitude, at.longitude)).orderId
        }.onSuccess { orderId ->
            myOrderIds[item.room.id] = orderId
            _smallCart.value = null
            refresh()
        }
    }

    override suspend fun splitOrder(roomId: Long): Result<OrderDetailDto> {
        val orderId = myOrderIds[roomId]
            ?: apiCall { api.getRoom(roomId).remembered().myOrderId }.getOrElse { return Result.failure(it) }
            ?: return Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
        return apiCall { orderApi.getOrder(orderId) }
    }
}

private fun Map<Long, Int>.toItems() = map { (productId, quantity) -> SplitItemRequest(productId, quantity) }

private fun SplitProductDto.toSplitProduct() =
    SplitProduct(id, name, spec, bundlePrice, bundleCount, unitPrice, imageUrl = imageUrl)

private fun SplitRoomDto.toSplitRoom(orderStatus: OrderStatus? = null) = SplitRoom(
    id = id, title = title, store = SplitStore(store.id, store.name),
    items = products.map { SplitRoomItem(it.product.toSplitProduct(), it.collectedCount, it.myQuantity) },
    deliveryFeePerMember = deliveryFee, status = status, deliveryDate = LocalDate.parse(deliveryDate),
    isHost = isHost, orderStatus = orderStatus,
)

private fun SplitQuoteResponse.toSplitQuote() = SplitQuote(
    items.map { SplitQuoteItem(it.productId, it.quantity, it.unitPrice, it.amount) }, itemsAmount, serviceFee, deliveryFee, members = 1, total = totalAmount,
    deliveryAvailable = deliveryAvailable, deliveryUnavailableReason = deliveryUnavailableReason,
)
