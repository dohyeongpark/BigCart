package com.bigcart.customer.navigation

import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.bigcart.core.designsystem.CustomerTab
import com.bigcart.core.navigation.Route
import com.bigcart.customer.ui.ai.AiShoppingRoute
import com.bigcart.customer.ui.cart.CartScreen
import com.bigcart.customer.ui.main.CustomerMainScreen
import com.bigcart.customer.ui.mypage.MyPageScreen
import com.bigcart.customer.ui.mypage.NicknameEditScreen
import com.bigcart.customer.ui.notification.NotificationScreen
import com.bigcart.customer.ui.order.CheckoutScreen
import com.bigcart.customer.ui.order.DeliveryCompletedScreen
import com.bigcart.customer.ui.order.OrderDetailScreen
import com.bigcart.customer.ui.order.OrderListScreen
import com.bigcart.customer.ui.product.ProductDetailScreen
import com.bigcart.customer.ui.review.ReviewEditScreen

/**
 * 고객 화면 그래프. app 의 NavHost 에서 호출한다.
 * CustomerHome = 하단 탭 5개를 가진 메인. 상세 화면은 그 위에 쌓인다.
 */
/** CustomerHome 백스택 항목의 savedStateHandle 키: 열어 줄 하단 탭 이름(CustomerTab.name). */
private const val REQUESTED_TAB = "requestedTab"

fun NavGraphBuilder.customerGraph(navController: NavController, onLoggedOut: () -> Unit) {
    val back: () -> Unit = { navController.popBackStack() }
    val toOrder: (Long) -> Unit = { navController.navigate(Route.OrderDetail(it)) }
    val toNickname: () -> Unit = { navController.navigate(Route.NicknameEdit) { launchSingleTop = true } }
    val toCart: () -> Unit = { navController.navigate(Route.Cart) { launchSingleTop = true } }

    composable<Route.CustomerHome> { entry ->
        // 다른 화면에서 "주문내역 탭으로" 같은 요청을 남기면(savedStateHandle) 그 탭을 연다.
        val requestedTab by entry.savedStateHandle.getStateFlow<String?>(REQUESTED_TAB, null).collectAsStateWithLifecycle()
        CustomerMainScreen(
            requestedTab = requestedTab?.let { runCatching { CustomerTab.valueOf(it) }.getOrNull() },
            onTabConsumed = { entry.savedStateHandle[REQUESTED_TAB] = null },
            onProduct = { navController.navigate(Route.ProductDetail(it)) },
            onCart = toCart,
            onOrder = toOrder,
            onNotifications = { navController.navigate(Route.Notifications) },
            onLoggedOut = onLoggedOut,
            onNickname = toNickname,
        )
    }
    composable<Route.ProductDetail> { ProductDetailScreen(onBack = back) }
    composable<Route.Cart> {
        CartScreen(
            onBack = back,
            onCheckout = { navController.navigate(Route.Checkout) },
            onShop = { navController.popBackStack(Route.CustomerHome, inclusive = false) },
        )
    }
    composable<Route.Checkout> {
        CheckoutScreen(onBack = back, onOrderPlaced = { id ->
            navController.navigate(Route.OrderDetail(id)) { popUpTo(Route.CustomerHome) }
        })
    }
    composable<Route.OrderDetail> {
        OrderDetailScreen(
            onBack = back,
            onNotifications = { navController.navigate(Route.Notifications) { launchSingleTop = true } },
            onCart = toCart,
            onReview = { navController.navigate(it) { launchSingleTop = true } },
            onDeliveryCompleted = { navController.navigate(Route.DeliveryCompleted(it)) { launchSingleTop = true } },
            onOrderList = {
                // 메인으로 돌아가 주문내역 탭을 연다.
                runCatching { navController.getBackStackEntry(Route.CustomerHome).savedStateHandle[REQUESTED_TAB] = CustomerTab.Orders.name }
                navController.popBackStack(Route.CustomerHome, inclusive = false)
            },
        )
    }
    composable<Route.DeliveryCompleted> {
        DeliveryCompletedScreen(onBack = back, onReview = { navController.navigate(it) { launchSingleTop = true } })
    }
    composable<Route.ReviewEdit> { ReviewEditScreen(onBack = back) }
    composable<Route.NicknameEdit> { NicknameEditScreen(onBack = back) }
    composable<Route.Notifications> { NotificationScreen(onBack = back, onOrder = toOrder) }

    // 탭 밖에서 직접 열 때(예: 푸시 알림 딥링크)용 단독 경로.
    composable<Route.OrderList> { OrderListScreen(onOrder = toOrder, onCart = toCart) }
    composable<Route.MyPage> {
        MyPageScreen(onLoggedOut = onLoggedOut, onNotifications = { navController.navigate(Route.Notifications) }, onOrders = { navController.navigate(Route.OrderList) }, onNickname = toNickname, onCart = toCart)
    }
    composable<Route.AiShopping> { AiShoppingRoute(onBack = back, onGoCart = toCart) }
}
