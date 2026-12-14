package com.bigcart.customer.data.fake

import com.bigcart.core.datastore.Session
import com.bigcart.core.datastore.TokenStore
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.model.ReceiveType
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.CreateOrderRequest
import com.bigcart.core.network.dto.LockerDto
import com.bigcart.core.network.dto.FindEmailResponse
import com.bigcart.core.network.dto.LoginResponse
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.NotificationDto
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.OrderItemDto
import com.bigcart.core.network.dto.OrderSummaryDto
import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.ReviewDto
import com.bigcart.core.network.dto.ReviewSummaryDto
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.core.network.dto.Role
import com.bigcart.core.network.dto.SignupRequest
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.repository.AuthRepository
import com.bigcart.customer.data.repository.RoleMismatchException
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Singleton

/*
 * 가짜 저장소: 서버 없이 화면 흐름을 확인하기 위한 고정 데이터.
 * 금액(QuoteResponse 등)은 "서버가 줬다고 가정한 값"을 고정으로 넣었을 뿐, 앱 계산이 아니다.
 */

private const val FAKE_DELAY = 300L

object FakeData {
    val stores = listOf(
        StoreDto(1, "코스트코 대구점", "대구 북구 검단로 97", 35.9106, 128.6110),
        StoreDto(2, "코스트코 대구혁신도시점", "대구 동구 첨단로 7", 35.8722, 128.7372),
    )
    /** 기획서 화면(가상 데이터)과 같은 상품. 이름·가격·누적 주문 수는 서버가 준다고 가정. */
    val products = listOf(
        ProductDto(1, "플레인 베이글 12입", "베이커리", 8_990, unit = "1.32kg", orderCount = 1_204),
        ProductDto(2, "무항생제 특란 30구", "유제품", 9_490, unit = "30구", orderCount = 2_310),
        ProductDto(3, "그릭요거트 1kg", "유제품", 7_980, unit = "1kg", orderCount = 980),
        ProductDto(4, "우유 2.3L × 2", "유제품", 7_980, unit = "2.3L × 2", orderCount = 1_540),
        ProductDto(5, "노르웨이 생연어 필렛 1kg", "정육·수산", 32_900, unit = "1kg", orderCount = 860),
        ProductDto(6, "아보카도 6입", "채소·과일", 9_990, unit = "6입", orderCount = 740),
        ProductDto(7, "미국산 삼겹살 2kg", "정육·수산", 32_900, unit = "2kg", orderCount = 1_120),
        ProductDto(8, "버터 크루아상 12입", "베이커리", 11_990, unit = "12입", orderCount = 690),
        ProductDto(9, "바나나 2.5kg", "채소·과일", 5_990, unit = "2.5kg", orderCount = 1_310),
        ProductDto(10, "냉동 브로콜리 2.27kg", "채소·과일", 10_490, unit = "2.27kg", orderCount = 420),
        ProductDto(11, "키친타올 12롤", "생활용품", 18_990, unit = "12롤", orderCount = 880),
        ProductDto(12, "3겹 화장지 30롤", "생활용품", 21_990, unit = "30롤", orderCount = 1_050),
    )
}

@Singleton
class FakeAuthRepository @Inject constructor(
    private val tokenStore: TokenStore,
) : AuthRepository {
    private val registered = mutableSetOf("test@bigcart.com")

    override suspend fun signup(request: SignupRequest): Result<Unit> {
        delay(FAKE_DELAY)
        if (!registered.add(request.email)) return Result.failure(ApiException(ApiErrorCode.EMAIL_DUPLICATED))
        return Result.success(Unit)
    }

    override suspend fun isEmailAvailable(email: String): Result<Boolean> {
        delay(FAKE_DELAY)
        return Result.success(email !in registered)
    }

    /** shopper 로 시작하는 이메일은 승인된 쇼퍼, pending 으로 시작하면 승인 대기 쇼퍼로 로그인된다. */
    override suspend fun login(email: String, password: String, autoLogin: Boolean, expectedRole: Role?): Result<LoginResponse> {
        delay(FAKE_DELAY)
        if (password.length < 4) return Result.failure(ApiException(ApiErrorCode.INVALID_CREDENTIALS))
        val res = when {
            email.startsWith("shopper") -> LoginResponse("fake-token", Role.SHOPPER, approved = true)
            email.startsWith("pending") -> LoginResponse("fake-token", Role.SHOPPER, approved = false)
            else -> LoginResponse("fake-token", Role.CUSTOMER)
        }
        if (expectedRole != null && res.role != expectedRole) return Result.failure(RoleMismatchException(res.role))
        tokenStore.saveSession(Session(res.accessToken, res.role, res.approved), autoLogin)
        return Result.success(res)
    }

    override suspend fun logout(): Result<Unit> {
        tokenStore.clear()
        return Result.success(Unit)
    }

    /*
     * 아이디·비밀번호 찾기 가짜 규칙(서버 없이 모든 상태를 눌러 보기 위함):
     * - 휴대폰 번호가 0000 으로 끝나거나 이메일이 none 으로 시작하면 "회원 없음".
     * - 인증번호는 FAKE_VERIFICATION_CODE(123456)만 통과, 000000 은 "시간 초과", 그 밖은 "틀림".
     */
    override suspend fun findEmail(name: String, phone: String): Result<FindEmailResponse> {
        delay(FAKE_DELAY)
        if (phone.filter(Char::isDigit).endsWith("0000")) return Result.failure(ApiException(ApiErrorCode.MEMBER_NOT_FOUND))
        return Result.success(FindEmailResponse(maskedEmail = "bi***@gmail.com", joinedAt = "2026-12-11"))
    }

    override suspend fun requestPasswordResetCode(email: String, name: String): Result<Int> {
        delay(FAKE_DELAY)
        if (email.startsWith("none")) return Result.failure(ApiException(ApiErrorCode.MEMBER_NOT_FOUND))
        return Result.success(FAKE_CODE_SECONDS)
    }

    override suspend fun verifyPasswordResetCode(email: String, code: String): Result<String> {
        delay(FAKE_DELAY)
        return when (code) {
            FAKE_VERIFICATION_CODE -> Result.success("fake-reset-token")
            FAKE_EXPIRED_CODE -> Result.failure(ApiException(ApiErrorCode.VERIFICATION_CODE_EXPIRED))
            else -> Result.failure(ApiException(ApiErrorCode.INVALID_VERIFICATION_CODE))
        }
    }

    override suspend fun resetPassword(resetToken: String, newPassword: String): Result<Unit> {
        delay(FAKE_DELAY)
        return Result.success(Unit)
    }
}

/** 가짜 저장소에서 통과하는 비밀번호 재설정 인증번호. */
const val FAKE_VERIFICATION_CODE = "123456"
/** 가짜 저장소에서 "시간 초과"를 돌려주는 인증번호. */
const val FAKE_EXPIRED_CODE = "000000"
private const val FAKE_CODE_SECONDS = 180

@Singleton
class FakeProductRepository @Inject constructor() : ProductRepository {
    override suspend fun getStores() = Result.success(FakeData.stores)

    override suspend fun getLockers(storeId: Long) = Result.success(
        listOf(LockerDto(1, "A-01 (냉장)", true), LockerDto(2, "A-02", true), LockerDto(3, "B-01", false)),
    )

    override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int): Result<PageResponse<ProductDto>> {
        delay(FAKE_DELAY)
        val list = FakeData.products
            .filter { category == null || it.category == category }
            .filter { keyword.isNullOrBlank() || it.name.contains(keyword) }
        return Result.success(PageResponse(list, page = 0, size = list.size, totalElements = list.size.toLong(), last = true))
    }

    override suspend fun getProduct(productId: Long): Result<ProductDetailDto> {
        delay(FAKE_DELAY)
        val p = FakeData.products.firstOrNull { it.id == productId }
            ?: return Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
        return Result.success(
            ProductDetailDto(
                id = p.id, name = p.name, category = p.category, price = p.price, imageUrl = p.imageUrl, unit = p.unit,
                rating = 4.7, reviewCount = 312, orderCount = p.orderCount, storeName = "코스트코 대구점",
                unitPriceLabel = if (p.id == 1L) "개당 749원" else null,
                // A02(B 담당) 응답 예시. 서버가 없을 때만 쓰는 고정 문구.
                reviewSummary = ReviewSummaryDto(
                    pros = "쫄깃하고 크기가 커서 하나로도 든든해요",
                    cons = "혼자 먹기엔 많아서 냉동 보관이 필요해요",
                    recommendedFor = "아침을 간단히 해결하고 싶은 분",
                    analyzedCount = 312,
                ),
                reviews = listOf(ReviewDto(1, "민트초코", 5, "냉동했다가 구워 먹으면 갓 산 것 같아요. 크림치즈랑 같이 담는 걸 추천해요.")),
            ),
        )
    }
}

@Singleton
class FakeOrderRepository @Inject constructor() : OrderRepository {
    private var nextId = 1025L
    private val orders = mutableMapOf(
        1024L to OrderDetailDto(
            id = 1024, storeName = "코스트코 대구점", status = OrderStatus.SHOPPING, receiveType = ReceiveType.DELIVERY,
            shopperName = "박도형", shopperPhone = "010-0000-0000",
            items = listOf(
                OrderItemDto(2, "무항생제 특란 30구", 1, 9_490, ItemStatus.PICKED),
                OrderItemDto(3, "그릭요거트 1kg", 1, 7_980, ItemStatus.PICKED),
                OrderItemDto(1, "플레인 베이글 12입", 1, 8_990, ItemStatus.SOLD_OUT),
                OrderItemDto(4, "우유 2.3L × 2", 1, 7_980, ItemStatus.PENDING),
            ),
            itemsAmount = 34_440, serviceFee = 0, deliveryFee = 0, refundAmount = 8_990, totalAmount = 25_450,
            address = "대구 동구 첨단로 ○○, 101동 1001호", createdAt = "2026-12-12T10:02:00",
        ),
    )

    /** 가짜 "서버" 견적: 서버가 계산했다고 가정한 값(앱 계산 아님). 수수료 정책은 TODO(명세). */
    override suspend fun quote(request: QuoteRequest): Result<QuoteResponse> {
        delay(FAKE_DELAY)
        val items = request.items.sumOf { i -> (FakeData.products.firstOrNull { it.id == i.productId }?.price ?: 0) * i.quantity }
        return Result.success(
            QuoteResponse(itemsAmount = items, serviceFee = 0, deliveryFee = 0, totalAmount = items, deliveryAvailable = true),
        )
    }

    override suspend fun createOrder(request: CreateOrderRequest): Result<Long> {
        delay(FAKE_DELAY)
        val id = nextId++
        orders[id] = OrderDetailDto(
            id = id, storeName = FakeData.stores.first { it.id == request.storeId }.name,
            status = OrderStatus.PLACED, receiveType = request.receiveType,
            items = request.items.map { i ->
                val p = FakeData.products.first { it.id == i.productId }
                OrderItemDto(p.id, p.name, i.quantity, p.price, ItemStatus.PENDING)
            },
            itemsAmount = quote(QuoteRequest(request.storeId, request.receiveType, request.items)).getOrThrow().itemsAmount,
            serviceFee = 0, deliveryFee = 0,
            totalAmount = quote(QuoteRequest(request.storeId, request.receiveType, request.items)).getOrThrow().totalAmount,
            address = request.address, createdAt = "2026-12-12T12:00:00",
        )
        return Result.success(id)
    }

    override suspend fun getMyOrders(): Result<List<OrderSummaryDto>> {
        delay(FAKE_DELAY)
        return Result.success(
            orders.values.sortedByDescending { it.id }.map {
                OrderSummaryDto(it.id, it.storeName, it.status, it.totalAmount, it.createdAt, it.items.size)
            },
        )
    }

    override suspend fun getOrder(orderId: Long): Result<OrderDetailDto> {
        delay(FAKE_DELAY)
        return orders[orderId]?.let { Result.success(it) } ?: Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
    }

    /** 가짜 서버 흉내: PLACED 가 아니면 서버가 거절했다고 가정한다. */
    override suspend fun cancelOrder(orderId: Long): Result<Unit> {
        delay(FAKE_DELAY)
        val o = orders[orderId] ?: return Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
        if (o.status != OrderStatus.PLACED) return Result.failure(ApiException(ApiErrorCode.ORDER_NOT_CANCELABLE))
        orders[orderId] = o.copy(status = OrderStatus.CANCELED)
        return Result.success(Unit)
    }
}

@Singleton
class FakeMemberRepository @Inject constructor() : MemberRepository {
    override suspend fun getMe() = Result.success(MemberDto(1, "test@bigcart.com", "김민지", "010-1234-5678", Role.CUSTOMER))

    override suspend fun getNotifications() = Result.success(
        listOf(
            NotificationDto(1, "ITEM_STATUS_CHANGED", "품절 안내", "플레인 베이글 12입이 품절되어 주문에서 제외됐어요. 8,990원은 자동 환불돼요.", 1024, false, "2026-12-12T17:12:00"),
            NotificationDto(2, "ORDER_STATUS_CHANGED", "장보기를 시작했어요", "쇼퍼가 코스트코 대구점에 도착했어요.", 1024, true, "2026-12-12T17:02:00"),
        ),
    )

    override suspend fun registerFcmToken(token: String) = Result.success(Unit)
}
