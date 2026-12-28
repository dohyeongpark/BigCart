package com.bigcart.customer.data.groupbuy

import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.SplitProductDto
import com.bigcart.core.network.dto.SplitQuoteResponse
import com.bigcart.core.network.dto.SplitRoomDto
import com.bigcart.core.network.dto.SplitRoomStatus
import com.bigcart.customer.data.location.LatLng
import kotlinx.coroutines.flow.MutableStateFlow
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

/** 방 목록을 한 번에 받는 건수(내 방 제외). 서버의 기본값과 같다. */
const val SPLIT_ROOM_PAGE_SIZE = 50

/** 방 목록 순서(서버와 같다): 모집 중인 방이 위, 다 찬 방이 아래, 각각 최신순. */
val SPLIT_ROOM_ORDER: Comparator<SplitRoom> = compareBy<SplitRoom> { it.isFull }.thenByDescending { it.id }

/**
 * 방 목록에서 다음 묶음을 받을 자리: 앞에서 받은 마지막 방(내 방 제외)의 상태와 번호.
 * 상태는 받았을 때의 값이다. 그 방이 그사이 다 찼어도 모집 중인 방의 그 자리부터 이어 받는다.
 */
data class SplitRoomCursor(val status: SplitRoomStatus, val id: Long) {
    /** 목록 순서로 이 자리가 [other] 보다 앞인지. */
    fun isBefore(other: SplitRoomCursor): Boolean = isBefore(other.status == SplitRoomStatus.FULL, other.id)

    /** [room] 이 목록 순서로 이 자리보다 뒤에 오는지(아직 받지 않은 쪽인지). */
    fun isBefore(room: SplitRoom): Boolean = isBefore(room.isFull, room.id)

    private fun isBefore(full: Boolean, otherId: Long): Boolean {
        val cursorFull = status == SplitRoomStatus.FULL
        return if (cursorFull == full) id > otherId else !cursorFull
    }
}

/** 방 목록에서 아직 받지 않은 뒤쪽. 모집 중인 방이 먼저 오므로, 다 찬 방까지 받았으면 모집 중인 방은 더 없다. */
enum class MoreRooms {
    /** 다 받았다. */
    None,
    /** 모집 중인 방이 더 있을 수 있다(그 뒤에 다 찬 방도). */
    Recruiting,
    /** 다 찬 방만 남았다. */
    FullOnly,
}

private val NO_MORE_ROOMS: StateFlow<MoreRooms> = MutableStateFlow(MoreRooms.None)

/**
 * 소분 구매 저장소. 메서드는 서버 SplitRoomController 와 1:1 이고, 소액 장바구니만 앱 메모리에 둔다.
 * 수량은 "상품 id → 낱개 수(1개부터)"로 주고받고, 고르지 않은 상품은 넣지 않는다.
 */
interface GroupBuyRepository {
    /**
     * 지금까지 받은 방 목록([SPLIT_ROOM_ORDER] 순서). 아직 받지 못했으면 null.
     * 내 방(방장이거나 참여한 방)은 모두 있고, 그 밖의 방은 [SPLIT_ROOM_PAGE_SIZE] 건씩 받는다([moreRooms]).
     */
    val rooms: StateFlow<List<SplitRoom>?>

    /** 첫 묶음부터 지금까지 받아 둔 만큼 다시 받는다. 이어 받은 묶음을 버리지 않는다. */
    suspend fun refreshRooms(): Result<Unit>

    /** [rooms] 뒤에 더 받을 방이 있는지. */
    val moreRooms: StateFlow<MoreRooms> get() = NO_MORE_ROOMS

    /** 다음 묶음을 받아 [rooms] 에 붙인다. 더 없으면 아무것도 하지 않는다. */
    suspend fun loadMoreRooms(): Result<Unit> = Result.success(Unit)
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

    /**
     * 소액 장바구니에 담은 것을 결제해 방에 참여한다. 성공하면 장바구니를 비우고 주문 번호를 돌려준다.
     * [expectedAmount] 는 결제 버튼을 누를 때 화면에 보이던 결제 금액이다. 서버가 계산한 금액과 다르면
     * ORDER_AMOUNT_CHANGED 로 실패하고 참여되지 않는다. null 이면 서버가 비교하지 않는다.
     */
    suspend fun placeSmallOrder(address: String, point: LatLng, expectedAmount: Int? = null): Result<Long>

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
