package com.bigcart.shopper.navigation

import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.bigcart.core.designsystem.ShopperTab
import com.bigcart.core.navigation.Route
import com.bigcart.shopper.ui.completed.CompletedDeliveriesScreen
import com.bigcart.shopper.ui.main.ShopperMainScreen
import com.bigcart.shopper.ui.membership.MembershipVerifyScreen
import com.bigcart.shopper.ui.order.ShopperOrderScreen
import com.bigcart.shopper.ui.pending.ShopperPendingScreen
import com.bigcart.shopper.ui.receipt.ReceiptScreen
import com.bigcart.shopper.ui.settlement.SettlementScreen

/**
 * 쇼퍼 화면 그래프. app 의 NavHost 에서 호출한다.
 * 버튼 동작(수락·도착·담음/품절·영수증·배송)은 각 화면의 ViewModel 이 서버 API 로 처리하고, 여기서는 화면 이동만 잇는다.
 */
/** 쇼퍼 홈에 열어 달라고 할 탭(ShopperTab 이름). */
const val REQUESTED_SHOPPER_TAB = "requestedShopperTab"

fun NavGraphBuilder.shopperGraph(navController: NavController, onLogout: () -> Unit) {
    val back: () -> Unit = { navController.popBackStack() }
    // 위에 쌓인 화면에서 쇼퍼 홈의 탭으로 돌아간다.
    val openTab: (ShopperTab) -> Unit = { tab ->
        runCatching { navController.getBackStackEntry(Route.ShopperHome).savedStateHandle[REQUESTED_SHOPPER_TAB] = tab.name }
        navController.popBackStack(Route.ShopperHome, inclusive = false)
    }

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
    composable<Route.ShopperHome> { entry ->
        // 하단 탭 4개(오늘 주문·새 배송·배달·마이). 주문 상세·영수증은 이 위에 쌓인다.
        val requested by entry.savedStateHandle.getStateFlow<String?>(REQUESTED_SHOPPER_TAB, null).collectAsStateWithLifecycle()
        ShopperMainScreen(
            onOrder = { navController.navigate(Route.ShopperOrder(it)) },
            onLogout = onLogout,
            onNotifications = { navController.navigate(Route.Notifications(shopper = true)) { launchSingleTop = true } },
            // 내 정보 수정·회원 탈퇴 화면은 고객 그래프(customerGraph)에 있고 같은 NavHost 라 경로만으로 연다.
            onProfileEdit = { navController.navigate(Route.ProfileEdit) { launchSingleTop = true } },
            onSettlement = { navController.navigate(Route.ShopperSettlement) { launchSingleTop = true } },
            onCompleted = { navController.navigate(Route.ShopperCompletedDeliveries) { launchSingleTop = true } },
            // 만료 전 갱신, 취소 예정에 다시 제출. 내고 돌아오면 마이 탭이 상태를 다시 읽는다.
            onMembership = { navController.navigate(Route.ShopperMembership) { launchSingleTop = true } },
            requestedTab = requested?.let { runCatching { ShopperTab.valueOf(it) }.getOrNull() },
            onTabConsumed = { entry.savedStateHandle[REQUESTED_SHOPPER_TAB] = null },
        )
    }
    composable<Route.ShopperSettlement> {
        SettlementScreen(
            onBack = back,
            onOrder = { navController.navigate(Route.ShopperOrder(it)) { launchSingleTop = true } },
            onNotifications = { navController.navigate(Route.Notifications(shopper = true)) { launchSingleTop = true } },
            onTab = openTab,
        )
    }
    composable<Route.ShopperCompletedDeliveries> {
        CompletedDeliveriesScreen(onBack = back, onOrder = { navController.navigate(Route.ShopperOrder(it)) { launchSingleTop = true } })
    }
    composable<Route.ShopperOrder> {
        ShopperOrderScreen(
            onBack = back,
            onOpenReceipt = { navController.navigate(Route.ShopperReceipt(it)) },
            // 상품 상세 화면은 고객 그래프(customerGraph)에 있고 같은 NavHost 라 경로만으로 연다.
            onProduct = { navController.navigate(Route.ProductDetail(it, shopper = true)) { launchSingleTop = true } },
        )
    }
    composable<Route.ShopperReceipt> {
        // 배송 출발까지 마치면 주문 화면으로 돌아간다(주문 화면은 재진입 시 서버에서 다시 불러온다).
        ReceiptScreen(
            onBack = back,
            onDeparted = back,
            onDeliveryReady = { openTab(ShopperTab.Delivery) },
        )
    }
}
