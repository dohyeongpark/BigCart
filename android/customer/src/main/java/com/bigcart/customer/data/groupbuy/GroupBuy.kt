package com.bigcart.customer.data.groupbuy

import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.SplitRoomStatus
import com.bigcart.customer.data.location.LatLng
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate

/*
 * 소분 구매(묶음 상품을 여러 사람이 필요한 개수만큼 나눠 사기) 화면들이 함께 쓰는 모델.
 * 피그마 docs/figma/update(2026-12-22) 기준.
 *
 * 앱은 금액을 계산하지 않는다: 소분 단가·상품 금액·대행 수수료·배달비·합계는 모두 서버가 준 값을 표시만 한다.
 */

/** 소분 구매 매장. 매장 API(GET /api/stores)의 코스트코 대구점·대구혁신도시점. [id] 는 서버 매장 id. */
data class SplitStore(val id: Long, val name: String)

/**
 * 나눌 묶음 상품. [bundleCount] 는 규격의 마지막 x 뒤 숫자이고, 모인 수량·모집 완료도 이 개수로 센다.
 * [unitPrice] = 묶음가 ÷ 묶음 수량을 100원 단위로 올린 값(서버가 계산해 준다).
 * 예) 매운라면 250 × 12, 25,000원 → 개당 2,100원.
 */
data class SplitProduct(
    val id: Long,
    val name: String,
    /** 묶음 규격. 예) "250 × 12", "120g x 30개". */
    val spec: String,
    val bundlePrice: Int,
    val bundleCount: Int,
    val unitPrice: Int,
    /** 상품 추가 목록에 카테고리 탭처럼 보여 줄 값(상품 API). */
    val category: String = "",
    val imageUrl: String? = null,
    val orderCount: Int = 0,
) {
    /** 목록·장바구니에 쓰는 전체 이름. 상품 API 의 이름에는 규격이 이미 들어 있어 다시 붙이지 않는다. */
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
    /** 아직 남은 개수. */
    val remainingCount: Int get() = (product.bundleCount - collectedCount).coerceAtLeast(0)
    /** 내가 고를 수 있는 최대 수량. 내 몫은 이미 모인 수량에 들어 있어 더한다. */
    val maxMyQuantity: Int get() = remainingCount + myQuantity
}

/** 소분 구매 방. 상품이 여러 개일 수 있고, 모든 상품이 다 차야 모집이 끝난다. */
data class SplitRoom(
    val id: Long,
    val title: String,
    val store: SplitStore,
    val items: List<SplitRoomItem>,
    /** 참여자 1명당 배달비. */
    val deliveryFeePerMember: Int,
    /** 모집 상태(서버 값). */
    val status: SplitRoomStatus = SplitRoomStatus.OPEN,
    val deliveryDate: LocalDate? = null,
    /** 내가 만든 방(방장). 방 삭제를 할 수 있다. */
    val isHost: Boolean = false,
    /** 접수된(다 모인) 방에서 내 주문의 상태(서버 값). 접수 전이거나 참여하지 않았으면 null. */
    val orderStatus: OrderStatus? = null,
) {
    /** 내가 고른 개수(모든 상품의 합). 참여하지 않았으면 0(방장도 참여해야 센다). */
    val myQuantity: Int get() = items.sumOf { it.myQuantity }
    /** 상품 id → 내가 고른 개수. */
    val myQuantities: Map<Long, Int> get() = items.filter { it.myQuantity > 0 }.associate { it.product.id to it.myQuantity }
    /** 다 모여 접수된 방. 참여·수량 수정·나가기·삭제를 할 수 없다. */
    val isFull: Boolean get() = status == SplitRoomStatus.FULL
    val isJoined: Boolean get() = myQuantity > 0
    /** 방장이거나 이미 참여한 방. */
    val isMine: Boolean get() = isHost || isJoined

    /** 금액의 줄마다 상품을 붙인다. */
    fun linesOf(quote: SplitQuote): List<Pair<SplitProduct, SplitQuoteItem>> =
        quote.items.mapNotNull { line -> items.firstOrNull { it.product.id == line.productId }?.let { it.product to line } }
}

/** 고른 상품 하나의 금액(서버 계산). */
data class SplitQuoteItem(val productId: Long, val quantity: Int, val unitPrice: Int, val amount: Int)

/** 수량 선택·장바구니·주문서에 보여 줄 금액(서버가 계산한 값). */
data class SplitQuote(
    val items: List<SplitQuoteItem>,
    val itemsAmount: Int,
    /** 대행 수수료. 일반 주문과 같은 규칙(상품 금액의 10%, 100원 단위로 올림). */
    val serviceFee: Int,
    val deliveryFee: Int,
    /** 배달비를 내는 참여자 수(나 1명). */
    val members: Int,
    val total: Int,
    /** 배송지가 매장 20km 안인지(서버 판정). 좌표 없이 받은 금액이면 판정하지 않고 true. */
    val deliveryAvailable: Boolean = true,
    val deliveryUnavailableReason: String? = null,
) {
    /** 상품 id → 개수. 화면에서 고른 수량의 금액이 맞는지 비교할 때 쓴다. */
    val quantities: Map<Long, Int> get() = items.associate { it.productId to it.quantity }
}

/** 장바구니 "소액 구매" 탭에 담긴 것. 한 번에 한 방의 것만 담는다(피그마 흐름 기준). */
data class SmallCartItem(
    val room: SplitRoom,
    val quote: SplitQuote,
)

/**
 * 소분 구매 저장소. 실제 구현은 [com.bigcart.customer.data.remote.RemoteGroupBuyRepository](서버 SplitRoomController).
 * 수량은 "상품 id → 낱개 수(1부터)"로 주고받고, 고르지 않은 상품은 넣지 않는다.
 */
interface GroupBuyRepository {
    /** 마지막으로 받은 방 목록. 다른 사람의 참여는 [refresh] 를 불러야 보인다. */
    val rooms: StateFlow<List<SplitRoom>>
    suspend fun refresh(): Result<Unit>

    /** 방 만들기: 매장 고르기. */
    suspend fun stores(): Result<List<SplitStore>>
    /** 방 만들기: 나눌 수 있는 상품 전체. 매장과 상관없이 같다. */
    suspend fun products(): Result<List<SplitProduct>>
    suspend fun createRoom(title: String, store: SplitStore, products: List<SplitProduct>): Result<SplitRoom>

    /** 방장이 방을 지운다. 다른 참여자가 있으면 실패한다. 방장의 주문은 환불된다. */
    suspend fun deleteRoom(roomId: Long): Result<Unit>
    /** 이미 참여한 방의 내 수량 수정. [quantities] 는 최종 수량이고, 뺀 상품은 사지 않는다. */
    suspend fun changeMyQuantity(roomId: Long, quantities: Map<Long, Int>): Result<SplitRoom>
    /** 방에서 나간다. 내 주문이 취소되고 전액 환불된다. */
    suspend fun leave(roomId: Long): Result<Unit>

    /** 수량별 금액. [at] 은 배송지 좌표이고, 있으면 20km 판정도 받는다. */
    suspend fun quote(roomId: Long, quantities: Map<Long, Int>, at: LatLng? = null): Result<SplitQuote>

    /** 장바구니 소액 구매 탭. 일반 구매 탭을 오가도 유지되고, 서버에 저장하지 않아 앱을 끄면 비워진다. */
    val smallCart: StateFlow<SmallCartItem?>
    suspend fun putSmallCart(roomId: Long, quantities: Map<Long, Int>): Result<SmallCartItem>

    /** 소액 장바구니에 담은 것으로 방에 참여한다(모의 결제). 성공하면 소액 장바구니를 비우고 주문 번호를 돌려준다. */
    suspend fun placeSmallOrder(address: String, at: LatLng): Result<Long>

    /** 그 방에서 내 몫의 주문. 일반 주문 상세와 같은 모양이라 같은 진행 바·품목 카드로 보여 준다. */
    suspend fun splitOrder(roomId: Long): Result<OrderDetailDto>
}
