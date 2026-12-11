package com.bigcart.customer.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.bigcart.core.navigation.Route
import com.bigcart.customer.ui.ai.AiShoppingRoute
import com.bigcart.customer.ui.cart.CartScreen
import com.bigcart.customer.ui.main.CustomerMainScreen
import com.bigcart.customer.ui.mypage.MyPageScreen
import com.bigcart.customer.ui.notification.NotificationScreen
import com.bigcart.customer.ui.order.CheckoutScreen
import com.bigcart.customer.ui.order.OrderDetailScreen
import com.bigcart.customer.ui.order.OrderListScreen
import com.bigcart.customer.ui.product.ProductDetailScreen

/**
 * 고객 화면 그래프. app 의 NavHost 에서 호출한다.
 * CustomerHome = 하단 탭 5개를 가진 메인. 상세 화면은 그 위에 쌓인다.
 */
fun NavGraphBuilder.customerGraph(navController: NavController, onLoggedOut: () -> Unit) {
    val back: () -> Unit = { navController.popBackStack() }
    val toOrder: (Long) -> Unit = { navController.navigate(Route.OrderDetail(it)) }
    val toCart: () -> Unit = { navController.navigate(Route.Cart) { launchSingleTop = true } }

    composable<Route.CustomerHome> {
        CustomerMainScreen(
            onProduct = { navController.navigate(Route.ProductDetail(it)) },
            onCart = toCart,
            onOrder = toOrder,
            onNotifications = { navController.navigate(Route.Notifications) },
            onLoggedOut = onLoggedOut,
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
    composable<Route.OrderDetail> { OrderDetailScreen(onBack = back) }
    composable<Route.Notifications> { NotificationScreen(onBack = back, onOrder = toOrder) }

    // 탭 밖에서 직접 열 때(예: 푸시 알림 딥링크)용 단독 경로.
    composable<Route.OrderList> { OrderListScreen(onOrder = toOrder) }
    composable<Route.MyPage> {
        MyPageScreen(onLoggedOut = onLoggedOut, onNotifications = { navController.navigate(Route.Notifications) }, onOrders = { navController.navigate(Route.OrderList) })
    }
    composable<Route.AiShopping> { AiShoppingRoute(onBack = back, onGoCart = toCart) }
}
