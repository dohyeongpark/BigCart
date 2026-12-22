package com.bigcart.customer.data.fake

import com.bigcart.core.fcm.FcmEvent
import com.bigcart.core.fcm.FcmType
import com.bigcart.core.fcm.PushReceiver
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderItemDto
import com.bigcart.core.network.dto.SplitRoomStatus
import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.data.groupbuy.SmallCartItem
import com.bigcart.customer.data.groupbuy.SplitProduct
import com.bigcart.customer.data.groupbuy.SplitQuote
import com.bigcart.customer.data.groupbuy.SplitRoom
import com.bigcart.customer.data.groupbuy.SplitStore
import com.bigcart.customer.data.groupbuy.toSplitProductOrNull
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.category.getAllProducts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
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

/** 소분 구매 가짜 데이터(처음부터 열려 있는 방). 매장과 나눌 상품은 상품 API 에서 온다. */
object FakeGroupBuyData {
    const val DELIVERY_FEE_PER_MEMBER = 3_500

    val costco = SplitStore(1, "코스트코 대구점")
    val costcoInnovation = SplitStore(2, "코스트코 대구혁신도시점")
    val stores = listOf(costco, costcoInnovation)

    /** 묶음가 ÷ 묶음 수량을 100원 단위로 올림. TODO(B-서버): 서버가 계산해 내려 준다(앱은 표시만). */
    fun unitPriceOf(bundlePrice: Int, bundleCount: Int): Int = ((bundlePrice + bundleCount * 100 - 1) / (bundleCount * 100)) * 100

    private fun product(id: Long, name: String, spec: String, price: Int, count: Int) =
        SplitProduct(id, name, spec, price, count, unitPriceOf(price, count))

    val ramen = product(9001, "매운라면", "250 × 12", 25_000, 12)
    val yogurt = product(9002, "무가당 그릭요거트", "400g x 6", 21_990, 6)
    val products = listOf(ramen, yogurt)

    val ramenRoom = SplitRoom(1, "라면 한 봉지도 좋아요", costco, ramen, 4, DELIVERY_FEE_PER_MEMBER, deliveryDate = LocalDate.of(2026, 12, 26))
    val yogurtRoom = SplitRoom(2, "그릭요거트 같이 나눠요", costcoInnovation, yogurt, 3, DELIVERY_FEE_PER_MEMBER, deliveryDate = LocalDate.of(2026, 12, 26))

    fun quote(room: SplitRoom, quantity: Int): SplitQuote {
        val items = room.mainProduct.unitPrice * quantity
        val fee = fakeServiceFee(items)
        return SplitQuote(
            quantity = quantity, itemsAmount = items, serviceFee = fee, deliveryFee = room.deliveryFeePerMember,
            members = 1, total = items + fee + room.deliveryFeePerMember,
        )
    }

    const val ADDRESS = "대구 북구 예시로 24 302호"

    /** 서버 흉내: 접수와 다음 단계마다 기다리는 시간. */
    const val STEP_MS = 10_000L

    /** 단계별 알림 {상태, 제목, 본문}. 접수 뒤 문구는 서버 NotificationServiceImpl.statusMessage 와 같다. */
    val orderSteps = listOf(
        Triple(OrderStatus.PLACED, "소분 구매가 접수됐어요", "수량이 모두 모여 주문을 접수했어요. 쇼퍼를 배정하고 있어요."),
        Triple(OrderStatus.ASSIGNED, "쇼퍼가 배정됐어요", "쇼퍼가 주문을 수락했어요. 곧 매장으로 가요."),
        Triple(OrderStatus.SHOPPING, "장보기를 시작했어요", "쇼퍼가 매장에 도착해 장보기를 시작했어요."),
        Triple(OrderStatus.PAID, "계산을 마쳤어요", "쇼퍼가 계산을 마쳤어요. 최종 결제 금액을 확인해 주세요."),
        Triple(OrderStatus.DELIVERING, "배송을 시작했어요", "쇼퍼가 문 앞으로 출발했어요."),
        Triple(OrderStatus.COMPLETED, "배달이 완료됐어요", "주문하신 상품이 문 앞에 도착했어요."),
    )

    /** 서버 흉내: 주문을 [status] 로 넘긴다. 계산을 마치면 품목은 담은 것이 된다. */
    fun advance(order: OrderDetailDto, status: OrderStatus): OrderDetailDto {
        val picked = status.step >= OrderStatus.PAID.step
        return order.copy(status = status, items = if (picked) order.items.map { it.copy(status = ItemStatus.PICKED) } else order.items)
    }

    /** 내 몫의 주문. 금액은 [quote] 값 그대로. */
    fun order(room: SplitRoom, orderId: Long, createdAt: String, address: String = ADDRESS): OrderDetailDto {
        val q = quote(room, room.myQuantity)
        val p = room.mainProduct
        return OrderDetailDto(
            id = orderId, storeName = room.store.name, status = OrderStatus.PLACED,
            items = listOf(OrderItemDto(p.id, p.fullName, room.myQuantity, p.unitPrice, ItemStatus.PENDING, imageUrl = p.imageUrl)),
            itemsAmount = q.itemsAmount, serviceFee = q.serviceFee, deliveryFee = q.deliveryFee, totalAmount = q.total,
            address = address, createdAt = createdAt,
        )
    }
}

/**
 * 서버 없이 화면만 볼 때와 테스트에 쓰는 소분 구매 저장소. 매장·나눌 상품은 상품 API([ProductRepository])에서 읽고,
 * 방·소액 장바구니·주문은 메모리에만 둔다(앱을 끄면 처음 상태).
 * 방이 다 모이면 서버 흉내로 접수하고 [FakeGroupBuyData.STEP_MS] 마다 다음 단계로 넘기며 FCM 과 같은 길([PushReceiver])로 알린다.
 * 실제 쇼퍼의 동작과는 이어져 있지 않고, 앱이 꺼지면 멈춘다.
 */
@Singleton
class FakeGroupBuyRepository @Inject constructor(
    private val productRepo: ProductRepository,
    private val push: PushReceiver,
) : GroupBuyRepository {
    /** 서버 흉내가 도는 곳. 테스트는 가상 시간으로 바꾼다. */
    internal var serverScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val orders = ConcurrentHashMap<Long, OrderDetailDto>()

    private val _rooms = MutableStateFlow(listOf(FakeGroupBuyData.ramenRoom, FakeGroupBuyData.yogurtRoom))
    override val rooms: Flow<List<SplitRoom>> = _rooms.asStateFlow()

    private val _smallCart = MutableStateFlow<SmallCartItem?>(null)
    override val smallCart: StateFlow<SmallCartItem?> = _smallCart.asStateFlow()

    private var nextRoomId = 100L
    private var nextOrderId = 5_000L

    private fun find(roomId: Long): SplitRoom =
        _rooms.value.firstOrNull { it.id == roomId } ?: throw NoSuchElementException("방을 찾을 수 없어요.")

    override suspend fun refresh(): Result<Unit> = Result.success(Unit)

    fun room(roomId: Long): Result<SplitRoom> = runCatching { find(roomId) }

    override suspend fun stores(): Result<List<SplitStore>> =
        productRepo.getStores().map { stores -> stores.map { SplitStore(it.id, it.name) } }

    override suspend fun products(): Result<List<SplitProduct>> =
        productRepo.getAllProducts(FakeGroupBuyData.costco.id, category = null, sort = null)
            .map { list -> list.mapNotNull { it.toSplitProductOrNull(FakeGroupBuyData::unitPriceOf) } }

    override suspend fun createRoom(title: String, store: SplitStore, product: SplitProduct): Result<SplitRoom> = runCatching {
        delay(300)
        val room = SplitRoom(nextRoomId++, title.ifBlank { "함께 나눠요" }, store, product, 0, FakeGroupBuyData.DELIVERY_FEE_PER_MEMBER, isHost = true)
        _rooms.update { listOf(room) + it }
        room
    }

    override suspend fun deleteRoom(roomId: Long): Result<Unit> = runCatching {
        check(find(roomId).isHost) { "내가 만든 방만 삭제할 수 있어요." }
        checkOpen(find(roomId))
        check(find(roomId).run { collectedCount == myQuantity }) { "다른 참여자가 있어 방을 지울 수 없어요." }
        delay(300)
        _rooms.update { rooms -> rooms.filterNot { it.id == roomId } }
    }

    override suspend fun changeMyQuantity(roomId: Long, quantity: Int): Result<SplitRoom> = runCatching {
        check(find(roomId).isJoined) { "참여하지 않은 방이에요." }
        checkQuantity(find(roomId), quantity)
        checkOpen(find(roomId))
        delay(300)
        setMyQuantity(roomId, quantity)
        find(roomId)
    }

    override suspend fun leave(roomId: Long): Result<Unit> = runCatching {
        check(find(roomId).isJoined) { "참여하지 않은 방이에요." }
        checkOpen(find(roomId))
        delay(300)
        setMyQuantity(roomId, 0)
    }

    private fun checkQuantity(room: SplitRoom, quantity: Int) =
        require(quantity in 1..room.maxMyQuantity) { "고를 수 있는 수량은 ${room.maxMyQuantity}개까지예요." }

    private fun checkOpen(room: SplitRoom) = check(!room.isFull) { "모집이 끝난 방이에요." }

    private fun updateRoom(roomId: Long, change: (SplitRoom) -> SplitRoom) =
        _rooms.update { rooms -> rooms.map { if (it.id == roomId) change(it) else it } }

    /** 내 수량을 바꾸면 바뀐 만큼 모인 수량도 달라진다. 다 모이면 모집을 끝내고 잠시 뒤 접수한다. */
    private fun setMyQuantity(roomId: Long, quantity: Int) {
        checkOpen(find(roomId))
        updateRoom(roomId) { r ->
            val collected = r.collectedCount - r.myQuantity + quantity
            r.copy(collectedCount = collected, myQuantity = quantity, status = if (collected == r.totalCount) SplitRoomStatus.FULL else SplitRoomStatus.OPEN)
        }
        if (find(roomId).isFull) serverScope.launch { runOrder(roomId) }
    }

    /** 서버 흉내: 접수 → 완료까지 한 단계씩 넘기며 알린다. */
    private suspend fun runOrder(roomId: Long) {
        FakeGroupBuyData.orderSteps.forEach { (status, title, body) ->
            delay(FakeGroupBuyData.STEP_MS)
            if (status == OrderStatus.PLACED) {
                val room = _rooms.value.firstOrNull { it.id == roomId } ?: return
                if (!room.isJoined) return
                val order = FakeGroupBuyData.order(room, nextOrderId++, LocalDateTime.now().withNano(0).toString(), placedAddress)
                orders[roomId] = order
            }
            val order = FakeGroupBuyData.advance(orders.getValue(roomId), status)
            orders[roomId] = order
            updateRoom(roomId) { it.copy(orderStatus = status) }
            push.receive(FcmEvent(FcmType.ORDER_STATUS_CHANGED, order.id, title, body, roomId = roomId))
        }
    }

    override suspend fun splitOrder(roomId: Long): Result<OrderDetailDto> =
        runCatching { orders[roomId] ?: throw NoSuchElementException("아직 접수되지 않은 소분 구매예요.") }

    override suspend fun quote(roomId: Long, quantity: Int, at: LatLng?): Result<SplitQuote> = runCatching {
        val room = find(roomId)
        checkQuantity(room, quantity)
        FakeGroupBuyData.quote(room, quantity)
    }

    override suspend fun putSmallCart(roomId: Long, quantity: Int): Result<SmallCartItem> = quote(roomId, quantity).map { q ->
        SmallCartItem(find(roomId), q).also { _smallCart.value = it }
    }

    private var placedAddress = FakeGroupBuyData.ADDRESS

    override suspend fun placeSmallOrder(address: String, at: LatLng): Result<Long> = runCatching {
        val item = _smallCart.value ?: throw IllegalStateException("담은 소액 구매 상품이 없어요.")
        delay(300)
        placedAddress = address
        setMyQuantity(item.room.id, item.quote.quantity)
        _smallCart.value = null
        nextOrderId++
    }
}
