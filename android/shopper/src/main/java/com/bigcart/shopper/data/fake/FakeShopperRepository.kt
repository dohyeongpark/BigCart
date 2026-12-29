package com.bigcart.shopper.data.fake

import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.MembershipRenewalDto
import com.bigcart.core.network.dto.MembershipStatusDto
import com.bigcart.core.network.dto.NotificationDto
import com.bigcart.core.network.dto.ReceiptSummaryRequest
import com.bigcart.core.network.dto.Role
import com.bigcart.core.network.dto.SettlementPeriod
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperOrderItemDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.core.network.dto.ShopperSettlementDeliveryDto
import com.bigcart.core.network.dto.ShopperSettlementDto
import com.bigcart.core.network.dto.ShopperSettlementGroupDto
import com.bigcart.core.network.dto.ShopperSplitRoomItemDto
import com.bigcart.core.network.dto.ShopperSplitRoomOrderDto
import com.bigcart.core.network.dto.ShopperSplitRoomProductDto
import com.bigcart.core.network.dto.ShopperSplitRoomDto
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.data.repository.SplitDelivery
import com.bigcart.shopper.ui.common.neighborhood
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

/*
 * 가짜 쇼퍼 저장소: 서버 없이 쇼퍼 화면을 눈으로 확인하기 위한 고정 데이터.
 * 화면 단계별 모습을 바로 보도록 주문마다 다른 상태를 넣었다.
 * 금액(itemsAmount·refundAmount·paidAmount)은 "서버가 줬다고 가정한 값"을 고정으로 넣었을 뿐, 앱 계산이 아니다.
 * 데이터는 기획서 화면 예시(주문 #1024, 코스트코 대구점)와 같은 가상 데이터.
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
        id = 1024, storeName = STORE, status = OrderStatus.SHOPPING,
        customerName = "장보기왕", customerPhone = "010-0000-0000", address = "대구 수성구 ○○로 12, 101동 1001호",
        arrivedAt = "2026-12-12T17:02:00",
        items = listOf(
            ShopperOrderItemDto(1, 2, "무항생제 특란 30구", 1, 9_490, DAIRY, ItemStatus.PICKED),
            ShopperOrderItemDto(2, 3, "그릭요거트 1kg", 1, 7_980, DAIRY, ItemStatus.PICKED),
            ShopperOrderItemDto(3, 4, "우유 2.3L × 2", 1, 7_980, DAIRY, ItemStatus.PENDING),
            ShopperOrderItemDto(4, 1, "플레인 베이글 12입", 1, 8_990, BAKERY, ItemStatus.SOLD_OUT),
        ),
        itemsAmount = 34_440, refundAmount = 8_990,
        createdAt = "2026-12-12T16:40:00", deliveryDate = "2026-12-12", deliveryTime = "20:00",
    )

    val myOrders = listOf(
        shopping,
        // 배정됨(매장 이동 중)
        ShopperOrderDetailDto(
            id = 1027, storeName = STORE, status = OrderStatus.ASSIGNED,
            customerName = "최○○", customerPhone = "010-0000-0000", address = "대구 북구 침산동 ○○빌라 3층",
            items = listOf(
                ShopperOrderItemDto(31, 8, "버터 크루아상 12입", 1, 11_990, BAKERY, ItemStatus.PENDING),
                ShopperOrderItemDto(32, 11, "키친타올 12롤", 1, 18_990, LIVING, ItemStatus.PENDING),
            ),
            itemsAmount = 30_980, createdAt = "2026-12-12T17:10:00", deliveryDate = "2026-12-13", deliveryTime = "11:00",
        ),
        // 결제 완료(배송 출발 전)
        ShopperOrderDetailDto(
            id = 1021, storeName = STORE, status = OrderStatus.PAID,
            customerName = "정○○", customerPhone = "010-0000-0000", address = "대구 수성구 범어동 ○○아파트 101동",
            requestNote = "문 앞에 두고 벨 눌러 주세요", arrivedAt = "2026-12-12T15:30:00",
            items = listOf(
                ShopperOrderItemDto(41, 9, "바나나 2.5kg", 1, 5_990, PRODUCE, ItemStatus.PICKED),
                ShopperOrderItemDto(42, 10, "냉동 브로콜리 2.27kg", 1, 10_490, PRODUCE, ItemStatus.SOLD_OUT),
            ),
            itemsAmount = 16_480, refundAmount = 10_490, paidAmount = 5_990, paidAt = "2026-12-12T15:58:00",
            createdAt = "2026-12-12T15:05:00", deliveryDate = "2026-12-12", deliveryTime = "18:00",
        ),
        // 배송 중
        ShopperOrderDetailDto(
            id = 1019, storeName = STORE, status = OrderStatus.DELIVERING,
            customerName = "한○○", customerPhone = "010-0000-0000", address = "대구 수성구 ○○로 12, 102동 502호",
            arrivedAt = "2026-12-12T14:10:00",
            items = listOf(ShopperOrderItemDto(51, 6, "아보카도 6입", 1, 9_990, PRODUCE, ItemStatus.PICKED)),
            itemsAmount = 9_990, paidAmount = 9_990, paidAt = "2026-12-12T14:40:00",
            createdAt = "2026-12-12T13:50:00", deliveryDate = "2026-12-12", deliveryTime = "17:00",
        ),
        // 배송 중 · 요청 사항 있음
        ShopperOrderDetailDto(
            id = 1018, storeName = STORE, status = OrderStatus.DELIVERING,
            customerName = "오○○", customerPhone = "010-0000-0000", address = "대구 중구 동인동 ○○오피스텔 805호",
            requestNote = "경비실에 맡겨 주세요", arrivedAt = "2026-12-12T13:20:00",
            items = listOf(ShopperOrderItemDto(61, 12, "3겹 화장지 30롤", 1, 21_990, LIVING, ItemStatus.PICKED)),
            itemsAmount = 21_990, paidAmount = 21_990, paidAt = "2026-12-12T13:45:00",
            createdAt = "2026-12-12T13:00:00",
        ),
        // 완료: 서버는 끝난 주문의 고객 전화번호·요청 사항을 주지 않고 주소는 동네까지만 준다.
        ShopperOrderDetailDto(
            id = 1012, storeName = STORE, status = OrderStatus.COMPLETED,
            customerName = "윤○○", address = "대구 북구 ○○로",
            arrivedAt = "2026-12-12T11:02:00",
            items = listOf(ShopperOrderItemDto(71, 2, "무항생제 특란 30구", 1, 9_490, DAIRY, ItemStatus.PICKED)),
            itemsAmount = 9_490, paidAmount = 9_490, paidAt = "2026-12-12T11:30:00", completedAt = "2026-12-12T12:02:00",
            createdAt = "2026-12-12T10:40:00",
        ),
    )

    val available = listOf(
        ShopperOrderDetailDto(
            id = 1025, storeName = STORE, status = OrderStatus.PLACED,
            customerName = "이○○", address = "대구 수성구 범어동 ○○아파트 101동", requestNote = "문 앞에 두고 벨 눌러 주세요",
            items = listOf(
                ShopperOrderItemDto(11, 7, "미국산 삼겹살 2kg", 1, 32_900, MEAT, ItemStatus.PENDING),
                ShopperOrderItemDto(12, 9, "바나나 2.5kg", 1, 5_990, PRODUCE, ItemStatus.PENDING),
                ShopperOrderItemDto(13, 12, "3겹 화장지 30롤", 1, 21_990, LIVING, ItemStatus.PENDING),
            ),
            itemsAmount = 60_880, createdAt = "2026-12-12T17:05:00", deliveryDate = "2026-12-12", deliveryTime = "20:00",
        ),
        ShopperOrderDetailDto(
            id = 1026, storeName = STORE, status = OrderStatus.PLACED,
            customerName = "박○○", address = "대구 북구 ○○로 5, 2층",
            items = listOf(
                ShopperOrderItemDto(21, 5, "노르웨이 생연어 필렛 1kg", 1, 32_900, MEAT, ItemStatus.PENDING),
                ShopperOrderItemDto(22, 6, "아보카도 6입", 1, 9_990, PRODUCE, ItemStatus.PENDING),
            ),
            itemsAmount = 42_890, createdAt = "2026-12-12T17:08:00", deliveryDate = "2026-12-13", deliveryTime = "14:00",
        ),
    )

    /** 탭 화면용 상세 묶음(미리보기·스냅샷). */
    val details get() = myOrders.associateBy { it.id }

    val profile = MemberDto(id = 2, email = "shopper@bigcart.test", name = "김쇼퍼", phone = "010-0000-0000", role = Role.SHOPPER)

    fun summary(d: ShopperOrderDetailDto) = ShopperOrderSummaryDto(
        id = d.id, storeName = d.storeName, status = d.status,
        customerName = d.customerName, itemCount = d.items.size, createdAt = d.createdAt,
        destination = d.address, deliveryDate = d.deliveryDate, deliveryTime = d.deliveryTime, splitRoom = d.splitRoom,
    )

    private const val SETTLEMENT_PER_DELIVERY = 3_500

    /** 정산 화면 미리보기용 완료 배달(시안과 같은 날짜·건수). 오늘은 2026-12-19(토)로 본다. */
    fun sampleSettlement(period: SettlementPeriod) = settlement(
        listOf(
            714L to "2026-12-19T18:00:00", 708L to "2026-12-19T13:20:00", 699L to "2026-12-18T15:10:00", 671L to "2026-12-16T11:30:00",
            655L to "2026-12-14T17:40:00", 640L to "2026-12-12T12:00:00", 612L to "2026-12-08T16:00:00", 590L to "2026-12-03T14:00:00",
        ).map { (id, at) -> ShopperSettlementDeliveryDto(id, STORE, at, SETTLEMENT_PER_DELIVERY) },
        period, LocalDate.of(2026, 12, 19),
    )

    /** 서버 정산 흉내: 기간 안에 완료한 배달만 한 건마다 같은 배달비로 더하고 날짜나 주로 묶는다. */
    fun settlement(completed: List<ShopperSettlementDeliveryDto>, period: SettlementPeriod, today: LocalDate): ShopperSettlementDto {
        fun monday(d: LocalDate) = d.minusDays(d.dayOfWeek.value - 1L)
        fun date(d: ShopperSettlementDeliveryDto) = LocalDateTime.parse(d.completedAt).toLocalDate()
        val (start, end) = when (period) {
            SettlementPeriod.DAY -> today to today
            SettlementPeriod.WEEK -> monday(today) to monday(today).plusDays(6)
            SettlementPeriod.MONTH -> today.withDayOfMonth(1) to today.withDayOfMonth(today.lengthOfMonth())
        }
        val inPeriod = completed.filter { date(it) in start..end }.sortedByDescending { it.completedAt }
        val weekly = period == SettlementPeriod.MONTH
        val groups = inPeriod.groupBy { if (weekly) monday(date(it)) else date(it) }.map { (first, list) ->
            val last = if (weekly) first.plusDays(6) else first
            ShopperSettlementGroupDto("${maxOf(first, start)}", "${minOf(last, end)}", list.size, list.sumOf { it.amount })
        }
        val daily = period == SettlementPeriod.DAY
        return ShopperSettlementDto(
            period, "$start", "$end", inPeriod.size, inPeriod.sumOf { it.amount },
            deliveries = if (daily) inPeriod else emptyList(), groups = if (daily) emptyList() else groups,
        )
    }

    fun settlementDelivery(d: ShopperOrderDetailDto) =
        d.completedAt?.let { ShopperSettlementDeliveryDto(d.id, d.storeName, it, SETTLEMENT_PER_DELIVERY) }

    /** 서버 흉내: 끝난(배달 완료·취소) 주문은 고객 전화번호·요청 사항을 지우고 주소는 동네까지만 남긴다. */
    fun withoutCustomerInfo(o: ShopperOrderDetailDto) = o.copy(customerPhone = null, requestNote = null, address = o.address?.let(::neighborhood))

    /**
     * 소분 구매 주문(미리보기·테스트용). 방은 [FakeSplitDeliveryData] 의 것과 같고, 배달 중이면 첫 집은 마쳤다.
     * 서버처럼 품목은 한 사람의 몫이 아니라 매장에서 살 묶음이고, 끝난 주문의 배송지는 동네까지만 있고 매장 거리가 없다.
     */
    fun splitOrder(status: OrderStatus, orderId: Long = 5001, d: SplitDelivery = FakeSplitDeliveryData.deliveries.first()): ShopperOrderDetailDto {
        val bundles = listOf(ShopperSplitRoomProductDto(9001, "매운라면 250 × 12", 25_000, 12), ShopperSplitRoomProductDto(9002, "무가당 그릭요거트 400g x 6", 21_990, 6))
        val room = ShopperSplitRoomDto(
            d.roomId, d.title, status, products = bundles.filter { it.productName in d.products },
            orders = d.stops.mapIndexed { i, s ->
                val stopStatus = if (status == OrderStatus.DELIVERING && i == 0) OrderStatus.COMPLETED else status
                val finished = stopStatus == OrderStatus.COMPLETED || stopStatus == OrderStatus.CANCELED
                val items = s.items.map { item -> ShopperSplitRoomItemDto(bundles.first { it.productName == item.productName }.productId, item.productName, item.quantity) }
                ShopperSplitRoomOrderDto(s.orderId, s.customerName, items, if (finished) neighborhood(s.address) else s.address, s.distanceFromStoreM.takeUnless { finished }, stopStatus)
            },
        )
        val stop = room.orders.first { it.orderId == orderId }
        val item = if (status.step >= OrderStatus.PAID.step) ItemStatus.PICKED else ItemStatus.PENDING
        return ShopperOrderDetailDto(
            id = orderId, storeName = d.storeName, status = stop.status, customerName = stop.customerName, address = stop.address,
            arrivedAt = "2026-12-26T10:20:00".takeIf { status.step >= OrderStatus.SHOPPING.step },
            items = room.products.mapIndexed { i, p -> ShopperOrderItemDto(orderId * 10 + i, p.productId, p.productName, 1, p.bundlePrice, "가공식품 구역", item) },
            itemsAmount = room.products.sumOf { it.bundlePrice }, createdAt = "2026-12-22T14:00:00", deliveryDate = d.deliveryDate, splitRoom = room,
        )
    }
}

/**
 * 가짜 "서버". 서버 없이 쇼퍼 버튼 흐름을 끝까지 눌러 볼 수 있게, 서버가 할 상태 전이·금액 계산을 흉내 낸다.
 * 앱 화면은 이 결과를 표시만 한다(실제 판단은 서버 B 몫).
 */
@Singleton
class FakeShopperRepository @Inject constructor() : ShopperRepository {
    private val orders = (FakeShopperData.myOrders + FakeShopperData.available).associateBy { it.id }.toMutableMap()
    private val mine = FakeShopperData.myOrders.map { it.id }.toMutableSet()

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

    /** 서버가 쇼퍼 알림함에 저장하는 알림은 회원권 심사 결과뿐이다. */
    override suspend fun getNotifications() = Result.success(
        listOf(NotificationDto(1, "NOTICE", "회원권 인증이 승인됐어요", "이제 주문을 수락할 수 있어요.", null, false, "2026-12-12T09:00:00")),
    )

    override suspend fun getOrder(orderId: Long): Result<ShopperOrderDetailDto> {
        delay(FAKE_DELAY)
        return orders[orderId]?.let { Result.success(it) } ?: notFound()
    }

    override suspend fun getSettlement(period: SettlementPeriod): Result<ShopperSettlementDto> {
        delay(FAKE_DELAY)
        val completed = orders.values.filter { it.id in mine && it.status == OrderStatus.COMPLETED }.mapNotNull(FakeShopperData::settlementDelivery)
        return Result.success(FakeShopperData.settlement(completed, period, LocalDate.now()))
    }

    private var profileImageUrl: String? = null

    override suspend fun getProfile(): Result<MemberDto> {
        delay(FAKE_DELAY)
        return Result.success(FakeShopperData.profile.copy(profileImageUrl = profileImageUrl))
    }

    /** 서버 흉내: 사진을 기기 임시 파일로 두고 그 주소를 돌려준다. */
    override suspend fun updateProfileImage(jpeg: ByteArray): Result<MemberDto> {
        val file = java.io.File.createTempFile("profile", ".jpg").apply { writeBytes(jpeg) }
        profileImageUrl = file.toURI().toString()
        return getProfile()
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
        val changed = o.copy(items = items, refundAmount = refund, status = if (canceled) OrderStatus.CANCELED else o.status)
        if (canceled) FakeShopperData.withoutCustomerInfo(changed) else changed
    }

    /** 서버처럼 결제 전(SHOPPING)에만 요약을 기록한다(대조·검증 없음). 요청에 없는 품목의 금액은 null 로 덮어쓴다. */
    override suspend fun saveReceiptSummary(orderId: Long, summary: ReceiptSummaryRequest) =
        update(orderId, setOf(OrderStatus.SHOPPING)) { o ->
            o.copy(
                receiptMatchCount = summary.matchedCount,
                receiptTotal = summary.recognizedTotal,
                items = o.items.map { it.copy(receiptPrice = summary.itemPrices[it.orderItemId]) },
            )
        }

    /** 서버 규칙: 대기 품목이 남았으면 ITEMS_PENDING. 영수증은 결제 조건이 아니다. 결제 금액은 서버 계산을 흉내 낸 값. */
    override suspend fun pay(orderId: Long): Result<ShopperOrderDetailDto> {
        val o = orders[orderId]
        if (o != null && o.status == OrderStatus.SHOPPING && o.items.any { it.status == ItemStatus.PENDING }) {
            delay(FAKE_DELAY)
            return error(ApiErrorCode.ITEMS_PENDING)
        }
        return update(orderId, setOf(OrderStatus.SHOPPING)) { it.copy(status = OrderStatus.PAID, paidAmount = it.itemsAmount - it.refundAmount, paidAt = now()) }
    }

    private var membership = MembershipStatusDto()

    override suspend fun getMembershipStatus(): Result<MembershipStatusDto> {
        delay(FAKE_DELAY)
        return Result.success(membership)
    }

    /** 서버 흉내: 사진을 받으면 심사 대기(PENDING). 승인은 관리자 웹에서만 하므로 가짜 저장소도 승인하지 않는다. */
    override suspend fun submitMembership(photo: ByteArray): Result<MembershipStatusDto> {
        delay(FAKE_DELAY)
        // 승인이 유효한 동안에는 서버가 canSubmit 으로 알려 준 때(만료가 가깝거나 취소 예정)에만 낼 수 있다.
        if (membership.status == "PENDING" || (membership.status == "APPROVED" && !membership.canSubmit)) return error(ApiErrorCode.INVALID_STATUS)
        membership = if (membership.status == "APPROVED") {
            membership.copy(canSubmit = false, renewal = MembershipRenewalDto("PENDING", submittedAt = now()))
        } else MembershipStatusDto("PENDING", null, now(), null)
        return Result.success(membership)
    }

    override suspend fun depart(orderId: Long) =
        update(orderId, setOf(OrderStatus.PAID)) { it.copy(status = OrderStatus.DELIVERING) }

    override suspend fun doorDelivered(orderId: Long, photo: ByteArray) =
        update(orderId, setOf(OrderStatus.DELIVERING)) { FakeShopperData.withoutCustomerInfo(it.copy(status = OrderStatus.COMPLETED, completedAt = now())) }

    /** 서버 흉내: 위치는 쓰지 않고, 맡은 주문 가운데 배송 중인 것이 있는지만 답한다. */
    override suspend fun reportLocation(latitude: Double?, longitude: Double?): Result<Boolean> =
        Result.success(orders.values.any { it.id in mine && it.status == OrderStatus.DELIVERING })
}
