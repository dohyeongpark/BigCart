package com.bigcart.customer.data.fake

import com.bigcart.core.fcm.FcmEvent
import com.bigcart.core.fcm.FcmType
import com.bigcart.core.fcm.PushReceiver
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.OrderDeliveryDto
import com.bigcart.core.network.dto.OrderDeliveryStopDto
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderItemDto
import com.bigcart.core.network.dto.OrderSplitRoomDto
import com.bigcart.core.network.dto.SplitRoomStatus
import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.data.groupbuy.MAX_SPLIT_PRODUCTS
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** 소분 구매 가짜 데이터. 미리보기·스냅샷·테스트와 서버 없이 화면을 볼 때만 쓴다. */
object FakeGroupBuyData {
    const val DELIVERY_FEE_PER_MEMBER = 3_500

    val costco = SplitStore(1, "코스트코 대구점")
    val costcoInnovation = SplitStore(2, "코스트코 대구혁신도시점")
    val stores = listOf(costco, costcoInnovation)

    /** 언제 실행해도 모집 중이고 화면이 같도록 먼 미래의 토요일로 둔다. */
    val deliveryDate: LocalDate = LocalDate.of(2099, 12, 26)

    /** 서버 흉내: 묶음가 ÷ 묶음 수량을 100원 단위로 올림. */
    private fun unitPriceOf(bundlePrice: Int, bundleCount: Int): Int = ((bundlePrice + bundleCount * 100 - 1) / (bundleCount * 100)) * 100

    private fun product(id: Long, name: String, spec: String, price: Int, count: Int) =
        SplitProduct(id, name, spec, price, count, unitPriceOf(price, count))

    val ramen = product(9001, "매운라면", "250 × 12", 25_000, 12)
    val yogurt = product(9002, "무가당 그릭요거트", "400g x 6", 21_990, 6)
    val products = listOf(ramen, yogurt)

    fun room(id: Long, title: String, store: SplitStore, vararg items: SplitRoomItem) =
        SplitRoom(id, title, store, items.toList(), DELIVERY_FEE_PER_MEMBER, deliveryDate, deliveryDate.atStartOfDay())

    val ramenRoom = room(1, "라면 한 봉지도 좋아요", costco, SplitRoomItem(ramen, 4))
    val yogurtRoom = room(2, "그릭요거트 같이 나눠요", costcoInnovation, SplitRoomItem(yogurt, 3))
    /** 상품이 두 개인 방. */
    val duoRoom = room(3, "라면이랑 요거트 나눠요", costco, SplitRoomItem(ramen, 10), SplitRoomItem(yogurt, 6))

    fun quote(room: SplitRoom, quantities: Map<Long, Int>): SplitQuote {
        val lines = room.items.mapNotNull { item ->
            quantities[item.product.id]?.let { SplitQuoteItem(item.product.id, it, item.product.unitPrice, item.product.unitPrice * it) }
        }
        val items = lines.sumOf { it.amount }
        val fee = fakeServiceFee(items)
        return SplitQuote(lines, items, fee, room.deliveryFeePerMember, items + fee + room.deliveryFeePerMember)
    }

    /** 상품 [productId] 에서 내가 [quantity] 개를 고른 방(모인 수량에도 더한다). */
    fun SplitRoom.withMine(productId: Long, quantity: Int) =
        copy(myOrderId = 5_000, items = items.map { if (it.product.id == productId) it.copy(collectedCount = it.collectedCount + quantity, myQuantity = quantity) else it })

    /** 서버 흉내: 방이 다 찬 뒤 단계마다 기다리는 시간. */
    const val STEP_MS = 10_000L

    /** 방이 다 찬 뒤의 알림 {상태, 제목, 본문}. 서버 SplitRoomServiceImpl·NotificationServiceImpl 과 같은 문구. */
    val orderSteps = listOf(
        Triple(OrderStatus.PLACED, "소분 방이 다 찼어요", "방의 수량이 모두 모였어요. 쇼퍼가 주문을 수락하면 알려 드릴게요."),
        Triple(OrderStatus.ASSIGNED, "쇼퍼가 배정됐어요", "쇼퍼가 주문을 수락했어요. 곧 매장으로 가요."),
        Triple(OrderStatus.SHOPPING, "장보기를 시작했어요", "쇼퍼가 매장에 도착해 장보기를 시작했어요."),
        Triple(OrderStatus.PAID, "계산을 마쳤어요", "쇼퍼가 계산을 마쳤어요. 최종 결제 금액을 확인해 주세요."),
        Triple(OrderStatus.DELIVERING, "배송을 시작했어요", "쇼퍼가 문 앞으로 출발했어요."),
        Triple(OrderStatus.COMPLETED, "배달이 완료됐어요", "주문하신 상품이 문 앞에 도착했어요."),
    )

    /**
     * 서버 흉내: 배송 중인 동안의 배달 현황. 나보다 먼저 받는 고객 둘 가운데 한 곳을 마치고 다음 곳으로 가는 중.
     * 위치(%)는 "서버가 줬다고 가정한 값"이다. 앱은 계산하지 않고 그리기만 한다.
     */
    val delivery = OrderDeliveryDto(
        progressPercent = 40,
        estimated = false,
        stopsBeforeMe = listOf(
            OrderDeliveryStopDto("정○○", null, positionPercent = 25, delivered = true),
            OrderDeliveryStopDto("장보기왕", null, positionPercent = 60),
        ),
    )

    /** 서버 흉내: 주문을 [status] 로 넘긴다. 계산을 마치면 품목은 담은 것이 된다. */
    fun advance(order: OrderDetailDto, status: OrderStatus): OrderDetailDto {
        val picked = status.step >= OrderStatus.PAID.step
        return order.copy(status = status, items = if (picked) order.items.map { it.copy(status = ItemStatus.PICKED) } else order.items)
    }

    /** 내 몫의 주문. 금액은 [quote] 값 그대로. */
    fun order(room: SplitRoom, orderId: Long, createdAt: String, address: String = "대구 북구 예시로 24 302호"): OrderDetailDto {
        val q = quote(room, room.myQuantities)
        return OrderDetailDto(
            id = orderId, storeName = room.store.name, status = OrderStatus.PLACED,
            items = room.linesOf(q).map { (p, line) -> OrderItemDto(p.id, p.fullName, line.quantity, line.unitPrice, ItemStatus.PENDING, imageUrl = p.imageUrl) },
            itemsAmount = q.itemsAmount, serviceFee = q.serviceFee, deliveryFee = q.deliveryFee, totalAmount = q.total,
            address = address, createdAt = createdAt, deliveryDate = room.deliveryDate.toString(),
            splitRoom = OrderSplitRoomDto(room.id, room.title, room.status, room.items.sumOf { it.collectedCount }, room.items.sumOf { it.totalCount }),
        )
    }
}

/**
 * 서버 없이 소분 구매 화면을 볼 때 쓰는 저장소(RepositoryModule 의 @Binds 를 이것으로 바꾼다). 메모리에만 두어 앱을 끄면 처음 상태다.
 * 규칙은 서버와 같고, 방이 다 차면 [FakeGroupBuyData.STEP_MS] 마다 다음 단계로 넘기며 FCM 과 같은 길([PushReceiver])로 알린다.
 */
@Singleton
class FakeGroupBuyRepository @Inject constructor(private val push: PushReceiver) : GroupBuyRepository {
    /** 서버 흉내가 도는 곳. 테스트는 가상 시간으로 바꾼다. */
    internal var serverScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val orders = ConcurrentHashMap<Long, OrderDetailDto>()

    private val _rooms = MutableStateFlow<List<SplitRoom>?>(listOf(FakeGroupBuyData.ramenRoom, FakeGroupBuyData.yogurtRoom, FakeGroupBuyData.duoRoom))
    override val rooms: StateFlow<List<SplitRoom>?> = _rooms.asStateFlow()

    private val _smallCart = MutableStateFlow<SmallCartItem?>(null)
    override val smallCart: StateFlow<SmallCartItem?> = _smallCart.asStateFlow()

    private var nextRoomId = 100L
    private var nextOrderId = 5_000L

    private fun find(roomId: Long): SplitRoom = _rooms.value?.firstOrNull { it.id == roomId } ?: fail(ApiErrorCode.NOT_FOUND)
    private fun fail(code: ApiErrorCode): Nothing = throw ApiException(code)
    private fun recruiting(roomId: Long) = find(roomId).also { if (!it.isRecruiting()) fail(ApiErrorCode.SPLIT_ROOM_CLOSED) }
    private fun joined(roomId: Long) = recruiting(roomId).also { if (!it.isJoined) fail(ApiErrorCode.NOT_FOUND) }

    override suspend fun refreshRooms(): Result<Unit> = Result.success(Unit)
    override suspend fun room(roomId: Long): Result<SplitRoom> = runCatching { find(roomId) }
    override suspend fun stores(): Result<List<SplitStore>> = Result.success(FakeGroupBuyData.stores)
    override suspend fun products(): Result<List<SplitProduct>> = Result.success(FakeGroupBuyData.products)

    override suspend fun createRoom(title: String, storeId: Long, productIds: List<Long>): Result<SplitRoom> = runCatching {
        delay(300)
        val store = FakeGroupBuyData.stores.first { it.id == storeId }
        if (productIds.size !in 1..MAX_SPLIT_PRODUCTS || productIds.distinct().size != productIds.size) fail(ApiErrorCode.INVALID_INPUT)
        val items = productIds.map { id -> SplitRoomItem(FakeGroupBuyData.products.firstOrNull { it.id == id } ?: fail(ApiErrorCode.INVALID_INPUT)) }
        val room = FakeGroupBuyData.room(nextRoomId++, title.ifBlank { "함께 나눠요" }, store, *items.toTypedArray()).copy(isHost = true)
        _rooms.update { listOf(room) + it.orEmpty() }
        room
    }

    override suspend fun deleteRoom(roomId: Long): Result<Unit> = runCatching {
        val room = recruiting(roomId)
        if (!room.isHost) fail(ApiErrorCode.FORBIDDEN)
        if (room.items.any { it.collectedCount > it.myQuantity }) fail(ApiErrorCode.SPLIT_ROOM_HAS_MEMBERS)
        delay(300)
        orders.remove(roomId)
        _rooms.update { rooms -> rooms?.filterNot { it.id == roomId } }
    }

    override suspend fun changeMyQuantity(roomId: Long, quantities: Map<Long, Int>): Result<SplitRoom> = runCatching {
        checkQuantities(joined(roomId), quantities)
        delay(300)
        setMyQuantities(roomId, quantities, joined(roomId).myOrderId)
        find(roomId)
    }

    override suspend fun leave(roomId: Long): Result<Unit> = runCatching {
        if (joined(roomId).isHost) fail(ApiErrorCode.FORBIDDEN) // 방장은 방 삭제로만 빠진다.
        delay(300)
        orders.remove(roomId)
        setMyQuantities(roomId, emptyMap(), null)
    }

    private fun checkQuantities(room: SplitRoom, quantities: Map<Long, Int>) {
        if (quantities.isEmpty() || quantities.values.any { it < 1 }) fail(ApiErrorCode.INVALID_INPUT)
        quantities.forEach { (id, quantity) ->
            val item = room.items.firstOrNull { it.product.id == id } ?: fail(ApiErrorCode.INVALID_INPUT)
            if (quantity > item.maxMyQuantity) fail(ApiErrorCode.SPLIT_QUANTITY_EXCEEDED)
        }
    }

    private fun updateRoom(roomId: Long, change: (SplitRoom) -> SplitRoom) =
        _rooms.update { rooms -> rooms?.map { if (it.id == roomId) change(it) else it } }

    /** 내 수량을 바꾸면 바뀐 만큼 모인 수량도 달라진다. 모든 상품이 다 모이면 모집이 끝난다. */
    private fun setMyQuantities(roomId: Long, quantities: Map<Long, Int>, orderId: Long?) {
        updateRoom(roomId) {
            val items = it.items.map { item ->
                val mine = quantities[item.product.id] ?: 0
                item.copy(collectedCount = item.collectedCount - item.myQuantity + mine, myQuantity = mine)
            }
            it.copy(items = items, myOrderId = orderId, status = if (items.all { item -> item.remainingCount == 0 }) SplitRoomStatus.FULL else it.status)
        }
        val room = find(roomId)
        if (orderId != null) {
            orders[roomId] = FakeGroupBuyData.order(room, orderId, orders[roomId]?.createdAt ?: LocalDateTime.now().withNano(0).toString())
        }
        if (room.isFull) serverScope.launch { runOrder(roomId) }
    }

    /** 서버 흉내: 다 참 → 배달 완료까지 한 단계씩 넘기며 알린다. */
    private suspend fun runOrder(roomId: Long) = FakeGroupBuyData.orderSteps.forEach { (status, title, body) ->
        if (status != OrderStatus.PLACED) delay(FakeGroupBuyData.STEP_MS)
        // 배달 현황은 서버처럼 배송 중일 때만 붙인다.
        val order = FakeGroupBuyData.advance(orders.getValue(roomId), status)
            .copy(delivery = FakeGroupBuyData.delivery.takeIf { status == OrderStatus.DELIVERING })
        orders[roomId] = order
        push.receive(FcmEvent(FcmType.ORDER_STATUS_CHANGED, order.id, title, body, roomId = roomId))
    }

    override suspend fun splitOrder(roomId: Long): Result<OrderDetailDto> = runCatching { orders[roomId] ?: fail(ApiErrorCode.NOT_FOUND) }

    override suspend fun quote(roomId: Long, quantities: Map<Long, Int>, point: LatLng?): Result<SplitQuote> = runCatching {
        val room = recruiting(roomId)
        checkQuantities(room, quantities)
        FakeGroupBuyData.quote(room, quantities)
    }

    override suspend fun putSmallCart(roomId: Long, quantities: Map<Long, Int>): Result<SmallCartItem> =
        quote(roomId, quantities).map { q -> SmallCartItem(find(roomId), q).also { _smallCart.value = it } }

    override suspend fun placeSmallOrder(address: String, point: LatLng): Result<Long> = runCatching {
        val item = _smallCart.value ?: fail(ApiErrorCode.NOT_FOUND)
        val room = recruiting(item.room.id)
        if (room.isJoined) fail(ApiErrorCode.SPLIT_ALREADY_JOINED)
        checkQuantities(room, item.quote.quantities)
        delay(300)
        val id = nextOrderId++
        setMyQuantities(room.id, item.quote.quantities, id)
        _smallCart.value = null
        id
    }
}
