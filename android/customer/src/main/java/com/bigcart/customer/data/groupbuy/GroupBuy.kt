package com.bigcart.customer.data.groupbuy

import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.SplitProductDto
import com.bigcart.core.network.dto.SplitQuoteResponse
import com.bigcart.core.network.dto.SplitRoomDto
import com.bigcart.core.network.dto.SplitRoomStatus
import com.bigcart.customer.data.location.LatLng
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/*
 * 소분 구매(묶음 상품을 여러 사람이 필요한 개수만큼 나눠 사기) 화면들이 함께 쓰는 모델.
 * 규칙과 API 는 docs/BigCart 소분 구매 서버 작업.md.
 *
 * 앱은 금액을 계산하지 않는다: 소분 단가·상품 금액·대행 수수료·배달비·합계는 모두 서버가 준 값을 표시만 한다.
 */

/** 소분 구매 매장(GET /api/stores). */
data class SplitStore(val id: Long, val name: String)

/**
 * 나눌 묶음 상품. [bundleCount] 와 [unitPrice](묶음가 ÷ 낱개 수, 100원 단위로 올림)는 서버가 정한다.
 */
data class SplitProduct(
    val id: Long,
    val name: String,
    /** 묶음 규격. 예) "250 × 12", "120g x 30개". */
    val spec: String,
    val bundlePrice: Int,
    val bundleCount: Int,
    val unitPrice: Int,
    val imageUrl: String? = null,
) {
    /** 목록·장바구니에 쓰는 전체 이름. 서버 상품 이름에는 규격이 이미 들어 있어 다시 붙이지 않는다. */
    val fullName: String get() = if (spec in name) name else "$name $spec"
}

/**
 * 방 하나에서 함께 나눌 수 있는 상품 종류 수. 서버도 같은 수로 막는다.
 * TODO: 5개는 임시로 정한 값이다. 팀이 정하면 서버(CreateSplitRoomRequestDto)와 함께 바꾼다.
 */
const val MAX_SPLIT_PRODUCTS = 5

/** 방에서 나누는 상품 하나. */
data class SplitRoomItem(
    val product: SplitProduct,
    /** 지금까지 참여자들이 고른 개수. */
    val collectedCount: Int = 0,
    /** 내가 나눠 사기로 한 개수. 고르지 않았으면 0. */
    val myQuantity: Int = 0,
) {
    val totalCount: Int get() = product.bundleCount
    /** 아직 남은 개수. */
    val remainingCount: Int get() = (totalCount - collectedCount).coerceAtLeast(0)
    /** 내가 고를 수 있는 가장 큰 수량. 내 몫은 이미 모인 수량에 들어 있어 더한다. */
    val maxMyQuantity: Int get() = remainingCount + myQuantity
}

/** 소분 구매 방. 상품이 여러 개일 수 있고, 모든 상품이 다 차야 모집이 끝난다. */
data class SplitRoom(
    val id: Long,
    val title: String,
    val store: SplitStore,
    /** 방장이 고른 순서. */
    val items: List<SplitRoomItem>,
    /** 참여자 1명당 배달비. */
    val deliveryFeePerMember: Int,
    /** 배송하는 날. 소분 주문은 시간대를 정하지 않는다. */
    val deliveryDate: LocalDate,
    /** 모집 마감(한국 시각). */
    val closesAt: LocalDateTime,
    val status: SplitRoomStatus = SplitRoomStatus.OPEN,
    /** 내가 만든 방(방장). */
    val isHost: Boolean = false,
    /** 내 소분 주문 번호. 참여하지 않았으면 null. */
    val myOrderId: Long? = null,
) {
    /** 내가 고른 개수(모든 상품의 합). 참여하지 않았으면 0. */
    val myQuantity: Int get() = items.sumOf { it.myQuantity }
    /** 상품 id → 내가 고른 개수. 고르지 않은 상품은 없다. */
    val myQuantities: Map<Long, Int> get() = items.filter { it.myQuantity > 0 }.associate { it.product.id to it.myQuantity }
    /** 모집 완료. 남은 개수가 아니라 서버 상태로 본다. */
    val isFull: Boolean get() = status == SplitRoomStatus.FULL
    val isJoined: Boolean get() = myOrderId != null
    /** 방장이거나 이미 참여한 방. */
    val isMine: Boolean get() = isHost || isJoined

    /** 모집 중. 이때만 참여·수량 수정·나가기·삭제를 할 수 있다(최종 판단은 서버). */
    fun isRecruiting(now: LocalDateTime = LocalDateTime.now(ZoneId.of("Asia/Seoul"))): Boolean =
        status == SplitRoomStatus.OPEN && now.isBefore(closesAt)

    /** 견적의 줄마다 상품을 붙인다. */
    fun linesOf(quote: SplitQuote): List<Pair<SplitProduct, SplitQuoteItem>> =
        quote.items.mapNotNull { line -> items.firstOrNull { it.product.id == line.productId }?.let { it.product to line } }
}

/** 고른 상품 하나의 금액(서버 계산). */
data class SplitQuoteItem(val productId: Long, val quantity: Int, val unitPrice: Int, val amount: Int)

/** 수량 선택·장바구니·주문서에 보여 줄 금액(서버 견적). */
data class SplitQuote(
    val items: List<SplitQuoteItem>,
    val itemsAmount: Int,
    val serviceFee: Int,
    val deliveryFee: Int,
    val total: Int,
    /** 서버의 20km 판정. 좌표 없이 받은 견적이면 true. */
    val deliveryAvailable: Boolean = true,
    val deliveryUnavailableReason: String? = null,
) {
    /** 상품 id → 개수. 화면에서 고른 수량의 금액이 맞는지 비교할 때 쓴다. */
    val quantities: Map<Long, Int> get() = items.associate { it.productId to it.quantity }
}

/** 장바구니 "소액 구매" 탭에 담긴 것. 한 번에 한 방의 상품만 담는다(피그마 흐름 기준). 서버는 담아 둔 수량을 맡아 두지 않는다. */
data class SmallCartItem(
    val room: SplitRoom,
    val quote: SplitQuote,
)

/**
 * 소분 구매 저장소. 메서드는 서버 SplitRoomController 와 1:1 이고, 소액 장바구니만 앱 메모리에 둔다.
 * 수량은 "상품 id → 낱개 수(1개부터)"로 주고받고, 고르지 않은 상품은 넣지 않는다.
 */
interface GroupBuyRepository {
    /** 마지막으로 받은 방 목록(서버가 준 순서). 아직 받지 못했으면 null. */
    val rooms: StateFlow<List<SplitRoom>?>
    suspend fun refreshRooms(): Result<Unit>
    /** 방 하나를 다시 받아 [rooms] 에도 반영한다. */
    suspend fun room(roomId: Long): Result<SplitRoom>

    /** 방 만들기: 매장 고르기. */
    suspend fun stores(): Result<List<SplitStore>>
    /** 방 만들기: 나눌 수 있는 상품 전체(서버가 고른 상품만). */
    suspend fun products(): Result<List<SplitProduct>>
    suspend fun createRoom(title: String, storeId: Long, productIds: List<Long>): Result<SplitRoom>

    /** 방장이 방을 지운다. 다른 참여자가 있으면 실패하고, 내 주문은 함께 환불된다. */
    suspend fun deleteRoom(roomId: Long): Result<Unit>
    /** 참여한 방의 내 수량을 최종 수량 [quantities] 로 바꾼다. 뺀 상품은 사지 않는다. */
    suspend fun changeMyQuantity(roomId: Long, quantities: Map<Long, Int>): Result<SplitRoom>
    /** 참여한 방에서 나간다(전액 환불). 방장은 나갈 수 없어 서버가 거절한다. */
    suspend fun leave(roomId: Long): Result<Unit>

    /** 수량별 금액. [point] 를 주면 배송 가능 여부도 판정한다. */
    suspend fun quote(roomId: Long, quantities: Map<Long, Int>, point: LatLng? = null): Result<SplitQuote>

    /** 장바구니 소액 구매 탭. 일반 구매 탭을 오가도 유지되고, 계정이 바뀌면 비운다. */
    val smallCart: StateFlow<SmallCartItem?>
    suspend fun putSmallCart(roomId: Long, quantities: Map<Long, Int>): Result<SmallCartItem>

    /** 소액 장바구니에 담은 것을 결제해 방에 참여한다. 성공하면 장바구니를 비우고 주문 번호를 돌려준다. */
    suspend fun placeSmallOrder(address: String, point: LatLng): Result<Long>

    /** 이 방의 내 주문. 일반 주문 상세와 같은 모양이다. */
    suspend fun splitOrder(roomId: Long): Result<OrderDetailDto>
}

fun SplitProductDto.toSplitProduct() = SplitProduct(id, name, spec, bundlePrice, bundleCount, unitPrice, imageUrl)

fun SplitRoomDto.toSplitRoom() = SplitRoom(
    id = id, title = title, store = SplitStore(store.id, store.name),
    items = products.map { SplitRoomItem(it.product.toSplitProduct(), it.collectedCount, it.myQuantity) }, deliveryFeePerMember = deliveryFee,
    deliveryDate = LocalDate.parse(deliveryDate), closesAt = LocalDateTime.parse(closesAt),
    status = status, isHost = isHost, myOrderId = myOrderId,
)

fun SplitQuoteResponse.toSplitQuote() =
    SplitQuote(
        items.map { SplitQuoteItem(it.productId, it.quantity, it.unitPrice, it.amount) },
        itemsAmount, serviceFee, deliveryFee, totalAmount, deliveryAvailable, deliveryUnavailableReason,
    )
