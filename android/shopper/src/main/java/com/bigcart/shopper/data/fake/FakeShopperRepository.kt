package com.bigcart.shopper.data.fake

import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.model.ReceiveType
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.PickupVerifyResponse
import com.bigcart.core.network.dto.ReceiptCheckDto
import com.bigcart.core.network.dto.ReceiptLineDto
import com.bigcart.core.network.dto.Role
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperOrderItemDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.shopper.data.repository.ShopperRepository
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

/*
 * 가짜 쇼퍼 저장소: 서버 없이 쇼퍼 화면을 눈으로 확인하기 위한 고정 데이터.
 * 버튼 동작이 없으므로 화면 단계별 모습을 보려고 주문마다 다른 상태를 넣었다.
 * 금액(itemsAmount·refundAmount·paidAmount)은 "서버가 줬다고 가정한 값"을 고정으로 넣었을 뿐, 앱 계산이 아니다.
 * 데이터는 기획서 화면 예시(주문 #1024, 코스트코 대구점, 픽업존 A-03)와 같은 가상 데이터.
 */

private const val FAKE_DELAY = 300L

object FakeShopperData {
    private const val STORE = "코스트코 대구점"
    private const val DAIRY = "냉장 · 유제품 구역"
    private const val BAKERY = "베이커리 구역"
    private const val MEAT = "정육 · 수산 구역"
    private const val PRODUCE = "채소 · 과일 구역"
    private const val LIVING = "생활용품 구역"

    /** 기획서 ⑤ 화면 그대로: 2/4 담음, 우유 대기, 베이글 품절. */
    private val shopping = ShopperOrderDetailDto(
        id = 1024, storeName = STORE, status = OrderStatus.SHOPPING, receiveType = ReceiveType.PICKUP,
        customerName = "김민지", customerPhone = "010-0000-0000",
        lockerName = "BigCart 픽업존 A-03", lockerAddress = "대구 수성구 ○○로 12 · 1층 보관함",
        arrivedAt = "2026-12-12T17:02:00",
        items = listOf(
            ShopperOrderItemDto(1, 2, "무항생제 특란 30구", 1, 9_490, DAIRY, ItemStatus.PICKED),
            ShopperOrderItemDto(2, 3, "그릭요거트 1kg", 1, 7_980, DAIRY, ItemStatus.PICKED),
            ShopperOrderItemDto(3, 4, "우유 2.3L × 2", 1, 7_980, DAIRY, ItemStatus.PENDING),
            ShopperOrderItemDto(4, 1, "플레인 베이글 12입", 1, 8_990, BAKERY, ItemStatus.SOLD_OUT),
        ),
        itemsAmount = 34_440, refundAmount = 8_990,
        createdAt = "2026-12-12T16:40:00",
    )

    val myOrders = listOf(
        shopping,
        // 배정됨(매장 이동 중)
        ShopperOrderDetailDto(
            id = 1027, storeName = STORE, status = OrderStatus.ASSIGNED, receiveType = ReceiveType.DELIVERY,
            customerName = "최유나", customerPhone = "010-0000-0000", address = "대구 북구 침산동 ○○빌라 3층",
            items = listOf(
                ShopperOrderItemDto(31, 8, "버터 크루아상 12입", 1, 11_990, BAKERY, ItemStatus.PENDING),
                ShopperOrderItemDto(32, 11, "키친타올 12롤", 1, 18_990, LIVING, ItemStatus.PENDING),
            ),
            itemsAmount = 30_980, createdAt = "2026-12-12T17:10:00",
        ),
        // 결제 완료(배송 출발 전)
        ShopperOrderDetailDto(
            id = 1021, storeName = STORE, status = OrderStatus.PAID, receiveType = ReceiveType.DELIVERY,
            customerName = "정다은", customerPhone = "010-0000-0000", address = "대구 수성구 범어동 ○○아파트 101동",
            requestNote = "문 앞에 두고 벨 눌러 주세요", arrivedAt = "2026-12-12T15:30:00",
            items = listOf(
                ShopperOrderItemDto(41, 9, "바나나 2.5kg", 1, 5_990, PRODUCE, ItemStatus.PICKED),
                ShopperOrderItemDto(42, 10, "냉동 브로콜리 2.27kg", 1, 10_490, PRODUCE, ItemStatus.SOLD_OUT),
            ),
            itemsAmount = 16_480, refundAmount = 10_490, paidAmount = 5_990, paidAt = "2026-12-12T15:58:00",
            createdAt = "2026-12-12T15:05:00",
        ),
        // 배송 중 · 픽업존 → NFC 인증 화면으로 이어짐
        ShopperOrderDetailDto(
            id = 1019, storeName = STORE, status = OrderStatus.DELIVERING, receiveType = ReceiveType.PICKUP,
            customerName = "한지우", lockerName = "BigCart 픽업존 A-03", lockerAddress = "대구 수성구 ○○로 12 · 1층 보관함",
            arrivedAt = "2026-12-12T14:10:00",
            items = listOf(ShopperOrderItemDto(51, 6, "아보카도 6입", 1, 9_990, PRODUCE, ItemStatus.PICKED)),
            itemsAmount = 9_990, paidAmount = 9_990, paidAt = "2026-12-12T14:40:00",
            createdAt = "2026-12-12T13:50:00",
        ),
        // 배송 중 · 문 앞
        ShopperOrderDetailDto(
            id = 1018, storeName = STORE, status = OrderStatus.DELIVERING, receiveType = ReceiveType.DELIVERY,
            customerName = "오세훈", customerPhone = "010-0000-0000", address = "대구 중구 동인동 ○○오피스텔 805호",
            requestNote = "경비실에 맡겨 주세요", arrivedAt = "2026-12-12T13:20:00",
            items = listOf(ShopperOrderItemDto(61, 12, "3겹 화장지 30롤", 1, 21_990, LIVING, ItemStatus.PICKED)),
            itemsAmount = 21_990, paidAmount = 21_990, paidAt = "2026-12-12T13:45:00",
            createdAt = "2026-12-12T13:00:00",
        ),
        // 완료
        ShopperOrderDetailDto(
            id = 1012, storeName = STORE, status = OrderStatus.COMPLETED, receiveType = ReceiveType.PICKUP,
            customerName = "윤가람", lockerName = "BigCart 픽업존 B-01", lockerAddress = "대구 북구 ○○로 5 · 1층 보관함",
            arrivedAt = "2026-12-12T11:02:00",
            items = listOf(ShopperOrderItemDto(71, 2, "무항생제 특란 30구", 1, 9_490, DAIRY, ItemStatus.PICKED)),
            itemsAmount = 9_490, paidAmount = 9_490, paidAt = "2026-12-12T11:30:00", completedAt = "2026-12-12T12:02:00",
            createdAt = "2026-12-12T10:40:00",
        ),
    )

    val available = listOf(
        ShopperOrderDetailDto(
            id = 1025, storeName = STORE, status = OrderStatus.PLACED, receiveType = ReceiveType.DELIVERY,
            customerName = "이서준", address = "대구 수성구 범어동 ○○아파트 101동", requestNote = "문 앞에 두고 벨 눌러 주세요",
            items = listOf(
                ShopperOrderItemDto(11, 7, "미국산 삼겹살 2kg", 1, 32_900, MEAT, ItemStatus.PENDING),
                ShopperOrderItemDto(12, 9, "바나나 2.5kg", 1, 5_990, PRODUCE, ItemStatus.PENDING),
                ShopperOrderItemDto(13, 12, "3겹 화장지 30롤", 1, 21_990, LIVING, ItemStatus.PENDING),
            ),
            itemsAmount = 60_880, createdAt = "2026-12-12T17:05:00",
        ),
        ShopperOrderDetailDto(
            id = 1026, storeName = STORE, status = OrderStatus.PLACED, receiveType = ReceiveType.PICKUP,
            customerName = "박하늘", lockerName = "BigCart 픽업존 B-01", lockerAddress = "대구 북구 ○○로 5 · 1층 보관함",
            items = listOf(
                ShopperOrderItemDto(21, 5, "노르웨이 생연어 필렛 1kg", 1, 32_900, MEAT, ItemStatus.PENDING),
                ShopperOrderItemDto(22, 6, "아보카도 6입", 1, 9_990, PRODUCE, ItemStatus.PENDING),
            ),
            itemsAmount = 42_890, createdAt = "2026-12-12T17:08:00",
        ),
    )

    fun summary(d: ShopperOrderDetailDto) = ShopperOrderSummaryDto(
        id = d.id, storeName = d.storeName, status = d.status, receiveType = d.receiveType,
        customerName = d.customerName, itemCount = d.items.size, createdAt = d.createdAt,
        destination = d.lockerName ?: d.address,
    )
}

/** 가짜 NFC 태그 UID. 이 값이면 "다른 보관함" 오류를 돌려준다(디버그 화면의 테스트 버튼용). */
const val FAKE_WRONG_LOCKER_TAG = "FAKE-WRONG-LOCKER"

/** 가짜 NFC 태그 UID. 맞는 보관함으로 인증된다. */
const val FAKE_LOCKER_TAG = "FAKE-A03"

/**
 * 가짜 "서버". 서버 없이 쇼퍼 버튼 흐름을 끝까지 눌러 볼 수 있게, 서버가 할 상태 전이·금액 계산을 흉내 낸다.
 * 앱 화면은 이 결과를 표시만 한다(실제 판단은 서버 B 몫).
 */
@Singleton
class FakeShopperRepository @Inject constructor() : ShopperRepository {
    private val orders = (FakeShopperData.myOrders + FakeShopperData.available).associateBy { it.id }.toMutableMap()
    private val mine = FakeShopperData.myOrders.map { it.id }.toMutableSet()
    /** 주문별 영수증 인식 결과(금액 수정 반영). */
    private val receipts = mutableMapOf<Long, ReceiptCheckDto>()

    private fun now() = LocalDateTime.now().withNano(0).toString()
    private fun notFound() = Result.failure<Nothing>(ApiException(ApiErrorCode.NOT_FOUND))
    private fun error(code: ApiErrorCode) = Result.failure<Nothing>(ApiException(code))

    private suspend fun update(
        orderId: Long,
        allowed: Set<OrderStatus>,
        change: (ShopperOrderDetailDto) -> ShopperOrderDetailDto,
    ): Result<ShopperOrderDetailDto> {
        delay(FAKE_DELAY)
        val o = orders[orderId] ?: return notFound()
        if (o.status !in allowed) return error(ApiErrorCode.INVALID_STATUS)
        val n = change(o)
        orders[orderId] = n
        return Result.success(n)
    }

    override suspend fun getAvailableOrders(): Result<List<ShopperOrderSummaryDto>> {
        delay(FAKE_DELAY)
        return Result.success(orders.values.filter { it.id !in mine && it.status == OrderStatus.PLACED }.map(FakeShopperData::summary))
    }

    override suspend fun getMyOrders(): Result<List<ShopperOrderSummaryDto>> {
        delay(FAKE_DELAY)
        return Result.success(orders.values.filter { it.id in mine }.sortedByDescending { it.createdAt }.map(FakeShopperData::summary))
    }

    override suspend fun getOrder(orderId: Long): Result<ShopperOrderDetailDto> {
        delay(FAKE_DELAY)
        return orders[orderId]?.let { Result.success(it) } ?: notFound()
    }

    override suspend fun getProfile(): Result<MemberDto> {
        delay(FAKE_DELAY)
        return Result.success(MemberDto(id = 2, email = "shopper@bigcart.test", name = "김쇼퍼", phone = "010-0000-0000", role = Role.SHOPPER))
    }

    override suspend fun accept(orderId: Long) =
        update(orderId, setOf(OrderStatus.PLACED)) { it.copy(status = OrderStatus.ASSIGNED, customerPhone = it.customerPhone ?: "010-0000-0000") }
            .onSuccess { mine += orderId }

    override suspend fun arrive(orderId: Long, latitude: Double?, longitude: Double?) =
        update(orderId, setOf(OrderStatus.ASSIGNED)) { it.copy(status = OrderStatus.SHOPPING, arrivedAt = now()) }

    override suspend fun pick(orderId: Long, orderItemId: Long) = update(orderId, setOf(OrderStatus.SHOPPING)) { o ->
        o.copy(items = o.items.map { if (it.orderItemId == orderItemId) it.copy(status = ItemStatus.PICKED) else it })
    }

    override suspend fun soldOut(orderId: Long, orderItemId: Long) = update(orderId, setOf(OrderStatus.SHOPPING)) { o ->
        val items = o.items.map { if (it.orderItemId == orderItemId) it.copy(status = ItemStatus.SOLD_OUT) else it }
        val refund = items.filter { it.status == ItemStatus.SOLD_OUT }.sumOf { it.price * it.quantity }
        // 전 품목 품절이면 서버가 자동 취소한다.
        val canceled = items.all { it.status == ItemStatus.SOLD_OUT }
        o.copy(items = items, refundAmount = refund, status = if (canceled) OrderStatus.CANCELED else o.status)
    }

    override suspend fun recognizeReceipt(orderId: Long, images: List<ByteArray>): Result<ReceiptCheckDto> {
        delay(FAKE_DELAY * 2)
        val o = orders[orderId] ?: return notFound()
        // 가짜 규칙: 사진이 한 장이면 합계가 안 보인다고 본다(피그마 receiptMissingPartScreen 흐름 확인용).
        if (images.size < 2) return Result.success(ReceiptCheckDto(emptyList(), 0, 0, 0, missingPart = true))
        val picked = o.items.filter { it.status == ItemStatus.PICKED }
        // 가짜 규칙: 마지막 품목을 600원 적게 읽었다고 본다(불일치 → 금액 수정 흐름 확인용).
        val lines = picked.mapIndexed { i, it ->
            val amount = it.price * it.quantity
            val read = if (i == picked.lastIndex) amount - 600 else amount
            ReceiptLineDto(it.orderItemId, it.name, read, amount, read == amount)
        }
        return Result.success(check(o, lines).also { receipts[orderId] = it })
    }

    override suspend fun correctReceiptAmount(orderId: Long, orderItemId: Long, amount: Int): Result<ReceiptCheckDto> {
        delay(FAKE_DELAY)
        val o = orders[orderId] ?: return notFound()
        val prev = receipts[orderId] ?: return error(ApiErrorCode.INVALID_STATUS)
        val lines = prev.lines.map { if (it.orderItemId == orderItemId) it.copy(recognizedAmount = amount, matched = amount == it.orderAmount) else it }
        return Result.success(check(o, lines).also { receipts[orderId] = it })
    }

    private fun check(o: ShopperOrderDetailDto, lines: List<ReceiptLineDto>): ReceiptCheckDto {
        val soldOut = o.items.filter { it.status == ItemStatus.SOLD_OUT }
        return ReceiptCheckDto(
            lines = lines,
            matchedCount = lines.count { it.matched },
            recognizedTotal = lines.sumOf { it.recognizedAmount },
            orderTotal = lines.sumOf { it.orderAmount },
            soldOutText = soldOut.takeIf { it.isNotEmpty() }?.joinToString { "${it.name} · ${"%,d".format(it.price * it.quantity)}원" }?.plus(" 자동 환불"),
        )
    }

    override suspend fun pay(orderId: Long): Result<ShopperOrderDetailDto> {
        val r = receipts[orderId]
        if (r == null || r.matchedCount != r.lines.size) {
            delay(FAKE_DELAY)
            return error(ApiErrorCode.RECEIPT_MISMATCH)
        }
        return update(orderId, setOf(OrderStatus.SHOPPING)) { it.copy(status = OrderStatus.PAID, paidAmount = r.orderTotal, paidAt = now()) }
    }

    override suspend fun depart(orderId: Long) =
        update(orderId, setOf(OrderStatus.PAID)) { it.copy(status = OrderStatus.DELIVERING) }

    override suspend fun doorDelivered(orderId: Long, photo: ByteArray) =
        update(orderId, setOf(OrderStatus.DELIVERING)) { it.copy(status = OrderStatus.COMPLETED, completedAt = now()) }

    override suspend fun verifyPickup(orderId: Long, tagUid: String): Result<PickupVerifyResponse> {
        if (tagUid == FAKE_WRONG_LOCKER_TAG) {
            delay(FAKE_DELAY)
            return error(ApiErrorCode.PICKUP_LOCKER_MISMATCH)
        }
        return update(orderId, setOf(OrderStatus.DELIVERING)) { it.copy(status = OrderStatus.COMPLETED, completedAt = now()) }
            .map { PickupVerifyResponse(it.id, it.lockerName?.substringAfterLast(' ')?.let { n -> "$n 보관함" } ?: "보관함", it.customerName, it.completedAt ?: now()) }
    }
}