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
import com.bigcart.customer.ui.groupbuy.GroupBuyTab
import com.bigcart.customer.ui.home.HomeScreen
import com.bigcart.customer.ui.mypage.MyPageScreen

/**
 * 고객 메인: 하단 탭 5개(홈/카테고리/AI 장보기/소분 구매/마이). 상세 화면들은 NavHost 로 위에 쌓인다.
 * 피그마 2026-12-21 PersistentBottomNavigation: "주문내역" 탭 자리를 "소분 구매"가 대신하고, 주문내역은 마이 탭에서 연다.
 * 뒤로가기: 홈이 아닌 탭에서는 홈 탭으로 돌아가고, 홈 탭에서는 처리하지 않아 시스템이 앱을 닫는다
 * (로그인 후 CustomerHome 이 백스택의 맨 아래라서).
 */
@Composable
fun CustomerMainScreen(
    onProduct: (Long) -> Unit,
    onCart: () -> Unit,
    onOrder: (Long) -> Unit,
    onOrders: () -> Unit,
    onNotifications: () -> Unit,
    onLoggedOut: () -> Unit,
    onNickname: () -> Unit,
    /** 마이 "찜 내역". */
    onWishlist: () -> Unit = {},
    /** 소분 구매 수량 선택 → 장바구니 "소액 구매" 탭. */
    onSmallCart: () -> Unit = onCart,
    /** 다른 화면이 요청한 탭(예: 소액 주문 완료의 "소분 구매 돌아가기"). 열고 나면 [onTabConsumed] 로 지운다. */
    requestedTab: CustomerTab? = null,
    onTabConsumed: () -> Unit = {},
    /** 장바구니 "수량 변경": 소분 구매 탭에서 이 방의 수량 선택을 연다. */
    requestedSplitRoom: Long? = null,
    onSplitRoomConsumed: () -> Unit = {},
) {
    var tab by rememberSaveable { mutableStateOf(CustomerTab.Home) }
    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            tab = requestedTab
            onTabConsumed()
        }
    }
    LaunchedEffect(requestedSplitRoom) { if (requestedSplitRoom != null) tab = CustomerTab.GroupBuy }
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
                CustomerTab.GroupBuy -> GroupBuyTab(
                    onSmallCart = onSmallCart,
                    onExit = { tab = CustomerTab.Home },
                    requestedRoomId = requestedSplitRoom,
                    onRoomConsumed = onSplitRoomConsumed,
                )
                CustomerTab.My -> MyPageScreen(
                    onLoggedOut = onLoggedOut,
                    onNotifications = onNotifications,
                    onOrders = onOrders,
                    onNickname = onNickname,
                    onCart = onCart,
                    onWishlist = onWishlist,
                    onOrder = onOrder,
                )
            }
        }
        CustomerBottomNavigation(selected = tab, onSelect = { tab = it })
    }
}
