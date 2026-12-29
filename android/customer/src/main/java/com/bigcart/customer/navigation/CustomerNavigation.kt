package com.bigcart.customer.navigation

import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.bigcart.core.designsystem.CustomerTab
import com.bigcart.core.navigation.Route
import com.bigcart.customer.ui.ai.AiShoppingRoute
import com.bigcart.customer.ui.cart.CartScreen
import com.bigcart.customer.ui.order.ReorderReviewScreen
import com.bigcart.customer.ui.groupbuy.CartPurchaseTab
import com.bigcart.customer.ui.groupbuy.SmallCheckoutScreen
import com.bigcart.customer.ui.groupbuy.SplitOrderScreen
import com.bigcart.customer.ui.main.CustomerMainScreen
import com.bigcart.customer.ui.mypage.MyPageScreen
import com.bigcart.customer.ui.mypage.NicknameEditScreen
import com.bigcart.customer.ui.mypage.ProfileEditScreen
import com.bigcart.customer.ui.mypage.WithdrawScreen
import com.bigcart.customer.ui.notification.CUSTOMER_EMPTY_MESSAGE
import com.bigcart.customer.ui.notification.NotificationScreen
import com.bigcart.customer.ui.order.CheckoutScreen
import com.bigcart.customer.ui.order.DeliveryCompletedScreen
import com.bigcart.customer.ui.order.OrderDetailScreen
import com.bigcart.customer.ui.order.OrderListScreen
import com.bigcart.customer.ui.product.ProductDetailScreen
import com.bigcart.customer.ui.review.ReviewEditScreen
import com.bigcart.customer.ui.wishlist.WishlistScreen

/**
 * 고객 화면 그래프. app 의 NavHost 에서 호출한다.
 * CustomerHome = 하단 탭 5개를 가진 메인. 상세 화면은 그 위에 쌓인다.
 */
/** CustomerHome 백스택 항목의 savedStateHandle 키: 열어 줄 하단 탭 이름(CustomerTab.name). */
private const val REQUESTED_TAB = "requestedTab"

/**
 * @param onWithdrawn 회원 탈퇴가 끝났을 때(세션은 이미 지워져 있다). 쇼퍼도 이 그래프의 탈퇴 화면을 쓰므로
 *   쇼퍼 쪽 정리가 필요한 app 이 따로 넘긴다. 넘기지 않으면 로그아웃했을 때와 같다.
 */
fun NavGraphBuilder.customerGraph(navController: NavController, onLoggedOut: () -> Unit, onWithdrawn: () -> Unit = onLoggedOut) {
    val back: () -> Unit = { navController.popBackStack() }
    val toOrder: (Long) -> Unit = { navController.navigate(Route.OrderDetail(it)) }
    val toSplitOrder: (Long) -> Unit = { navController.navigate(GroupBuyRoute.SplitOrder(it)) { launchSingleTop = true } }
    val toNickname: () -> Unit = { navController.navigate(Route.NicknameEdit) { launchSingleTop = true } }
    val toProfileEdit: () -> Unit = { navController.navigate(Route.ProfileEdit) { launchSingleTop = true } }
    val toCart: () -> Unit = { navController.navigate(Route.Cart) { launchSingleTop = true } }
    val toOrderList: () -> Unit = { navController.navigate(Route.OrderList) { launchSingleTop = true } }
    /** 메인(하단 탭)으로 돌아가 [tab] 을 연다. */
    val toMainTab: (CustomerTab) -> Unit = { tab ->
        runCatching { navController.getBackStackEntry(Route.CustomerHome).savedStateHandle[REQUESTED_TAB] = tab.name }
        navController.popBackStack(Route.CustomerHome, inclusive = false)
    }

    composable<Route.CustomerHome> { entry ->
        // 다른 화면에서 "주문내역 탭으로" 같은 요청을 남기면(savedStateHandle) 그 탭을 연다.
        val requestedTab by entry.savedStateHandle.getStateFlow<String?>(REQUESTED_TAB, null).collectAsStateWithLifecycle()
        val requestedSplitRoom by entry.savedStateHandle.getStateFlow<Long?>(REQUESTED_SPLIT_ROOM, null).collectAsStateWithLifecycle()
        val joinedSplitRoom by entry.savedStateHandle.getStateFlow<Long?>(JOINED_SPLIT_ROOM, null).collectAsStateWithLifecycle()
        CustomerMainScreen(
            requestedTab = requestedTab?.let { runCatching { CustomerTab.valueOf(it) }.getOrNull() },
            onTabConsumed = { entry.savedStateHandle[REQUESTED_TAB] = null },
            requestedSplitRoom = requestedSplitRoom,
            onSplitRoomConsumed = { entry.savedStateHandle[REQUESTED_SPLIT_ROOM] = null },
            joinedSplitRoom = joinedSplitRoom,
            onJoinedConsumed = { entry.savedStateHandle[JOINED_SPLIT_ROOM] = null },
            onProduct = { navController.navigate(Route.ProductDetail(it)) },
            onCart = toCart,
            onOrders = toOrderList,
            onWishlist = { navController.navigate(MyRoute.Wishlist) { launchSingleTop = true } },
            onSmallCart = { navController.navigate(GroupBuyRoute.SmallCart) { launchSingleTop = true } },
            onOrder = toOrder,
            onSplitOrder = toSplitOrder,
            onNotifications = { navController.navigate(Route.Notifications()) },
            onLoggedOut = onLoggedOut,
            onNickname = toNickname,
            onProfileEdit = toProfileEdit,
        )
    }
    /** 장바구니 소액 구매 [수량 변경]: 메인으로 돌아가 소분 구매 탭에서 그 방의 수량 선택을 연다. */
    val toSplitQuantity: (Long) -> Unit = { roomId ->
        runCatching { navController.getBackStackEntry(Route.CustomerHome).savedStateHandle[REQUESTED_SPLIT_ROOM] = roomId }
        navController.popBackStack(Route.CustomerHome, inclusive = false)
    }
    val toSmallCheckout: () -> Unit = { navController.navigate(GroupBuyRoute.SmallCheckout) { launchSingleTop = true } }

    composable<Route.ProductDetail> { ProductDetailScreen(onBack = back) }
    composable<Route.Cart> {
        CartScreen(
            onBack = back,
            onCheckout = { navController.navigate(Route.Checkout) },
            onShop = { navController.popBackStack(Route.CustomerHome, inclusive = false) },
            onChangeSmallQuantity = toSplitQuantity,
            onSmallOrder = toSmallCheckout,
            onBrowseGroupBuy = { toMainTab(CustomerTab.GroupBuy) },
        )
    }
    composable<Route.Checkout> {
        CheckoutScreen(
            onBack = back,
            onOrderPlaced = { id -> navController.navigate(Route.OrderDetail(id)) { popUpTo(Route.CustomerHome) } },
            // 주문 접수 화면의 뒤로 가기: 비워진 장바구니로 돌아가지 않고 메인으로.
            onDone = { navController.popBackStack(Route.CustomerHome, inclusive = false) },
        )
    }
    composable<Route.OrderDetail> {
        OrderDetailScreen(
            onBack = back,
            onNotifications = { navController.navigate(Route.Notifications()) { launchSingleTop = true } },
            onCart = toCart,
            onReview = { navController.navigate(it) { launchSingleTop = true } },
            onDeliveryCompleted = { navController.navigate(Route.DeliveryCompleted(it)) { launchSingleTop = true } },
            onOrderList = {
                // 피그마 12-21: 주문내역 탭이 소분 구매로 바뀌어, 주문내역 화면을 메인 위에 연다.
                navController.navigate(Route.OrderList) { popUpTo(Route.CustomerHome) }
            },
        )
    }
    composable<Route.DeliveryCompleted> {
        DeliveryCompletedScreen(onBack = back, onReview = { navController.navigate(it) { launchSingleTop = true } })
    }
    composable<Route.ReviewEdit> { ReviewEditScreen(onBack = back) }
    composable<Route.NicknameEdit> { NicknameEditScreen(onBack = back) }
    // 내 정보 수정·회원 탈퇴는 쇼퍼도 같은 화면을 쓴다(쇼퍼 마이 탭이 경로만으로 연다).
    composable<Route.ProfileEdit> {
        ProfileEditScreen(onBack = back, onWithdraw = { navController.navigate(Route.Withdraw) { launchSingleTop = true } })
    }
    composable<Route.Withdraw> { WithdrawScreen(onBack = back, onWithdrawn = onWithdrawn) }
    composable<Route.Notifications> { entry ->
        // 쇼퍼도 같은 알림함을 쓴다. 주문 알림을 누르면 로그인한 역할의 주문 화면으로 보낸다.
        val shopper = entry.toRoute<Route.Notifications>().shopper
        NotificationScreen(
            onBack = back,
            onOrder = { if (shopper) navController.navigate(Route.ShopperOrder(it)) else toOrder(it) },
            onSplitOrder = toSplitOrder,
            emptyMessage = if (shopper) "새 주문은 새 배송 탭에서 확인해 주세요" else CUSTOMER_EMPTY_MESSAGE,
        )
    }

    // 탭 밖에서 직접 열 때(예: 푸시 알림 딥링크)용 단독 경로.
    composable<Route.OrderList> {
        OrderListScreen(onOrder = toOrder, onCart = toCart, onReorder = { navController.navigate(MyRoute.ReorderReview(it)) })
    }
    // 12번 customerReorderReviewScreen → [장바구니에 N개 담기] → 장바구니(확인 화면은 백스택에서 뺀다).
    composable<MyRoute.ReorderReview> {
        ReorderReviewScreen(
            onBack = back,
            onCart = { navController.navigate(Route.Cart) { popUpTo<MyRoute.ReorderReview> { inclusive = true }; launchSingleTop = true } },
        )
    }
    composable<Route.MyPage> {
        MyPageScreen(onLoggedOut = onLoggedOut, onNotifications = { navController.navigate(Route.Notifications()) }, onOrders = { navController.navigate(Route.OrderList) }, onNickname = toNickname, onCart = toCart, onProfileEdit = toProfileEdit)
    }
    composable<Route.AiShopping> { AiShoppingRoute(onBack = back, onGoCart = toCart) }

    // ---- 찜 내역 (피그마 2026-12-21 05_찜_내역) ----
    composable<MyRoute.Wishlist> {
        WishlistScreen(
            onBack = back,
            onProduct = { navController.navigate(Route.ProductDetail(it)) },
            // 시안 WishlistBrowse: "상품 둘러보기" → 카테고리.
            onBrowse = { toMainTab(CustomerTab.Category) },
        )
    }

    // ---- 소분 구매 · 소액 구매 (피그마 2026-12-21 11_소분_구매와_장바구니) ----
    composable<GroupBuyRoute.SmallCart> {
        // 수량 선택의 [소액 구매에 담기] 뒤: 장바구니를 "소액 구매" 탭으로 연다.
        CartScreen(
            onBack = back,
            onCheckout = { navController.navigate(Route.Checkout) },
            onShop = { navController.popBackStack(Route.CustomerHome, inclusive = false) },
            initialTab = CartPurchaseTab.Small,
            onChangeSmallQuantity = toSplitQuantity,
            onSmallOrder = toSmallCheckout,
            onBrowseGroupBuy = { toMainTab(CustomerTab.GroupBuy) },
        )
    }
    composable<GroupBuyRoute.SplitOrder> { SplitOrderScreen(onBack = back, onReview = { navController.navigate(it) { launchSingleTop = true } }) }
    composable<GroupBuyRoute.SmallCheckout> {
        SmallCheckoutScreen(
            onBack = back,
            // 수량 선택을 열면 모집이 끝난 방이라 바로 방 상세로 바뀐다.
            onClosed = toSplitQuantity,
            // 결제 뒤 주문서·장바구니는 백스택에서 뺀다(뒤로 가기로 다시 결제하지 않게).
            onPlaced = { roomId ->
                runCatching { navController.getBackStackEntry(Route.CustomerHome).savedStateHandle[JOINED_SPLIT_ROOM] = roomId }
                navController.popBackStack(Route.CustomerHome, inclusive = false)
            },
        )
    }
}
