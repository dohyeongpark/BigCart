package com.bigcart.customer.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.bigcart.core.designsystem.CustomerBottomNavigation
import com.bigcart.core.designsystem.CustomerTab
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.customer.ui.ai.AiShoppingRoute
import com.bigcart.customer.ui.category.CategoryScreen
import com.bigcart.customer.ui.home.HomeScreen
import com.bigcart.customer.ui.mypage.MyPageScreen
import com.bigcart.customer.ui.order.OrderListScreen

/**
 * 고객 메인: 하단 탭 5개(홈/카테고리/AI 장보기/주문내역/마이). 상세 화면들은 NavHost 로 위에 쌓인다.
 * 뒤로가기: 홈이 아닌 탭에서는 홈 탭으로 돌아가고, 홈 탭에서는 처리하지 않아 시스템이 앱을 닫는다
 * (로그인 후 CustomerHome 이 백스택의 맨 아래라서).
 */
@Composable
fun CustomerMainScreen(
    onProduct: (Long) -> Unit,
    onCart: () -> Unit,
    onOrder: (Long) -> Unit,
    onNotifications: () -> Unit,
    onLoggedOut: () -> Unit,
    onNickname: () -> Unit,
    /** 다른 화면이 요청한 탭(예: 취소된 주문의 "주문내역 보기"). 열고 나면 [onTabConsumed] 로 지운다. */
    requestedTab: CustomerTab? = null,
    onTabConsumed: () -> Unit = {},
) {
    var tab by rememberSaveable { mutableStateOf(CustomerTab.Home) }
    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            tab = requestedTab
            onTabConsumed()
        }
    }
    BackHandler(enabled = tab != CustomerTab.Home) { tab = CustomerTab.Home }
    var category by rememberSaveable { mutableStateOf(ProductVisual.categories.first().first) }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (tab) {
                CustomerTab.Home -> HomeScreen(
                    onProduct = onProduct,
                    onCategory = { category = it; tab = CustomerTab.Category },
                    onAiShopping = { tab = CustomerTab.AiShopping },
                    onNotifications = onNotifications,
                    onCart = onCart,
                )
                CustomerTab.Category -> CategoryScreen(initialCategory = category, onProduct = onProduct, onCart = onCart)
                CustomerTab.AiShopping -> AiShoppingRoute(onBack = null, onGoCart = onCart)
                CustomerTab.Orders -> OrderListScreen(onOrder = onOrder, onCart = onCart)
                CustomerTab.My -> MyPageScreen(
                    onLoggedOut = onLoggedOut,
                    onNotifications = onNotifications,
                    onOrders = { tab = CustomerTab.Orders },
                    onNickname = onNickname,
                    onCart = onCart,
                )
            }
        }
        CustomerBottomNavigation(selected = tab, onSelect = { tab = it })
    }
}
