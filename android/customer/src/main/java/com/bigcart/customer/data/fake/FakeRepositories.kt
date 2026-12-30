package com.bigcart.customer.data.fake

import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.datastore.Session
import com.bigcart.core.datastore.TokenStore
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.AddressDto
import com.bigcart.core.network.dto.AddressRequest
import com.bigcart.core.network.dto.CartItemDto
import com.bigcart.core.network.dto.CreateOrderRequest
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
import com.bigcart.core.network.dto.ReviewReportReason
import com.bigcart.core.network.dto.ReviewSort
import com.bigcart.core.network.dto.ReviewSummaryDto
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.core.network.dto.Role
import com.bigcart.core.network.dto.NicknameRule
import com.bigcart.core.network.dto.PhoneRule
import com.bigcart.core.network.dto.SignupRequest
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.repository.AddressRepository
import com.bigcart.customer.data.repository.AuthRepository
import com.bigcart.customer.data.repository.RoleMismatchException
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.data.repository.ReviewRepository
import com.bigcart.core.network.dto.MyReviewDto
import com.bigcart.customer.data.repository.ServerCartRepository
import kotlinx.coroutines.delay
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/*
 * 가짜 저장소: 서버 없이 화면 흐름을 확인하기 위한 고정 데이터.
 * 금액(QuoteResponse 등)은 "서버가 줬다고 가정한 값"을 고정으로 넣었을 뿐, 앱 계산이 아니다.
 */

private const val FAKE_DELAY = 300L

object FakeData {
    /** 상품 상세 상품평 예시(가린 이름은 서버가 준다고 가정). */
    val sampleReviews = listOf(
        ReviewDto(101, "정○○", 5, "냉동했다가 구워 먹으면 갓 산 것 같아요. 크림치즈랑 같이 담는 걸 추천해요.", "2026-12-04T12:00:00"),
        ReviewDto(102, "배○○", 4, "맛은 좋은데 양이 많아서 반은 냉동했어요.", "2026-11-29T12:00:00"),
        ReviewDto(103, "송○○", 5, "크기가 커서 하나로도 든든해요. 아침 대용으로 딱이에요.", "2026-11-23T12:00:00"),
        ReviewDto(104, "강○○", 3, "혼자 먹기엔 많아요. 소분해서 보관하세요.", "2026-11-18T12:00:00"),
        ReviewDto(105, "임○○", 5, "가격 대비 양이 정말 많아요.", "2026-11-14T12:00:00"),
        ReviewDto(106, "윤○○", 4, "쫄깃해요. 다음에도 살 거예요.", "2026-11-09T12:00:00"),
        ReviewDto(107, "한○○", 5, "가족들이 다 좋아해요.", "2026-11-05T12:00:00"),
    )
    val stores = listOf(
        StoreDto(1, "코스트코 대구점", "대구 북구 검단로 97", 35.90637, 128.618092, tel = "1899-9900"),
        StoreDto(2, "코스트코 대구혁신도시점", "대구 동구 첨단로 10", 35.877005, 128.730747, tel = "1899-9900"),
    )
    /** 기획서 화면(가상 데이터)과 같은 상품. 이름·가격·누적 주문 수는 서버가 준다고 가정. */
    val products = listOf(
        ProductDto(1, "플레인 베이글 12입", "베이커리", 8_990, unit = "1.32kg", orderCount = 1_204),
        ProductDto(2, "무항생제 특란 30구", "계란", 9_490, unit = "30구", orderCount = 2_310),
        ProductDto(3, "그릭요거트 1kg", "유제품", 7_980, unit = "1kg", orderCount = 980),
        ProductDto(4, "우유 2.3L × 2", "유제품", 7_980, unit = "2.3L × 2", orderCount = 1_540),
        ProductDto(5, "노르웨이 생연어 필렛 1kg", "수산", 32_900, unit = "1kg", orderCount = 860),
        ProductDto(6, "아보카도 6입", "과일", 9_990, unit = "6입", orderCount = 740),
        ProductDto(7, "미국산 삼겹살 2kg", "정육", 32_900, unit = "2kg", orderCount = 1_120),
        ProductDto(8, "버터 크루아상 12입", "베이커리", 11_990, unit = "12입", orderCount = 690),
        ProductDto(9, "바나나 2.5kg", "과일", 5_990, unit = "2.5kg", orderCount = 1_310),
        ProductDto(10, "냉동 브로콜리 2.27kg", "채소", 10_490, unit = "2.27kg", orderCount = 420),
        ProductDto(11, "키친타올 12롤", "생활용품", 18_990, unit = "12롤", orderCount = 880),
        ProductDto(12, "3겹 화장지 30롤", "생활용품", 21_990, unit = "30롤", orderCount = 1_050),
    ) + seedProducts()

    /**
     * 서버 DB 시드(server 아래 db-seed/03_seed_product.sql)에서 카테고리마다 앞의 3개를 옮겨 온 상품.
     * id 는 위 기획서 상품(1~12)과 겹치지 않게 1000 + 시드 id. 이름·가격·용량은 시드 그대로, 주문 수는 가짜 값.
     * 푸드코트는 서버 카탈로그(A01)처럼 주문 흐름이 생길 때까지 뺐다.
     */
    private fun seedProducts() = listOf(
        ProductDto(1236, "미국산 부채살 양념 칼집구이 600g X 4", "정육", 90900, unit = "600g x 4", orderCount = 900),
        ProductDto(1237, "호주산 냉장 안창살 로스 500g x 4팩", "정육", 79900, unit = "500g x 4팩", orderCount = 730),
        ProductDto(1238, "호주산 냉장 갈비살 로스 500g x 4팩", "정육", 89900, unit = "500g x 4팩", orderCount = 560),
        ProductDto(1182, "커클랜드 시그니춰 생새우 31-40 908g x 2 Tail On", "수산", 51900, unit = "908g x 2", orderCount = 900),
        ProductDto(1183, "커클랜드 시그니춰 생새우 21-25 908g x 2 Tail On", "수산", 59900, unit = "908g x 2", orderCount = 730),
        ProductDto(1184, "커클랜드 시그니춰 생새우50-70 908g x 2 Tail Off", "수산", 51990, unit = "908g x 2", orderCount = 560),
        ProductDto(1063, "칠레 블루베리 1kg x 2", "과일", 19990, unit = "1kg x 2", orderCount = 900),
        ProductDto(1064, "칠레 블루베리 1kg x 5", "과일", 44990, unit = "1kg x 5", orderCount = 730),
        ProductDto(1065, "칠레 트리플 베리1kg X 2", "과일", 21990, unit = "1kg x 2", orderCount = 560),
        ProductDto(1243, "친환경 달수 고구마 5kg", "채소", 36990, unit = "5kg", orderCount = 900),
        ProductDto(1246, "칵테일토마토 4kg", "채소", 18490, unit = "4kg", orderCount = 730),
        ProductDto(1248, "친환경 양파 2망(4kg x 2개)", "채소", 28490, unit = "4kg x 2개", orderCount = 560),
        ProductDto(1033, "연세우유소화가잘되는멸균우유190ml x 24 x 2", "유제품", 25990, unit = "190ml x 24 x 2", orderCount = 900),
        ProductDto(1034, "연세우유 멸균우유 200ml x 24 x 2", "유제품", 27990, unit = "200ml x 24 x 2", orderCount = 730),
        ProductDto(1035, "연세우유 멸균우유 200ml x 24", "유제품", 15490, unit = "200ml x 24", orderCount = 560),
        ProductDto(1061, "한스팜 자연을품은동물복지란20ea x 2", "계란", 16990, unit = "20ea x 2", orderCount = 900),
        ProductDto(1062, "한스팜 유기농계란15ea x 2", "계란", 19990, unit = "15ea x 2", orderCount = 730),
        ProductDto(1378, "자연을 품은 계란 60구", "계란", 12790, unit = "3,600g (60개)", orderCount = 560),
        ProductDto(1361, "포르투갈타르트 16개입", "베이커리", 10990, unit = "16개입", orderCount = 900),
        ProductDto(1364, "수플레치즈케익 1개입", "베이커리", 18990, unit = "1개입", orderCount = 730),
        ProductDto(1379, "플레인 베이글 (워터보일드) 900g (8개입)", "베이커리", 6490, unit = "900g (8개입)", orderCount = 560),
        ProductDto(1071, "BIBIGO 비비고 왕교자 1,925g", "간편식", 15490, unit = "1,925g", orderCount = 900),
        ProductDto(1072, "비비고통새우만두200g x 6", "간편식", 31990, unit = "200g x 6", orderCount = 730),
        ProductDto(1073, "동원 딤섬 새우하가우1.2KG X 2", "간편식", 34490, unit = "1.2kg x 2", orderCount = 560),
        ProductDto(1025, "커클랜드 시그니춰 먹는 샘물2L x 6 x 6팩", "생수·음료", 20990, unit = "2L x 6 x 6팩", orderCount = 900),
        ProductDto(1026, "커클랜드 시그니춰먹는 샘물 500ml x 40 x 4팩", "생수·음료", 36990, unit = "500ml x 40 x 4팩", orderCount = 730),
        ProductDto(1027, "커클랜드 시그니춰 먹는 샘물 2L x 24 + 500ml x 40", "생수·음료", 23890, unit = "2L x 24 + 500ml x 40", orderCount = 560),
        ProductDto(1013, "스타벅스 브랙퍼스트블렌드 홀빈커피 1.13kg", "커피·차", 46990, unit = "1.13kg", orderCount = 900),
        ProductDto(1014, "테라로사 올데이 블렌드 1.13kg", "커피·차", 38990, unit = "1.13kg", orderCount = 730),
        ProductDto(1015, "스타벅스 네스프레소 캡슐커피 60개", "커피·차", 46990, unit = "60개", orderCount = 560),
        ProductDto(1095, "커클랜드 시그니춰 핑크 솔트감자칩 907g", "과자·스낵", 11990, unit = "907g", orderCount = 900),
        ProductDto(1096, "라 아부엘라 니에베스 감자칩 150g x 12", "과자·스낵", 58900, unit = "150g x 12", orderCount = 730),
        ProductDto(1097, "Jackson 고구마 칩 454g", "과자·스낵", 11990, unit = "454g", orderCount = 560),
        ProductDto(1001, "커클랜드 시그니춰 호두 1.36kg", "견과류", 15490, unit = "1.36kg", orderCount = 900),
        ProductDto(1002, "커클랜드 시그니춰 아몬드 1.36kg", "견과류", 21990, unit = "1.36kg", orderCount = 730),
        ProductDto(1003, "커클랜드 시그니춰 피칸 908g", "견과류", 20990, unit = "908g", orderCount = 560),
        ProductDto(1215, "커클랜드 시그니춰 건자두 1.58kg", "건과일", 15490, unit = "1.58kg", orderCount = 900),
        ProductDto(1216, "커클랜드 시그니춰 건블루베리 567g", "건과일", 15990, unit = "567g", orderCount = 730),
        ProductDto(1217, "썬뷰 유기농 건포도 198g(14.14g x 14개입） x 4", "건과일", 27490, unit = "198g(14.14g x 14개입) x 4", orderCount = 560),
        ProductDto(1105, "켈로그리얼그래놀라400g x 3개입", "시리얼", 17990, unit = "400g x 3개입", orderCount = 900),
        ProductDto(1106, "켈로그 아몬드 푸레이크 600g x 3개입", "시리얼", 15190, unit = "600g x 3개입", orderCount = 730),
        ProductDto(1107, "브룩팜 에센셜 그래놀라 1kg", "시리얼", 15490, unit = "1kg", orderCount = 560),
        ProductDto(1221, "데 체코 유기농 스파게티 500g x 4", "면·곡물", 18990, unit = "500g x 4", orderCount = 900),
        ProductDto(1222, "갈로팔로 스파게티 500g x 8 /최소구매 2", "면·곡물", 12490, unit = "500g x 8", orderCount = 730),
        ProductDto(1223, "데 체코 삼색 푸실리 500g x 3 & 파팔레 500g x 3", "면·곡물", 26290, unit = "500g x 3 + 500g x 3", orderCount = 560),
        ProductDto(1226, "안동 부침 두부 350g x 4 + 찌개용 두부 350g x 4", "두부·반찬", 20990, unit = "350g x 4 + 350g x 4", orderCount = 900),
        ProductDto(1227, "안동 부침 두부 350g x 8", "두부·반찬", 17990, unit = "350g x 8", orderCount = 730),
        ProductDto(1228, "안동 찌개용 두부 350g x 8", "두부·반찬", 20990, unit = "350g x 8", orderCount = 560),
        ProductDto(1152, "동원에프엔비 그릴리직화후랑크 250g x 6", "가공육", 21490, unit = "250g x 6", orderCount = 900),
        ProductDto(1153, "동원그릴리직화초리조부어스트 315g x 5", "가공육", 22990, unit = "315g x 5", orderCount = 730),
        ProductDto(1154, "캠핑 & 통그릴 부어스트500g x 3", "가공육", 16990, unit = "500g x 3", orderCount = 560),
        ProductDto(1134, "동원EPA 참치150g x 10", "통조림", 23990, unit = "150g x 10", orderCount = 900),
        ProductDto(1135, "동원 고추참치 100g x 12", "통조림", 20990, unit = "100g x 12", orderCount = 730),
        ProductDto(1136, "동원 고추참치 150g x 12", "통조림", 27490, unit = "150g x 12", orderCount = 560),
        ProductDto(1197, "커클랜드 시그니춰 엑스트라 버진 올리브유 3L (스페인)", "오일", 29990, unit = "3L", orderCount = 900),
        ProductDto(1198, "이바라 엑스트라 버진 올리브 오일 1L x 2", "오일", 39990, unit = "1L x 2", orderCount = 730),
        ProductDto(1199, "OLITALIA 유기농 엑스트라버진 올리브유 1L", "오일", 18990, unit = "1L", orderCount = 560),
        ProductDto(1203, "커클랜드 시그니춰 벌꿀 3kg", "소스·조미료", 48990, unit = "3kg", orderCount = 900),
        ProductDto(1204, "커클랜드 시그니춰 블루 아가베 시럽 1.02kg x 2", "소스·조미료", 18990, unit = "1.02kg x 2", orderCount = 730),
        ProductDto(1205, "본비 야생화 꿀 2kg x 2", "소스·조미료", 59900, unit = "2kg x 2", orderCount = 560),
        ProductDto(1209, "루템 THE 산양유 단백질 7000 252g x 2", "건강식품", 32990, unit = "252g x 2", orderCount = 900),
        ProductDto(1210, "골드 스탠다드 웨이 단백질 보충제 2.74kg", "건강식품", 131900, unit = "2.74kg", orderCount = 730),
        ProductDto(1211, "셀렉스 프로핏 완전단백질 - 밀크바닐라 250ml x 24팩", "건강식품", 38990, unit = "250ml x 24팩", orderCount = 560),
        ProductDto(1232, "하겐다즈 미니컵 컬렉션 100ml x 10", "디저트", 39990, unit = "100ml x 10", orderCount = 900),
        ProductDto(1233, "하겐다즈스틱바80mlx8", "디저트", 30990, unit = "80ml x 8", orderCount = 730),
        ProductDto(1234, "하겐다즈 하프갤런 바닐라 1.89L", "디저트", 31990, unit = "1.89L", orderCount = 560),
        ProductDto(1266, "크리넥스 데코&소프트 3겹 화장지 40m x 30롤 x 2", "생활용품", 58900, unit = "40m x 30롤 x 2", orderCount = 900),
        ProductDto(1267, "깨끗한나라 촉앤감 로얄화이트 화장지40m x 30롤 x 2팩", "생활용품", 39990, unit = "40m x 30롤 x 2팩", orderCount = 730),
        ProductDto(1268, "커클랜드 시그니춰 프리미엄 3겹화장지40m x 30롤", "생활용품", 25990, unit = "40m x 30롤", orderCount = 560),
    )
}

@Singleton
class FakeAuthRepository @Inject constructor(
    private val tokenStore: TokenStore,
) : AuthRepository {
    private val registered = mutableSetOf("test@bigcart.com")
    /** 이미 쓰는 닉네임. 서버 흉내. */
    private val nicknames = mutableSetOf("빅카트")
    /** 쇼퍼로 가입한 이메일. 로그인하면 승인 전 쇼퍼다. */
    private val shoppers = mutableSetOf<String>()

    override suspend fun signup(request: SignupRequest): Result<Unit> {
        delay(FAKE_DELAY)
        val nickname = request.nickname?.trim()?.takeIf { it.isNotEmpty() }
        if (request.email in registered) return Result.failure(ApiException(ApiErrorCode.EMAIL_DUPLICATED))
        if (nickname != null && nickname in nicknames) return Result.failure(ApiException(ApiErrorCode.NICKNAME_DUPLICATED))
        registered += request.email
        if (request.role == Role.SHOPPER) shoppers += request.email
        if (nickname != null) nicknames += nickname
        return Result.success(Unit)
    }

    override suspend fun isEmailAvailable(email: String): Result<Boolean> {
        delay(FAKE_DELAY)
        return Result.success(email !in registered)
    }

    /** 서버 흉내: 2~20자가 아니면 INVALID_INPUT, "바보"가 들어 있으면 비속어로 본다, "빅카트"는 이미 쓰는 닉네임. */
    override suspend fun isNicknameAvailable(nickname: String): Result<Boolean> {
        delay(FAKE_DELAY)
        val n = nickname.trim()
        if (!NicknameRule.isValidLength(n)) return Result.failure(ApiException(ApiErrorCode.INVALID_INPUT))
        if ("바보" in n) return Result.failure(ApiException(ApiErrorCode.NICKNAME_NOT_ALLOWED))
        return Result.success(n !in nicknames)
    }

    /** shopper 로 시작하는 이메일은 승인된 쇼퍼, pending 으로 시작하면 승인 대기 쇼퍼로 로그인된다. */
    override suspend fun login(email: String, password: String, autoLogin: Boolean, expectedRole: Role?): Result<LoginResponse> {
        delay(FAKE_DELAY)
        if (password.length < 4) return Result.failure(ApiException(ApiErrorCode.INVALID_CREDENTIALS))
        val res = when {
            email.startsWith("shopper") -> LoginResponse(fakeToken(email), Role.SHOPPER, approved = true)
            email.startsWith("pending") || email in shoppers -> LoginResponse(fakeToken(email), Role.SHOPPER, approved = false)
            else -> LoginResponse(fakeToken(email), Role.CUSTOMER)
        }
        if (expectedRole != null && res.role != expectedRole) return Result.failure(RoleMismatchException(res.role))
        tokenStore.saveSession(Session(res.accessToken, res.role, res.approved), autoLogin)
        return Result.success(res)
    }

    /** 서버 토큰처럼 회원 id 가 sub 에 든 모양(서명 없음). 이메일마다 id 가 달라 장바구니도 따로다. */
    private fun fakeToken(email: String): String {
        val payload = """{"sub":"${email.hashCode()}"}"""
        return "fake.${Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray())}.fake"
    }

    override suspend fun logout(): Result<Unit> {
        tokenStore.clear()
        return Result.success(Unit)
    }

    /** 서버 흉내: 4자보다 짧으면 틀린 비밀번호, "주문중"이면 끝나지 않은 주문이 있는 회원. */
    override suspend fun withdraw(password: String): Result<Unit> {
        delay(FAKE_DELAY)
        if (password.length < 4) return Result.failure(ApiException(ApiErrorCode.INVALID_PASSWORD))
        if (password == "주문중") return Result.failure(ApiException(ApiErrorCode.WITHDRAWAL_BLOCKED))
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

    override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int): Result<PageResponse<ProductDto>> {
        delay(FAKE_DELAY)
        val list = FakeData.products
            .filter { ProductVisual.matches(category, it.category) }
            .filter { keyword.isNullOrBlank() || it.name.contains(keyword, ignoreCase = true) }
        return Result.success(PageResponse(list, page = 0, size = list.size, totalElements = list.size.toLong(), last = true))
    }

    override suspend fun getProduct(productId: Long): Result<ProductDetailDto> {
        delay(FAKE_DELAY)
        val p = FakeData.products.firstOrNull { it.id == productId }
            ?: return Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
        return Result.success(
            ProductDetailDto(
                id = p.id, name = p.name, category = p.category, price = p.price, imageUrl = p.imageUrl, unit = p.unit,
                rating = 4.4, reviewCount = FakeData.sampleReviews.size, orderCount = p.orderCount, storeName = "코스트코 대구점",
                unitPriceLabel = if (p.id == 1L) "개당 749원" else null,
                // A02(B 담당) 응답 예시. 서버가 없을 때만 쓰는 고정 문구.
                reviewSummary = ReviewSummaryDto(
                    features = "쫄깃하고 크기가 커서 하나만 먹어도 든든하다고 해요\n혼자 먹기엔 양이 많아서 냉동해 두고 구워 먹는대요",
                    recommendedFor = "아침을 간단히 해결하고 싶은 분",
                    analyzedCount = FakeData.sampleReviews.size,
                ),
                reviews = FakeData.sampleReviews.take(5),
            ),
        )
    }
}

/** 서버가 없으니 늘 연결 실패다. 장바구니는 기기 안의 회원별 장바구니만으로 동작한다. */
class FakeServerCartRepository @Inject constructor() : ServerCartRepository {
    override suspend fun getCart(memberId: Long): Result<List<CartItemDto>> = offline()
    override suspend fun setQuantity(memberId: Long, productId: Long, quantity: Int): Result<Unit> = offline()
    override suspend fun remove(memberId: Long, productId: Long): Result<Unit> = offline()
    private fun <T> offline(): Result<T> = Result.failure(ApiException(ApiErrorCode.NETWORK))
}

/** 서버의 배송지 규칙(최대 10개, 첫 배송지가 기본, 기본을 지우면 가장 먼저 추가한 것이 기본)을 메모리에서 흉내 낸다. */
@Singleton
class FakeAddressRepository @Inject constructor() : AddressRepository {
    private var nextId = 3L
    private var items = listOf(
        AddressDto(1, "집", "41585", "대구 북구 검단로 97", "101동 302호", isDefault = true),
        AddressDto(2, "직장", "41068", "대구 동구 첨단로 53", "12층"),
    )

    override suspend fun getAddresses(): Result<List<AddressDto>> {
        delay(FAKE_DELAY)
        return Result.success(items.sortedWith(compareByDescending<AddressDto> { it.isDefault }.thenBy { it.id }))
    }

    override suspend fun add(request: AddressRequest): Result<AddressDto> {
        delay(FAKE_DELAY)
        if (items.size >= 10) return Result.failure(ApiException(ApiErrorCode.ADDRESS_LIMIT_EXCEEDED))
        val added = request.toDto(nextId++, isDefault = items.isEmpty())
        items = items + added
        return Result.success(added)
    }

    override suspend fun update(addressId: Long, request: AddressRequest): Result<AddressDto> {
        delay(FAKE_DELAY)
        val old = items.firstOrNull { it.id == addressId } ?: return notFound()
        val changed = request.toDto(addressId, old.isDefault)
        items = items.map { if (it.id == addressId) changed else it }
        return Result.success(changed)
    }

    override suspend fun delete(addressId: Long): Result<Unit> {
        delay(FAKE_DELAY)
        val old = items.firstOrNull { it.id == addressId } ?: return notFound()
        items = items - old
        items.firstOrNull()?.takeIf { old.isDefault }?.let { markDefault(it.id) }
        return Result.success(Unit)
    }

    override suspend fun setDefault(addressId: Long): Result<Unit> {
        delay(FAKE_DELAY)
        if (items.none { it.id == addressId }) return notFound()
        markDefault(addressId)
        return Result.success(Unit)
    }

    private fun markDefault(addressId: Long) { items = items.map { it.copy(isDefault = it.id == addressId) } }
    private fun <T> notFound(): Result<T> = Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
    private fun AddressRequest.toDto(id: Long, isDefault: Boolean) =
        AddressDto(id, label, zonecode, roadAddress, detail.orEmpty(), isDefault)
}

@Singleton
class FakeOrderRepository @Inject constructor() : OrderRepository {
    private var nextId = 1025L
    private val orders = mutableMapOf(
        1024L to OrderDetailDto(
            id = 1024, storeName = "코스트코 대구점", status = OrderStatus.SHOPPING,
            shopperName = "박도형", shopperPhone = "010-0000-0000",
            items = listOf(
                OrderItemDto(2, "무항생제 특란 30구", 1, 9_490, ItemStatus.PICKED),
                OrderItemDto(3, "그릭요거트 1kg", 1, 7_980, ItemStatus.PICKED),
                OrderItemDto(1, "플레인 베이글 12입", 1, 8_990, ItemStatus.SOLD_OUT),
                OrderItemDto(4, "우유 2.3L × 2", 1, 7_980, ItemStatus.PENDING),
            ),
            itemsAmount = 34_440, serviceFee = fakeServiceFee(34_440), deliveryFee = 3_500, refundAmount = 8_990, totalAmount = 32_450,
            address = "대구 동구 첨단로 ○○, 101동 1001호", createdAt = "2026-12-12T10:02:00", deliveryDate = "2026-12-12", deliveryTime = "18:00",
        ),
    )

    /**
     * 가짜 "서버" 견적: 서버 정책을 흉내 낸 값(앱 화면은 이 값을 표시만 한다).
     * 수수료는 [fakeServiceFee], 배송비 3,500원.
     */
    override suspend fun quote(request: QuoteRequest): Result<QuoteResponse> {
        delay(FAKE_DELAY)
        val items = request.items.sumOf { i -> (FakeData.products.firstOrNull { it.id == i.productId }?.price ?: 0) * i.quantity }
        val fee = fakeServiceFee(items)
        val delivery = if (items == 0) 0 else 3_500
        return Result.success(
            QuoteResponse(itemsAmount = items, serviceFee = fee, deliveryFee = delivery, totalAmount = items + fee + delivery, deliveryAvailable = true),
        )
    }

    override suspend fun createOrder(request: CreateOrderRequest): Result<Long> {
        delay(FAKE_DELAY)
        val q = quote(QuoteRequest(request.storeId, request.items)).getOrThrow()
        val id = nextId++
        orders[id] = OrderDetailDto(
            id = id, storeName = FakeData.stores.first { it.id == request.storeId }.name,
            status = OrderStatus.PLACED,
            items = request.items.map { i ->
                val p = FakeData.products.first { it.id == i.productId }
                OrderItemDto(p.id, p.name, i.quantity, p.price, ItemStatus.PENDING)
            },
            itemsAmount = q.itemsAmount, serviceFee = q.serviceFee, deliveryFee = q.deliveryFee, totalAmount = q.totalAmount,
            address = request.address, createdAt = "2026-12-12T12:00:00",
            deliveryDate = request.deliveryDate, deliveryTime = request.deliveryTime,
        )
        return Result.success(id)
    }

    override suspend fun getMyOrders(): Result<List<OrderSummaryDto>> {
        delay(FAKE_DELAY)
        return Result.success(
            orders.values.sortedByDescending { it.id }.map {
                OrderSummaryDto(it.id, it.storeName, it.status, it.totalAmount, it.createdAt, it.items.size, it.deliveryDate, it.deliveryTime)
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

/** 쓴 상품평은 앱을 끌 때까지만 기억한다. 주문 상세의 reviewId 는 서버 몫이라 여기서 바뀌지 않는다. */
@Singleton
class FakeReviewRepository @Inject constructor() : ReviewRepository {
    private val reviews = mutableMapOf<Long, ReviewDto>()

    /** 서버 없이 상품 상세의 상품평 목록·정렬·더 보기를 확인하는 고정 예시. 내가 쓴 상품평이 앞에 붙는다. */
    override suspend fun getReviews(productId: Long, sort: ReviewSort, page: Int): Result<PageResponse<ReviewDto>> {
        delay(FAKE_DELAY)
        val all = (reviews.values.toList() + FakeData.sampleReviews).let { list ->
            when (sort) {
                ReviewSort.LATEST -> list
                ReviewSort.HIGHEST -> list.sortedByDescending { it.rating }
                ReviewSort.LOWEST -> list.sortedBy { it.rating }
            }
        }
        val size = 5
        val chunk = all.drop(page * size).take(size)
        return Result.success(PageResponse(chunk, page, size, all.size.toLong(), last = (page + 1) * size >= all.size))
    }

    override suspend fun getReview(reviewId: Long): Result<MyReviewDto> {
        delay(FAKE_DELAY)
        return reviews[reviewId]?.let { Result.success(MyReviewDto(it.id, productId = 0, rating = it.rating, content = it.content)) }
            ?: Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
    }

    override suspend fun createReview(productId: Long, orderItemId: Long, rating: Int, content: String): Result<Unit> {
        delay(FAKE_DELAY)
        if (orderItemId in reviews) return Result.failure(ApiException(ApiErrorCode.REVIEW_ALREADY_WRITTEN))
        reviews[orderItemId] = ReviewDto(orderItemId, "나", rating, content)
        return Result.success(Unit)
    }

    override suspend fun updateReview(reviewId: Long, rating: Int, content: String): Result<Unit> {
        delay(FAKE_DELAY)
        val r = reviews[reviewId] ?: return Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
        reviews[reviewId] = r.copy(rating = rating, content = content)
        return Result.success(Unit)
    }

    override suspend fun deleteReview(reviewId: Long): Result<Unit> {
        delay(FAKE_DELAY)
        return if (reviews.remove(reviewId) != null) Result.success(Unit) else Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
    }

    /** 서버처럼 같은 상품평은 한 번만 신고된다. 내가 쓴 상품평(이 가짜가 기억하는 것)은 신고할 수 없다. */
    override suspend fun reportReview(reviewId: Long, reason: ReviewReportReason, detail: String?): Result<Unit> {
        delay(FAKE_DELAY)
        if (reviewId in reviews) return Result.failure(ApiException(ApiErrorCode.REVIEW_REPORT_OWN))
        if (!reported.add(reviewId)) return Result.failure(ApiException(ApiErrorCode.REVIEW_ALREADY_REPORTED))
        return Result.success(Unit)
    }

    private val reported = mutableSetOf<Long>()
}

@Singleton
class FakeMemberRepository @Inject constructor() : MemberRepository {
    private var name = "김민지"
    private var phone = "010-1234-5678"
    private var nickname: String? = null
    private var profileImageUrl: String? = null

    /** 서버 흉내: 휴대폰 번호 형식이 맞지 않으면 INVALID_INPUT. */
    override suspend fun updateMe(name: String, phone: String): Result<MemberDto> {
        delay(FAKE_DELAY)
        if (name.isBlank() || !PhoneRule.isValid(phone)) return Result.failure(ApiException(ApiErrorCode.INVALID_INPUT))
        this.name = name.trim()
        this.phone = phone.trim()
        return getMe()
    }

    override suspend fun getMe() = Result.success(MemberDto(1, "test@bigcart.com", name, phone, Role.CUSTOMER, stampCount = 1, nickname = nickname, grade = "WELCOME", profileImageUrl = profileImageUrl))

    /** 서버 흉내: 사진을 기기 임시 파일로 두고 그 주소를 돌려준다. */
    override suspend fun updateProfileImage(jpeg: ByteArray): Result<MemberDto> {
        delay(FAKE_DELAY)
        val file = java.io.File.createTempFile("profile", ".jpg").apply { writeBytes(jpeg) }
        profileImageUrl = file.toURI().toString()
        return getMe()
    }

    /** 서버 흉내: FakeAuthRepository 의 닉네임 확인과 같은 규칙. */
    override suspend fun updateNickname(nickname: String): Result<Unit> {
        delay(FAKE_DELAY)
        val n = nickname.trim()
        if (!NicknameRule.isValidLength(n)) return Result.failure(ApiException(ApiErrorCode.INVALID_INPUT))
        if ("바보" in n) return Result.failure(ApiException(ApiErrorCode.NICKNAME_NOT_ALLOWED))
        if (n == "빅카트") return Result.failure(ApiException(ApiErrorCode.NICKNAME_DUPLICATED))
        this.nickname = n
        return Result.success(Unit)
    }

    private var notifications = listOf(
        NotificationDto(1, "ITEM_STATUS_CHANGED", "품절 안내", "플레인 베이글 12입이 품절되어 주문에서 제외됐어요. 8,990원은 자동 환불돼요.", 1024, false, "2026-12-12T17:12:00"),
        NotificationDto(2, "ORDER_STATUS_CHANGED", "장보기를 시작했어요", "쇼퍼가 코스트코 대구점에 도착했어요.", 1024, true, "2026-12-12T17:02:00"),
    )

    override suspend fun getNotifications() = Result.success(notifications)

    override suspend fun markAllNotificationsRead(): Result<Unit> {
        notifications = notifications.map { it.copy(read = true) }
        return Result.success(Unit)
    }

    override suspend fun deleteNotification(notificationId: Long): Result<Unit> {
        if (notifications.none { it.id == notificationId }) return Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
        notifications = notifications.filterNot { it.id == notificationId }
        return Result.success(Unit)
    }

    override suspend fun registerFcmToken(token: String) = Result.success(Unit)
}
