package com.bigcart.customer.data.groupbuy

import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.OrderDetailDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/*
 * 소분 구매(묶음 상품을 여러 사람이 필요한 개수만큼 나눠 사기) 화면들이 함께 쓰는 모델.
 * 피그마 docs/figma/update(2026-12-22) 기준.
 *
 * 앱은 금액을 계산하지 않는다: 소분 단가·상품 금액·대행 수수료·배달비·합계는 모두 저장소(나중엔 서버)가 준 값을 표시만 한다.
 * TODO(B-서버): 소분 구매 API 가 아직 없다. 경로·필드는 TODO(명세 9장) 로 정해지면 Remote 저장소를 만든다.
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

/** 소분 구매 방. 방 하나에 상품이 여러 개일 수 있지만, 목록·상세·수량 선택은 첫 상품([mainProduct]) 기준. */
data class SplitRoom(
    val id: Long,
    val title: String,
    val store: SplitStore,
    val products: List<SplitProduct>,
    /** 지금까지 참여자들이 고른 개수(첫 상품 기준). */
    val collectedCount: Int,
    /** 참여자 1명당 배달비. */
    val deliveryFeePerMember: Int,
    /** 내가 만든 방(방장). 방 삭제와 내 수량 설정을 할 수 있다. */
    val isHost: Boolean = false,
    /** 내가 나눠 사기로 한 개수. 방장은 0개일 수 있다. */
    val myQuantity: Int = 0,
    /** 접수된 내 소분 구매 주문의 상태(서버 값). 접수 전이면 null. 접수된 뒤에는 수량 수정·방 삭제를 할 수 없다. */
    val orderStatus: OrderStatus? = null,
) {
    val mainProduct: SplitProduct get() = products.first()
    val totalCount: Int get() = mainProduct.bundleCount
    /** 아직 남은 개수. */
    val remainingCount: Int get() = (totalCount - collectedCount).coerceAtLeast(0)
    val isFull: Boolean get() = remainingCount == 0
    /** 방장이거나 이미 참여한 방. 방 상세가 "내 수량 수정" 화면으로 바뀐다. */
    val isMine: Boolean get() = isHost || myQuantity > 0
    /** 내가 고를 수 있는 수량. 내 몫은 이미 모인 수량에 들어 있어 최대에 더한다. 방장만 0개를 고를 수 있다. */
    val minMyQuantity: Int get() = if (isHost) 0 else 1
    val maxMyQuantity: Int get() = remainingCount + myQuantity
}

/** 수량 선택·장바구니·주문서에 보여 줄 금액(저장소가 계산한 값). */
data class SplitQuote(
    val quantity: Int,
    val itemsAmount: Int,
    /** 대행 수수료. 일반 주문과 같은 규칙(상품 금액의 10%, 100원 단위로 올림). */
    val serviceFee: Int,
    val deliveryFee: Int,
    /** 배달비를 내는 참여자 수(나 1명). */
    val members: Int,
    val total: Int,
)

/** 장바구니 "소액 구매" 탭에 담긴 것. 한 번에 한 방의 상품만 담는다(피그마 흐름 기준). */
data class SmallCartItem(
    val room: SplitRoom,
    val quote: SplitQuote,
)

/** 소액 주문서의 배송 시간대. [closed] 면 마감(선택 불가). */
data class SplitTimeSlot(val id: String, val label: String, val closed: Boolean)

/** 소액 주문서에 보여 줄 배송 정보. */
data class SmallCheckoutInfo(
    /** "12월 19일 (토)" */
    val dateLabel: String,
    val address: String,
    val slots: List<SplitTimeSlot>,
)

/**
 * 소분 구매 저장소. 지금은 [com.bigcart.customer.data.fake.FakeGroupBuyRepository] 만 있다.
 * TODO(B-서버): 방 목록·개설·삭제·참여(수량 담기)·내 수량 수정·소액 주문 API. TODO(명세 9장)
 */
interface GroupBuyRepository {
    /** 방 목록(새로 만든 방이 맨 위). */
    val rooms: Flow<List<SplitRoom>>
    suspend fun room(roomId: Long): Result<SplitRoom>

    /** 방 만들기: 매장 고르기. */
    suspend fun stores(): Result<List<SplitStore>>
    /** 방 만들기: 그 매장에서 나눌 수 있는 상품 전체(이름이 "숫자 x 숫자" 형식인 것만). */
    suspend fun products(storeId: Long): Result<List<SplitProduct>>
    suspend fun createRoom(title: String, store: SplitStore, products: List<SplitProduct>): Result<SplitRoom>

    /** 방장이 방을 지운다. TODO(B-서버): 다른 참여자가 이미 결제한 방을 지울 때의 환불·알림. */
    suspend fun deleteRoom(roomId: Long): Result<Unit>
    /** 내 수량 수정(방장·참여자). TODO(B-서버): 결제한 참여자가 수량을 바꿀 때의 추가 결제·환불. */
    suspend fun changeMyQuantity(roomId: Long, quantity: Int): Result<SplitRoom>

    /** 수량 선택·내 수량 수정 화면의 금액. */
    suspend fun quote(roomId: Long, quantity: Int): Result<SplitQuote>

    /** 장바구니 소액 구매 탭. 일반 구매 탭을 오가도 유지된다. */
    val smallCart: StateFlow<SmallCartItem?>
    suspend fun putSmallCart(roomId: Long, quantity: Int): Result<SmallCartItem>

    suspend fun smallCheckoutInfo(): Result<SmallCheckoutInfo>
    /** 소액 주문 결제. 성공하면 소액 장바구니를 비우고 주문 번호를 돌려준다. */
    suspend fun placeSmallOrder(slotId: String): Result<Long>

    /**
     * 접수된 방에서 내 몫의 주문. 일반 주문 상세와 같은 모양이라 같은 진행 바·품목 카드로 보여 준다.
     * TODO(B-서버): 참여자마다 orders 한 건을 만들고 방 번호로 내 주문을 돌려준다. TODO(명세 9장)
     */
    suspend fun splitOrder(roomId: Long): Result<OrderDetailDto>
}
