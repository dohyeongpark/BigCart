package com.bigcart.shopper.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.bigcart.core.navigation.Route
import com.bigcart.shopper.ui.main.ShopperMainScreen
import com.bigcart.shopper.ui.membership.MembershipVerifyScreen
import com.bigcart.shopper.ui.order.ShopperOrderScreen
import com.bigcart.shopper.ui.pending.ShopperPendingScreen
import com.bigcart.shopper.ui.receipt.ReceiptScreen

/**
 * 쇼퍼 화면 그래프. app 의 NavHost 에서 호출한다.
 * 버튼 동작(수락·도착·담음/품절·영수증·배송)은 각 화면의 ViewModel 이 서버 API 로 처리하고, 여기서는 화면 이동만 잇는다.
 */
fun NavGraphBuilder.shopperGraph(navController: NavController, onLogout: () -> Unit) {
    val back: () -> Unit = { navController.popBackStack() }

    composable<Route.ShopperPending> {
        ShopperPendingScreen(
            onLogout = onLogout,
            onVerifyMembership = { navController.navigate(Route.ShopperMembership) },
            // 서버 회원권 상태가 APPROVED(관리자 승인)일 때만 쇼퍼 홈으로 간다.
            onApproved = {
                navController.navigate(Route.ShopperHome) {
                    popUpTo<Route.ShopperPending> { inclusive = true }
                    launchSingleTop = true
                }
            },
        )
    }
    composable<Route.ShopperMembership> { MembershipVerifyScreen(onBack = back) }
    composable<Route.ShopperHome> {
        // 하단 탭 4개(오늘 주문·피킹·배달·마이). 주문 상세·영수증은 이 위에 쌓인다.
        ShopperMainScreen(onOrder = { navController.navigate(Route.ShopperOrder(it)) }, onLogout = onLogout)
    }
    composable<Route.ShopperOrder> {
        ShopperOrderScreen(
            onBack = back,
            onOpenReceipt = { navController.navigate(Route.ShopperReceipt(it)) },
        )
    }
    composable<Route.ShopperReceipt> {
        // 배송 출발까지 마치면 주문 화면으로 돌아간다(주문 화면은 재진입 시 서버에서 다시 불러온다).
        ReceiptScreen(onBack = back, onDeparted = back)
    }
}
