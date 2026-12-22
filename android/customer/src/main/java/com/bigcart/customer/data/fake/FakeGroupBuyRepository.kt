package com.bigcart.customer.data.fake

import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.data.groupbuy.SmallCartItem
import com.bigcart.customer.data.groupbuy.SmallCheckoutInfo
import com.bigcart.customer.data.groupbuy.SplitProduct
import com.bigcart.customer.data.groupbuy.SplitQuote
import com.bigcart.customer.data.groupbuy.SplitRoom
import com.bigcart.customer.data.groupbuy.SplitStore
import com.bigcart.customer.data.groupbuy.SplitTimeSlot
import com.bigcart.customer.data.groupbuy.toSplitProductOrNull
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.category.getAllProducts
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** 소분 구매 가짜 데이터(처음부터 열려 있는 방·배송 시간대). 매장과 나눌 상품은 상품 API 에서 온다. */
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

    val ramenRoom = SplitRoom(1, "라면 한 봉지도 좋아요", costco, listOf(ramen), 4, DELIVERY_FEE_PER_MEMBER)
    val yogurtRoom = SplitRoom(2, "그릭요거트 같이 나눠요", costcoInnovation, listOf(yogurt), 3, DELIVERY_FEE_PER_MEMBER)

    fun quote(room: SplitRoom, quantity: Int): SplitQuote {
        val items = room.mainProduct.unitPrice * quantity
        val fee = fakeServiceFee(items)
        return SplitQuote(
            quantity = quantity, itemsAmount = items, serviceFee = fee, deliveryFee = room.deliveryFeePerMember,
            members = 1, total = items + fee + room.deliveryFeePerMember,
        )
    }

    val checkoutInfo = SmallCheckoutInfo(
        dateLabel = "12월 19일 (토)",
        address = "대구 북구 예시로 24 · 302호",
        slots = listOf(
            SplitTimeSlot("14-16", "14:00–16:00", closed = true),
            SplitTimeSlot("16-18", "16:00–18:00", closed = false),
            SplitTimeSlot("18-20", "18:00–20:00", closed = false),
        ),
    )
}

/**
 * 소분 구매 저장소. 매장·나눌 상품은 상품 API([ProductRepository])에서 읽고,
 * 방·소액 장바구니·주문은 서버 API 가 없어 메모리에만 둔다(앱을 끄면 처음 상태).
 * TODO(B-서버): RemoteGroupBuyRepository 로 교체(RepositoryModule 의 @Binds 한 줄).
 */
@Singleton
class FakeGroupBuyRepository @Inject constructor(private val productRepo: ProductRepository) : GroupBuyRepository {
    private val _rooms = MutableStateFlow(listOf(FakeGroupBuyData.ramenRoom, FakeGroupBuyData.yogurtRoom))
    override val rooms: Flow<List<SplitRoom>> = _rooms.asStateFlow()

    private val _smallCart = MutableStateFlow<SmallCartItem?>(null)
    override val smallCart: StateFlow<SmallCartItem?> = _smallCart.asStateFlow()

    private var nextRoomId = 100L
    private var nextOrderId = 5_000L

    private fun find(roomId: Long): SplitRoom =
        _rooms.value.firstOrNull { it.id == roomId } ?: throw NoSuchElementException("방을 찾을 수 없어요.")

    override suspend fun room(roomId: Long): Result<SplitRoom> = runCatching { find(roomId) }

    override suspend fun stores(): Result<List<SplitStore>> =
        productRepo.getStores().map { stores -> stores.map { SplitStore(it.id, it.name) } }

    override suspend fun products(storeId: Long): Result<List<SplitProduct>> =
        productRepo.getAllProducts(storeId, category = null, sort = null)
            .map { list -> list.mapNotNull { it.toSplitProductOrNull(FakeGroupBuyData::unitPriceOf) } }

    override suspend fun createRoom(title: String, store: SplitStore, products: List<SplitProduct>): Result<SplitRoom> = runCatching {
        require(products.isNotEmpty()) { "나눌 상품을 골라 주세요." }
        delay(300)
        val room = SplitRoom(nextRoomId++, title.ifBlank { "함께 나눠요" }, store, products, 0, FakeGroupBuyData.DELIVERY_FEE_PER_MEMBER, isHost = true)
        _rooms.update { listOf(room) + it }
        room
    }

    override suspend fun deleteRoom(roomId: Long): Result<Unit> = runCatching {
        check(find(roomId).isHost) { "내가 만든 방만 삭제할 수 있어요." }
        delay(300)
        _rooms.update { rooms -> rooms.filterNot { it.id == roomId } }
    }

    override suspend fun changeMyQuantity(roomId: Long, quantity: Int): Result<SplitRoom> = runCatching {
        checkQuantity(find(roomId), quantity)
        delay(300)
        setMyQuantity(roomId, quantity)
        find(roomId)
    }

    private fun checkQuantity(room: SplitRoom, quantity: Int) =
        require(quantity in room.minMyQuantity..room.maxMyQuantity) { "고를 수 있는 수량은 ${room.maxMyQuantity}개까지예요." }

    /** 내 수량을 바꾸면 바뀐 만큼 모인 수량도 달라진다. */
    private fun setMyQuantity(roomId: Long, quantity: Int) = _rooms.update { rooms ->
        rooms.map { if (it.id == roomId) it.copy(collectedCount = it.collectedCount - it.myQuantity + quantity, myQuantity = quantity) else it }
    }

    override suspend fun quote(roomId: Long, quantity: Int): Result<SplitQuote> = runCatching {
        val room = find(roomId)
        checkQuantity(room, quantity)
        FakeGroupBuyData.quote(room, quantity)
    }

    override suspend fun putSmallCart(roomId: Long, quantity: Int): Result<SmallCartItem> = quote(roomId, quantity).map { q ->
        SmallCartItem(find(roomId), q).also { _smallCart.value = it }
    }

    override suspend fun smallCheckoutInfo(): Result<SmallCheckoutInfo> = Result.success(FakeGroupBuyData.checkoutInfo)

    override suspend fun placeSmallOrder(slotId: String): Result<Long> = runCatching {
        val item = _smallCart.value ?: throw IllegalStateException("담은 소액 구매 상품이 없어요.")
        val slot = FakeGroupBuyData.checkoutInfo.slots.first { it.id == slotId }
        check(!slot.closed) { "마감된 시간대예요." }
        delay(300)
        setMyQuantity(item.room.id, item.quote.quantity)
        _smallCart.value = null
        nextOrderId++
    }
}
