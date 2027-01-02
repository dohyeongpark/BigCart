package com.bigcart.customer

import com.bigcart.core.network.dto.SplitRoomStatus
import com.bigcart.customer.data.fake.FakeGroupBuyData
import com.bigcart.customer.data.groupbuy.SmallCartItem
import com.bigcart.customer.data.groupbuy.SplitRoom
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.ui.groupbuy.CreateForm
import com.bigcart.customer.ui.groupbuy.GroupBuyActions
import com.bigcart.customer.ui.groupbuy.GroupBuyContent
import com.bigcart.customer.ui.groupbuy.GroupBuyPage
import com.bigcart.customer.ui.groupbuy.GroupBuyUiState
import com.bigcart.customer.ui.groupbuy.SmallCheckoutContent
import com.bigcart.customer.ui.groupbuy.SmallCheckoutUiState
import com.bigcart.customer.ui.order.AddressPickerState
import com.bigcart.core.designsystem.ProductVisual
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.CustomerBottomNavigation
import com.bigcart.core.designsystem.CustomerTab
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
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
import com.bigcart.core.network.dto.QuoteRequest
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.network.dto.QuoteResponse
import com.bigcart.core.network.dto.ReviewDto
import com.bigcart.core.network.dto.ReviewSummaryDto
import com.bigcart.core.network.dto.Role
import com.bigcart.core.network.dto.SignupRequest
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.Reorder
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.fake.FakeData
import com.bigcart.customer.data.repository.AuthRepository
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.auth.FindIdContent
import com.bigcart.customer.ui.auth.FindIdUiState
import com.bigcart.customer.ui.auth.FindPasswordContent
import com.bigcart.customer.ui.auth.FindPasswordStep
import com.bigcart.customer.ui.auth.FindPasswordUiState
import com.bigcart.customer.ui.auth.LoginContent
import com.bigcart.customer.ui.auth.LoginScreen
import com.bigcart.customer.ui.auth.LoginUiState
import com.bigcart.customer.ui.auth.ShopperApplyScreen
import com.bigcart.customer.ui.auth.LoginViewModel
import com.bigcart.customer.ui.auth.PostcodeResult
import com.bigcart.customer.ui.auth.SignupScreen
import com.bigcart.customer.ui.auth.SignupViewModel
import com.bigcart.customer.data.CartSummary
import com.bigcart.customer.ui.cart.CartContent
import com.bigcart.customer.ui.cart.CartScreen
import com.bigcart.customer.ui.cart.CartUiState
import com.bigcart.customer.ui.cart.CartViewModel
import com.bigcart.customer.ui.category.CategoryScreen
import com.bigcart.customer.ui.category.CategoryViewModel
import com.bigcart.customer.ui.home.HomeScreen
import com.bigcart.customer.ui.home.HomeViewModel
import com.bigcart.customer.ui.mypage.MyPageContent
import com.bigcart.customer.ui.mypage.MyPageScreen
import com.bigcart.customer.ui.mypage.MyPageUiState
import com.bigcart.customer.ui.mypage.MySheet
import com.bigcart.customer.ui.mypage.MyPageViewModel
import com.bigcart.customer.ui.notification.NotificationScreen
import com.bigcart.customer.ui.notification.NotificationViewModel
import com.bigcart.customer.ui.wishlist.WishlistContent
import com.bigcart.customer.ui.wishlist.WishlistUiState
import com.bigcart.customer.data.WishItem
import com.bigcart.customer.data.SavedAddress
import com.bigcart.customer.ui.order.AddressEditContent
import com.bigcart.customer.ui.order.AddressListContent
import com.bigcart.customer.ui.order.CheckoutContent
import com.bigcart.customer.ui.order.CheckoutScreen
import com.bigcart.customer.ui.order.CheckoutUiState
import com.bigcart.customer.ui.order.CheckoutViewModel
import com.bigcart.customer.ui.order.OrderDetailScreen
import com.bigcart.customer.ui.order.OrderDetailViewModel
import com.bigcart.customer.ui.order.OrderListScreen
import com.bigcart.customer.ui.order.OrderListViewModel
import com.bigcart.customer.ui.product.ProductDetailScreen
import com.bigcart.customer.ui.product.ProductDetailViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * 고객 화면 PNG(피그마 비교용). 기능 코드는 건드리지 않고, 화면의 vm 인자에 테스트용 가짜 저장소로 만든 ViewModel 을 넘긴다.
 * 테스트 가짜 저장소는 지연(delay)이 없어서 Main 을 UnconfinedTestDispatcher 로 두면 데이터가 바로 채워진다.
 * 탭 화면(홈·카테고리·주문내역·마이)은 CustomerMainScreen 처럼 하단 탭을 함께 그린다.
 * 실행: ./gradlew :customer:recordPaparazziDebug → customer/src/test/snapshots/images
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CustomerScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun shot(name: String, content: @Composable () -> Unit) =
        paparazzi.snapshot(name) { BigCartTheme { content() } }

    @Composable
    private fun WithTabs(tab: CustomerTab, underBar: Boolean = false, content: @Composable () -> Unit) {
        com.bigcart.core.designsystem.BottomNavScaffold(
            bottomBar = { CustomerBottomNavigation(selected = tab, onSelect = {}) },
            modifier = Modifier.fillMaxSize(), contentUnderBar = underBar, content = content,
        )
    }

    // ---------- 테스트용 가짜 저장소(지연 없음) ----------

    private val sampleCart = listOf(
        CartItemEntity(2, 1, "무항생제 특란 30구", 9_490, 1),
        CartItemEntity(3, 1, "그릭요거트 1kg", 7_980, 2),
        CartItemEntity(7, 1, "미국산 삼겹살 2kg", 32_900, 1),
    )

    private fun cartRepo(items: List<CartItemEntity> = sampleCart) = offlineCart(items)

    private class Products(private val fail: Boolean = false, private val empty: Boolean = false) : ProductRepository {
        override suspend fun getStores(): Result<List<StoreDto>> = Result.success(FakeData.stores)
        override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int): Result<PageResponse<ProductDto>> {
            if (fail) return Result.failure(ApiException(ApiErrorCode.NETWORK))
            val list = if (empty) emptyList() else FakeData.products.filter { ProductVisual.matches(category, it.category) }
            return Result.success(PageResponse(list, page = 0, size = list.size, totalElements = list.size.toLong(), last = true))
        }
        override suspend fun getProduct(productId: Long): Result<ProductDetailDto> {
            val p = FakeData.products.first { it.id == productId }
            return Result.success(
                ProductDetailDto(
                    id = p.id, name = p.name, category = p.category, price = p.price, imageUrl = p.imageUrl, unit = p.unit,
                    rating = 4.7, reviewCount = 312, orderCount = p.orderCount, storeName = "코스트코 대구점",
                    unitPriceLabel = if (p.id == 1L) "개당 749원" else null,
                    reviewSummary = ReviewSummaryDto(
                        features = "쫄깃하고 크기가 커서 하나만 먹어도 든든하다고 해요\n혼자 먹기엔 양이 많아서 냉동해 두고 구워 먹는대요",
                        recommendedFor = "아침을 간단히 해결하고 싶은 분",
                        analyzedCount = 312,
                    ),
                    reviews = listOf(ReviewDto(1, "민트초코", 5, "냉동했다가 구워 먹으면 갓 산 것 같아요. 크림치즈랑 같이 담는 걸 추천해요.")),
                ),
            )
        }
    }

    private class Orders(
        private val detail: OrderDetailDto? = null,
        private val list: List<OrderSummaryDto> = emptyList(),
        private val deliveryAvailable: Boolean = true,
    ) : OrderRepository {
        override suspend fun quote(request: QuoteRequest): Result<QuoteResponse> {
            val items = request.items.sumOf { i -> (FakeData.products.firstOrNull { it.id == i.productId }?.price ?: 0) * i.quantity }
            return Result.success(
                QuoteResponse(
                    itemsAmount = items, serviceFee = 3_000, deliveryFee = 3_000,
                    totalAmount = items + 3_000 + 3_000,
                    deliveryAvailable = deliveryAvailable,
                ),
            )
        }
        override suspend fun createOrder(request: CreateOrderRequest): Result<Long> = Result.success(1025)
        override suspend fun getMyOrders(): Result<List<OrderSummaryDto>> = Result.success(list)
        override suspend fun getOrder(orderId: Long): Result<OrderDetailDto> =
            detail?.let { Result.success(it) } ?: Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
        override suspend fun cancelOrder(orderId: Long): Result<Unit> = Result.success(Unit)
    }

    private class Members(private val notifications: List<NotificationDto> = SAMPLE_NOTIFICATIONS) : MemberRepository {
        override suspend fun getMe() = Result.success(MemberDto(1, "test@bigcart.com", "김민지", "010-1234-5678", Role.CUSTOMER))
        override suspend fun updateNickname(nickname: String) = Result.success(Unit)
        override suspend fun getNotifications() = Result.success(notifications)
        override suspend fun markAllNotificationsRead() = Result.success(Unit)
        override suspend fun deleteNotification(notificationId: Long) = Result.success(Unit)
        override suspend fun registerFcmToken(token: String) = Result.success(Unit)
    }

    private class Auth : AuthRepository {
        override suspend fun signup(request: SignupRequest) = Result.success(Unit)
        override suspend fun isEmailAvailable(email: String) = Result.success(true)
        override suspend fun isNicknameAvailable(nickname: String) = Result.success(true)
        override suspend fun login(email: String, password: String, autoLogin: Boolean, expectedRole: Role?) = Result.success(LoginResponse("t", Role.CUSTOMER))
        override suspend fun logout() = Result.success(Unit)
        override suspend fun findEmail(name: String, phone: String) = Result.success(FindEmailResponse("bi***@gmail.com", "2026-12-11"))
        override suspend fun requestPasswordResetCode(email: String, name: String) = Result.success(180)
        override suspend fun verifyPasswordResetCode(email: String, code: String) = Result.success("t")
        override suspend fun resetPassword(resetToken: String, newPassword: String) = Result.success(Unit)
    }

    /** 로딩 상태 확인용: 응답이 오지 않는 저장소. */
    private class HangingProducts : ProductRepository by Products() {
        override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int): Result<PageResponse<ProductDto>> = awaitCancellation()
    }

    companion object {
        val SAMPLE_NOTIFICATIONS = listOf(
            NotificationDto(1, "ITEM_STATUS_CHANGED", "품절 안내", "플레인 베이글 12입이 품절되어 주문에서 제외됐어요. 8,990원은 자동 환불돼요.", 1024, false, "2026-12-12T17:12:00"),
            NotificationDto(2, "ORDER_STATUS_CHANGED", "장보기를 시작했어요", "쇼퍼가 코스트코 대구점에 도착했어요.", 1024, true, "2026-12-12T17:02:00"),
        )

        private val items1024 = listOf(
            OrderItemDto(2, "무항생제 특란 30구", 1, 9_490, ItemStatus.PICKED),
            OrderItemDto(3, "그릭요거트 1kg", 1, 7_980, ItemStatus.PICKED),
            OrderItemDto(1, "플레인 베이글 12입", 1, 8_990, ItemStatus.SOLD_OUT),
            OrderItemDto(4, "우유 2.3L × 2", 1, 7_980, ItemStatus.PENDING),
        )

        private fun order(status: OrderStatus, items: List<OrderItemDto> = items1024, refund: Int = 8_990, total: Int = 25_450, shopper: Boolean = true) =
            OrderDetailDto(
                id = 1024, storeName = "코스트코 대구점", status = status,
                shopperName = if (shopper) "박도형" else null, shopperPhone = if (shopper) "010-0000-0000" else null,
                items = items, itemsAmount = 34_440, serviceFee = 0, deliveryFee = 0, refundAmount = refund, totalAmount = total,
                address = "대구 동구 첨단로 ○○, 101동 1001호", createdAt = "2026-12-12T10:02:00", deliveryDate = "2026-12-12", deliveryTime = "18:00",
            )

        val ORDER_PLACED = order(OrderStatus.PLACED, items1024.map { it.copy(status = ItemStatus.PENDING) }, refund = 0, total = 34_440, shopper = false)
        val ORDER_SHOPPING = order(OrderStatus.SHOPPING)
        val ORDER_DELIVERING = order(OrderStatus.DELIVERING, items1024.map { if (it.status == ItemStatus.PENDING) it.copy(status = ItemStatus.PICKED) else it })
        // 품목마다 상품평 버튼: 쓴 것(수정)·안 쓴 것(쓰기)·품절(없음)
        val ORDER_COMPLETED = order(OrderStatus.COMPLETED, ORDER_DELIVERING.items.mapIndexed { i, it -> it.copy(orderItemId = i + 1L, reviewId = if (i == 0) 7L else null) })
        val ORDER_ALL_SOLD_OUT = order(OrderStatus.CANCELED, items1024.map { it.copy(status = ItemStatus.SOLD_OUT) }, refund = 34_440, total = 0)

        val ORDER_LIST = listOf(
            OrderSummaryDto(1024, "코스트코 대구점", OrderStatus.SHOPPING, 25_450, "2026-12-12T10:02:00", 4, "2026-12-12", "18:00"),
            OrderSummaryDto(1019, "코스트코 대구혁신도시점", OrderStatus.COMPLETED, 41_870, "2026-12-08T18:20:00", 3, "2026-12-09", "14:00"),
            OrderSummaryDto(1011, "코스트코 대구점", OrderStatus.CANCELED, 0, "2026-12-02T09:10:00", 2),
        )
    }

    private fun reorder() = Reorder(Orders(), Products(), cartRepo(emptyList()))

    // ---------- 하단 탭 화면 ----------

    private fun homeVm(products: ProductRepository = Products(), cart: CartRepository = cartRepo(emptyList())) =
        HomeViewModel(products, StoreSelection(), cart, Orders(), Members())

    /** 하단 탭 선택 모양(시안 update "01_소분구매_방목록"). */
    private fun splitOrder(status: com.bigcart.core.model.OrderStatus) = com.bigcart.core.designsystem.UiState.Success(
        com.bigcart.customer.data.fake.FakeGroupBuyData.run { advance(order(ramenRoom.withMine(9001, 8).copy(status = com.bigcart.core.network.dto.SplitRoomStatus.FULL), 5000, "2026-12-22T14:00:00"), status) },
    )
    @Test fun splitOrder_placed() = shot("splitOrder_placed") {
        com.bigcart.customer.ui.groupbuy.SplitOrderContent(splitOrder(com.bigcart.core.model.OrderStatus.PLACED), {}, {})
    }
    @Test fun splitOrder_delivering() = shot("splitOrder_delivering") {
        com.bigcart.customer.ui.groupbuy.SplitOrderContent(splitOrder(com.bigcart.core.model.OrderStatus.DELIVERING), {}, {})
    }
    private fun groupBuy(page: GroupBuyPage, room: SplitRoom) = GroupBuyUiState(page = page) to listOf(room)
    private val ramenRoom = FakeGroupBuyData.ramenRoom
    private fun shotRoom(name: String, room: SplitRoom, page: GroupBuyPage = GroupBuyPage.Detail(1)) = shot(name) {
        val (s, rooms) = groupBuy(page, room)
        WithTabs(CustomerTab.GroupBuy) { GroupBuyContent(s, rooms, GroupBuyActions()) }
    }
    @Test fun groupBuy_list() = shotRoom("groupBuy_list", ramenRoom, GroupBuyPage.List)
    /** 방장·참여 중·남의 방과 모집 중·모집 완료·모집 마감이 한 목록에 있다. */
    private val mixedRooms = FakeGroupBuyData.run {
        listOf(
            ramenRoom.withMine(9001, 1).copy(isHost = true),
            ramenRoom.copy(id = 4, title = "라면 다 모였어요", status = SplitRoomStatus.FULL, items = ramenRoom.items.map { it.copy(collectedCount = it.totalCount) }),
            yogurtRoom.copy(id = 5, title = "어제 마감한 요거트", closesAt = java.time.LocalDateTime.of(2026, 1, 1, 0, 0)),
            duoRoom.withMine(9001, 2),
            yogurtRoom,
        )
    }
    private fun shotList(name: String, filter: com.bigcart.customer.ui.groupbuy.RoomFilter, rooms: List<SplitRoom> = mixedRooms) = shot(name) {
        WithTabs(CustomerTab.GroupBuy) { GroupBuyContent(GroupBuyUiState(filter = filter), rooms, GroupBuyActions()) }
    }
    @Test fun groupBuy_list_mixed() = shotList("groupBuy_list_mixed", com.bigcart.customer.ui.groupbuy.RoomFilter.All)
    @Test fun groupBuy_list_mine() = shotList("groupBuy_list_mine", com.bigcart.customer.ui.groupbuy.RoomFilter.Mine)
    @Test fun groupBuy_list_recruiting() = shotList("groupBuy_list_recruiting", com.bigcart.customer.ui.groupbuy.RoomFilter.Recruiting)
    @Test fun groupBuy_list_mine_empty() = shotList("groupBuy_list_mine_empty", com.bigcart.customer.ui.groupbuy.RoomFilter.Mine, listOf(ramenRoom))
    @Test fun groupBuy_detail() = shotRoom("groupBuy_detail", ramenRoom)
    @Test fun groupBuy_joined() = shotRoom("groupBuy_joined", ramenRoom.copy(isHost = true, myOrderId = 1, items = ramenRoom.items.map { it.copy(myQuantity = 1) }))
    @Test fun groupBuy_full() = shotRoom("groupBuy_full", FakeGroupBuyData.run { ramenRoom.withMine(9001, 8) }.copy(status = SplitRoomStatus.FULL))

    /** 상품이 두 개인 방. 요거트는 이미 다 모였다. */
    private val duoRoom = FakeGroupBuyData.duoRoom
    private val joinedDuo = FakeGroupBuyData.run { duoRoom.withMine(9001, 1) }
    private val duoPick = mapOf(9001L to 1, 9002L to 2)
    private fun shotDuo(name: String, state: GroupBuyUiState, room: SplitRoom = duoRoom) = shot(name) {
        WithTabs(CustomerTab.GroupBuy) { GroupBuyContent(state, listOf(room), GroupBuyActions()) }
    }
    @Test fun groupBuy_duo_create() = shotDuo(
        "groupBuy_duo_create",
        GroupBuyUiState(page = GroupBuyPage.Create, form = CreateForm("라면이랑 요거트 나눠요", FakeGroupBuyData.costco, FakeGroupBuyData.products)),
    )
    @Test fun groupBuy_duo_create_mine() = shotDuo(
        "groupBuy_duo_create_mine",
        GroupBuyUiState(
            page = GroupBuyPage.Create,
            form = CreateForm("라면이랑 요거트 나눠요", FakeGroupBuyData.costco, FakeGroupBuyData.products, mapOf(9001L to 2)),
        ),
    )
    @Test fun groupBuy_duo_list() = shotDuo("groupBuy_duo_list", GroupBuyUiState())
    @Test fun groupBuy_duo_detail() = shotDuo("groupBuy_duo_detail", GroupBuyUiState(page = GroupBuyPage.Detail(3)))
    @Test fun groupBuy_duo_joined() = shotDuo("groupBuy_duo_joined", GroupBuyUiState(page = GroupBuyPage.Detail(3)), joinedDuo)
    @Test fun groupBuy_duo_quantity() = shotDuo(
        "groupBuy_duo_quantity",
        GroupBuyUiState(page = GroupBuyPage.Quantity(3), quantities = mapOf(9001L to 2), quote = FakeGroupBuyData.quote(duoRoom, mapOf(9001L to 2))),
    )
    @Test fun groupBuy_duo_edit() = shotDuo(
        "groupBuy_duo_edit",
        GroupBuyUiState(page = GroupBuyPage.EditQuantity(3), quantities = mapOf(9001L to 1), quote = FakeGroupBuyData.quote(joinedDuo, mapOf(9001L to 1))), joinedDuo,
    )
    @Test fun smallCheckout_duo() = shotSmallCheckout("smallCheckout_duo", duoRoom, duoPick)
    @Test fun smallCheckout() = shotSmallCheckout("smallCheckout", ramenRoom, mapOf(9001L to 3))
    private fun shotSmallCheckout(name: String, room: SplitRoom, picked: Map<Long, Int>) = shot(name) {
        val q = FakeGroupBuyData.quote(room, picked)
        SmallCheckoutContent(
            SmallCheckoutUiState(
                SmallCartItem(room, q),
                AddressPickerState(selected = SavedAddress(1, "집", "41500", "대구 북구 예시로 24", "302호", isDefault = true)),
                LatLng(35.9, 128.6), q,
            ),
            {}, {},
        )
    }
    /** 가장 긴 탭 이름("상품 둘러보기")이 좁은 화면(360dp)과 큰 글자(1.3배)에서도 한 줄로 다 보이는지. */
    @Test fun bottomNavigation_narrow() = shot("bottomNavigation_narrow") {
        val density = androidx.compose.ui.platform.LocalDensity.current
        Column(Modifier.width(360.dp)) {
            listOf(1f, 1.3f).forEach { scale ->
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, scale),
                ) { CustomerBottomNavigation(selected = CustomerTab.Category, onSelect = {}) }
            }
        }
    }
    @Test fun bottomNavigation_groupBuy() = shot("bottomNavigation_groupBuy") { WithTabs(CustomerTab.GroupBuy) {} }

    @Test fun home() = shot("home") { WithTabs(CustomerTab.Home) { HomeScreen({}, {}, {}, {}, {}, vm = homeVm()) } }
    @Test fun home_withCart() = shot("home_withCart") { WithTabs(CustomerTab.Home) { HomeScreen({}, {}, {}, {}, {}, vm = homeVm(cart = cartRepo())) } }
    @Test fun home_loading() = shot("home_loading") { WithTabs(CustomerTab.Home) { HomeScreen({}, {}, {}, {}, {}, vm = homeVm(HangingProducts())) } }
    @Test fun home_error() = shot("home_error") { WithTabs(CustomerTab.Home) { HomeScreen({}, {}, {}, {}, {}, vm = homeVm(Products(fail = true))) } }
    @Test fun home_empty() = shot("home_empty") { WithTabs(CustomerTab.Home) { HomeScreen({}, {}, {}, {}, {}, vm = homeVm(Products(empty = true))) } }

    @Test fun category() {
        val vm = CategoryViewModel(Products(), cartRepo(emptyList()), StoreSelection()).also { it.select("") }
        shot("category") { WithTabs(CustomerTab.Category) { CategoryScreen("", {}, vm) } }
    }

    @Test fun category_dairy() {
        val vm = CategoryViewModel(Products(), cartRepo(emptyList()), StoreSelection()).also { it.select("유제품") }
        shot("category_dairy") { WithTabs(CustomerTab.Category) { CategoryScreen("유제품", {}, vm) } }
    }

    /** 서버 DB 기준 상위 탭(간식)과 하위 카테고리 글자 탭. 칩 줄이 그 칩까지 스크롤된다. */
    @Test fun category_snack() {
        val vm = CategoryViewModel(Products(), cartRepo(emptyList()), StoreSelection()).also { it.select("간식") }
        shot("category_snack") { WithTabs(CustomerTab.Category) { CategoryScreen("간식", {}, vm) } }
    }

    @Test fun category_snack_nut() {
        val vm = CategoryViewModel(Products(), cartRepo(emptyList()), StoreSelection()).also { it.select("간식"); it.selectSub("견과류") }
        shot("category_snack_nut") { WithTabs(CustomerTab.Category) { CategoryScreen("간식", {}, vm) } }
    }

    /** 카드(2열) 보기 + 낮은 가격순, 장바구니 배지. */
    @Test fun category_grid_priceLow() {
        val vm = CategoryViewModel(Products(), cartRepo(), StoreSelection()).also {
            it.select(""); it.selectSort(com.bigcart.customer.ui.category.ProductSort.PriceLow); it.toggleLayout()
        }
        shot("category_grid_priceLow") { WithTabs(CustomerTab.Category) { CategoryScreen("", {}, vm) } }
    }
    @Test fun orderList() {
        val vm = OrderListViewModel(Orders(list = ORDER_LIST), reorder()).also { it.load() }
        shot("orderList") { WithTabs(CustomerTab.My, underBar = false) { OrderListScreen({}, vm) } }
    }

    @Test fun orderList_empty() {
        val vm = OrderListViewModel(Orders(list = emptyList()), reorder()).also { it.load() }
        shot("orderList_empty") { WithTabs(CustomerTab.My, underBar = false) { OrderListScreen({}, vm) } }
    }

    @Test fun myPage() = shot("myPage") { WithTabs(CustomerTab.My) { MyPageScreen({}, {}, {}, MyPageViewModel(Members(), Auth(), Products(), cartRepo(emptyList())).also { it.loadMember() }) } }

    /** 시안 customerMyScreen 과 같은 값: 스탬프 1개, 배달 완료 주문. */
    @Test fun myPage_stamp() = shot("myPage_stamp") { MyPageSample(stampCount = 1) }

    /** 새 회원: 스탬프 0개도 "0개"로 보인다. */
    @Test fun myPage_stampZero() = shot("myPage_stampZero") { MyPageSample(stampCount = 0) }

    @Composable
    private fun MyPageSample(stampCount: Int) = WithTabs(CustomerTab.My) {
        MyPageContent(
            MyPageUiState(
                member = MemberDto(1, "test@bigcart.com", "김민지", "010-1234-5678", Role.CUSTOMER, stampCount, nickname = "민지", grade = "WELCOME"),
                recentOrder = OrderSummaryDto(1024, "코스트코 대구점", OrderStatus.COMPLETED, 41_870, "2026-12-08T18:20:00", 3),
                recentOrderTitle = "무항생제 특란 30구 외 2종",
            ),
            null, {}, {}, {}, {},
        )
    }

    @Test fun myPage_stores() = shot("myPage_stores") {
        MyPageContent(MyPageUiState(stores = UiState.Success(FakeData.stores)), MySheet.Stores, {}, {}, {}, {})
    }

    @Test fun myPage_privacy() = shot("myPage_privacy") { MyPageContent(MyPageUiState(), MySheet.Privacy, {}, {}, {}, {}) }

    // ---------- 상세 화면 ----------

    @Test fun productDetail() {
        val vm = ProductDetailViewModel(SavedStateHandle(mapOf("productId" to 1L)), Products(), DetailReviews(), cartRepo(emptyList()))
        shot("productDetail") { ProductDetailScreen({}, vm) }
    }

    /** 쇼퍼가 주문 품목에서 연 상품 상세: 찜·장바구니 담기가 없다. */
    @Test fun productDetail_shopper() {
        val vm = ProductDetailViewModel(SavedStateHandle(mapOf("productId" to 1L, "shopper" to true)), Products(), DetailReviews(), cartRepo(emptyList()))
        shot("productDetail_shopper") { ProductDetailScreen({}, vm) }
    }

    @Test fun cart() = shot("cart") { CartScreen({}, {}, {}, CartViewModel(cartRepo(), Orders(), StoreSelection(), Products())) }
    @Test fun cart_partial() = shot("cart_partial") {
        CartContent(
            CartUiState("코스트코 대구점", sampleCart, setOf(2L), CartSummary(1, 9_490)),
            {}, {}, {}, {}, {}, {}, {}, { _, _ -> },
        )
    }
    @Test fun cart_all() = shot("cart_all") {
        CartScreen({}, {}, {}, CartViewModel(cartRepo().also { it.setSelected(setOf(2L, 3L, 7L)) }, Orders(), StoreSelection(), Products()))
    }
    @Test fun cart_expanded() = shot("cart_expanded") {
        CartContent(
            CartUiState("코스트코 대구점", sampleCart, setOf(2L, 3L, 7L), CartSummary(4, 58_350)),
            {}, {}, {}, {}, {}, {}, {}, { _, _ -> }, initiallyExpanded = true,
        )
    }
    @Test fun cart_overLimit() = shot("cart_overLimit") {
        CartContent(
            CartUiState(
                "코스트코 대구점", sampleCart, setOf(2L, 3L, 7L),
                CartSummary(4, null, error = "한 번에 주문할 수 있는 상품 금액은 1,000만 원까지예요.", orderBlocked = true),
            ),
            {}, {}, {}, {}, {}, {}, {}, { _, _ -> },
        )
    }
    @Test fun cart_quoteFailed() = shot("cart_quoteFailed") {
        CartContent(
            CartUiState("코스트코 대구점", sampleCart, setOf(2L, 3L, 7L), CartSummary(4, null, error = "네트워크 연결을 확인해 주세요.")),
            {}, {}, {}, {}, {}, {}, {}, { _, _ -> },
        )
    }
    @Test fun cart_empty() = shot("cart_empty") { CartScreen({}, {}, {}, CartViewModel(cartRepo(emptyList()), Orders(), StoreSelection(), Products())) }

    @Test fun checkout() = shot("checkout") { CheckoutScreen({}, {}, vm = CheckoutViewModel(cartRepo(), Orders(), StoreSelection(), { null }, Products(), Addresses())) }

    private val savedAddresses = listOf(
        SavedAddress(1, "집", "41585", "대구 북구 검단로 97", "101동 302호", isDefault = true),
        SavedAddress(2, "직장", "41068", "대구 동구 첨단로 53", "12층"),
    )
    @Test fun checkout_addressList() = shot("checkout_addressList") { AddressListContent(savedAddresses, {}, {}, {}) }
    @Test fun checkout_addressEdit() = shot("checkout_addressEdit") { AddressEditContent({}, null) { _, _, _, _ -> } }
    @Test fun checkout_addressList_empty() = shot("checkout_addressList_empty") { AddressListContent(emptyList(), {}, {}, {}) }
    @Test fun checkout_addressList_error() = shot("checkout_addressList_error") {
        AddressListContent(null, {}, {}, {}, error = "네트워크 연결을 확인해 주세요.")
    }

    /** 주문서 시안: 주소를 정해 서버가 배송 가능이라고 답한 상태. */
    @Test fun checkout_filled() = shot("checkout_filled") {
        CheckoutContent(
            CheckoutUiState(
                address = "대구 수성구 · 101동 1203호", requestNote = "공동현관을 지나 집 문 앞에 놓아 주세요.",
                items = checkoutItems, quote = QuoteResponse(34_440, 3_500, 3_500, 41_440), storeDistanceM = 4_800.0,
            ),
            {}, {}, {}, {},
        )
    }

    @Test fun checkout_outOfRange() = shot("checkout_outOfRange") {
        CheckoutContent(
            CheckoutUiState(
                address = "서울 중구 세종대로 110", items = checkoutItems, storeDistanceM = 236_000.0,
                quote = QuoteResponse(
                    34_440, 3_500, 3_500, 41_440,
                    deliveryAvailable = false, deliveryUnavailableReason = "선택한 매장에서 20km 이내만 배송할 수 있어요.",
                ),
            ),
            {}, {}, {}, {},
        )
    }

    private val checkoutItems = listOf(
        CartItemEntity(1, 1, "플레인 베이글 12입", 8_990, 1),
        CartItemEntity(2, 1, "무항생제 특란 30구", 9_490, 1),
        CartItemEntity(3, 1, "그릭요거트 1kg", 7_980, 1),
        CartItemEntity(4, 1, "우유 2.3L×2", 7_980, 1),
    )

    private fun detailVm(o: OrderDetailDto) =
        OrderDetailViewModel(SavedStateHandle(mapOf("orderId" to o.id)), Orders(detail = o), reorder()).also { it.load() }

    @Test fun orderDetail_placed() = shot("orderDetail_placed") { OrderDetailScreen({}, vm = detailVm(ORDER_PLACED)) }
    @Test fun orderDetail_shopping() = shot("orderDetail_shopping") { OrderDetailScreen({}, vm = detailVm(ORDER_SHOPPING)) }
    @Test fun orderDetail_delivering() = shot("orderDetail_delivering") { OrderDetailScreen({}, vm = detailVm(ORDER_DELIVERING)) }
    @Test fun orderDetail_completed() = shot("orderDetail_completed") { OrderDetailScreen({}, vm = detailVm(ORDER_COMPLETED)) }
    @Test fun orderDetail_allSoldOut() = shot("orderDetail_allSoldOut") { OrderDetailScreen({}, vm = detailVm(ORDER_ALL_SOLD_OUT)) }

    @Test fun notifications() = shot("notifications") { NotificationScreen({}, {}, NotificationViewModel(Members())) }
    @Test fun notifications_empty() = shot("notifications_empty") { NotificationScreen({}, {}, NotificationViewModel(Members(emptyList()))) }
    @Test fun wishlist() = shot("wishlist") {
        WishlistContent(
            WishlistUiState(
                listOf(
                    WishItem(1, "무항생제 특란 30구", "계란", 9_490),
                    WishItem(2, "커클랜드 시그니춰 유기농 엑스트라 버진 올리브 오일 2L", "오일", 32_990),
                ),
            ),
            {}, {}, {}, {}, {},
        )
    }

    // ---------- 인증 ----------

    @Test fun login() = shot("login") { LoginScreen({}, {}, vm = LoginViewModel(Auth())) }

    private fun loginShot(name: String, s: LoginUiState) = shot(name) { LoginContent(s, {}, {}, {}, {}, {}, {}, {}, {}) }
    @Test fun login_autoOff() = loginShot("login_autoOff", LoginUiState(email = "bigcart@gmail.com", password = "bigcart1", autoLogin = false))
    @Test fun login_shopper() = loginShot("login_shopper", LoginUiState(role = Role.SHOPPER))
    @Test fun login_roleMismatch() = loginShot(
        "login_roleMismatch",
        LoginUiState(email = "shopper@gmail.com", password = "bigcart1", error = "쇼퍼 계정이에요. 쇼퍼 회원 탭에서 로그인해 주세요."),
    )

    private fun findIdShot(name: String, s: FindIdUiState, shopper: Boolean = false) =
        shot(name) { FindIdContent(s, shopper, {}, {}, {}, {}, {}, {}, {}) }
    @Test fun findId() = findIdShot("findId", FindIdUiState(name = "김빅카", phone = "01012345678"))
    @Test fun findId_result() = findIdShot("findId_result", FindIdUiState(result = FindEmailResponse("bi***@gmail.com", "2026-12-11")))
    @Test fun findId_notFound() = findIdShot("findId_notFound", FindIdUiState(notFound = true), shopper = true)

    private fun findPwShot(name: String, s: FindPasswordUiState, shopper: Boolean = false) = shot(name) { FindPasswordContent(s, shopper, {}) }
    @Test fun findPw_request() = findPwShot("findPw_request", FindPasswordUiState(email = "bigcart@gmail.com", name = "김빅카"))
    @Test fun findPw_code() = findPwShot(
        "findPw_code", FindPasswordUiState(step = FindPasswordStep.Code, email = "bigcart@gmail.com", code = "1234", remainingSeconds = 165),
    )
    @Test fun findPw_codeExpired() = findPwShot(
        "findPw_codeExpired",
        FindPasswordUiState(step = FindPasswordStep.Code, email = "bigcart@gmail.com", code = "123456", remainingSeconds = 0, error = "인증 시간이 지났어요. 인증번호를 다시 받아 주세요."),
    )
    @Test fun findPw_reset() = findPwShot(
        "findPw_reset", FindPasswordUiState(step = FindPasswordStep.Reset, newPassword = "bigcart12", confirmPassword = "bigcart1"), shopper = true,
    )
    @Test fun findPw_done() = findPwShot("findPw_done", FindPasswordUiState(step = FindPasswordStep.Done))
    @Test fun shopperApply() = shot("shopperApply") { ShopperApplyScreen({}) }
    @Test fun signup() = shot("signup") { SignupScreen({}, SignupViewModel(Auth())) }
    @Test fun signup_address() = shot("signup_address") {
        SignupScreen({}, SignupViewModel(Auth()).apply { onAddressSelected(PostcodeResult("41585", "대구 북구 대학로 80")); onAddressDetail("101동 1001호") })
    }
}
