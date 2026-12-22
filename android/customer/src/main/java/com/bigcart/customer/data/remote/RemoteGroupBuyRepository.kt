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
import com.bigcart.customer.data.groupbuy.SmallCartItem
import com.bigcart.customer.data.groupbuy.SplitProduct
import com.bigcart.customer.data.groupbuy.SplitQuote
import com.bigcart.customer.data.groupbuy.SplitRoom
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
import javax.inject.Inject
import javax.inject.Singleton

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

    init {
        // 방 목록에는 내 수량이 들어 있고 소액 장바구니도 내 것이라, 계정이 바뀌면 앞 사람 것을 비운다.
        scope.launch {
            memberId.drop(1).collect {
                _rooms.value = null
                _smallCart.value = null
            }
        }
    }

    override suspend fun refreshRooms(): Result<Unit> =
        apiCall { api.getRooms().map { it.toSplitRoom() } }.map { _rooms.value = it }

    override suspend fun room(roomId: Long): Result<SplitRoom> = apiCall { api.getRoom(roomId).toSplitRoom() }.onSuccess(::merge)

    /** 받은 방을 목록에 반영한다. 닫힌 방은 서버 목록에서도 빠지므로 지운다. */
    private fun merge(room: SplitRoom) = _rooms.update { old ->
        val list = old ?: return@update null // 목록을 아직 못 받았으면 이 방만 있는 목록으로 보이지 않게 둔다
        when {
            room.status == SplitRoomStatus.CANCELED -> list.filterNot { it.id == room.id }
            list.any { it.id == room.id } -> list.map { if (it.id == room.id) room else it }
            else -> listOf(room) + list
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

    override suspend fun placeSmallOrder(address: String, point: LatLng): Result<Long> {
        val item = _smallCart.value ?: return Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
        return apiCall { api.join(item.room.id, JoinSplitRoomRequest(item.quote.quantities.toRequest(), address, point.latitude, point.longitude)).orderId }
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
