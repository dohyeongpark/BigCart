package com.bigcart.customer.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import com.bigcart.core.designsystem.BottomNavScaffold
import com.bigcart.core.designsystem.CustomerBottomNavigation
import com.bigcart.core.designsystem.CustomerTab
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.network.dto.ProductSearchRule
import com.bigcart.customer.ui.ai.AiShoppingRoute
import com.bigcart.customer.ui.category.CategoryScreen
import com.bigcart.customer.ui.groupbuy.GroupBuyTab
import com.bigcart.customer.ui.home.HomeScreen
import com.bigcart.customer.ui.home.ProductSearchScreen
import com.bigcart.customer.ui.mypage.MyPageScreen

/**
 * 고객 메인: 하단 탭 5개(홈/상품 둘러보기/AI 장보기/소분 구매/마이). 상세 화면들은 NavHost 로 위에 쌓인다.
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
    /** 마이 "내 정보 수정". */
    onProfileEdit: () -> Unit = {},
    /** 소분 구매 수량 선택 → 장바구니 "소액 구매" 탭. */
    onSmallCart: () -> Unit = onCart,
    /** 접수된 소분 구매 방 → 배달 과정. */
    onSplitOrder: (Long) -> Unit = {},
    /** 다른 화면이 요청한 탭(예: 장바구니의 "소분 구매 둘러보기"). 열고 나면 [onTabConsumed] 로 지운다. */
    requestedTab: CustomerTab? = null,
    onTabConsumed: () -> Unit = {},
    /** 장바구니 "수량 변경": 소분 구매 탭에서 이 방의 수량 선택을 연다. */
    requestedSplitRoom: Long? = null,
    onSplitRoomConsumed: () -> Unit = {},
    /** 소액 주문서에서 결제한 방: 소분 구매 탭에서 참여 완료를 연다. */
    joinedSplitRoom: Long? = null,
    onJoinedConsumed: () -> Unit = {},
) {
    var tab by rememberSaveable { mutableStateOf(CustomerTab.Home) }
    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            tab = requestedTab
            onTabConsumed()
        }
    }
    LaunchedEffect(requestedSplitRoom, joinedSplitRoom) { if (requestedSplitRoom != null || joinedSplitRoom != null) tab = CustomerTab.GroupBuy }
    BackHandler(enabled = tab != CustomerTab.Home) { tab = CustomerTab.Home }
    var category by rememberSaveable { mutableStateOf(ProductVisual.categories.first().first) }
    var homeSearch by rememberSaveable { mutableStateOf(false) }
    // 카테고리 탭의 검색어(홈 검색에서 넘어온 값 포함). X 로 지우면 여기서 지워져 탭을 옮겼다 와도 비어 있다.
    var searchQuery by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(tab) { if (tab != CustomerTab.Home) homeSearch = false }
    // 하단 탭의 "소분 구매"를 직접 누르면 보던 안쪽 화면 대신 방 목록부터 연다. 장바구니 [수량 변경] 처럼 코드로 여는 길은 해당하지 않는다.
    var groupBuyListRequested by remember { mutableStateOf(false) }
    val tabStates = rememberSaveableStateHolder()
    var bottomNavHeight by remember { mutableIntStateOf(0) }

    // 홈·상품 둘러보기·소분 구매·마이는 목록이 떠 있는 탭 바 밑으로 지나간다. 아래에 입력창·고정 버튼이 있는 화면은 탭 바 위에서 끝낸다.
    val underBar = (tab == CustomerTab.Home && !homeSearch) || tab == CustomerTab.Category || tab == CustomerTab.GroupBuy || tab == CustomerTab.My
    BottomNavScaffold(
        modifier = Modifier.fillMaxSize(),
        contentUnderBar = underBar,
        bottomBar = {
            Box(Modifier.onSizeChanged { bottomNavHeight = it.height }) {
                CustomerBottomNavigation(selected = tab, onSelect = {
                    if (it == CustomerTab.GroupBuy) groupBuyListRequested = true
                    tab = it
                })
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            when (tab) {
                CustomerTab.Home -> if (homeSearch) {
                    // 시안 12-21 "07 홈 검색": 하단 탭은 그대로 두고 홈 탭 안에서 검색 화면을 연다.
                    ProductSearchScreen(
                        onBack = { homeSearch = false },
                        onSearch = { q -> searchQuery = q; category = ""; homeSearch = false; tab = CustomerTab.Category },
                    )
                } else {
                    HomeScreen(
                        onProduct = onProduct,
                        onCategory = { category = it; searchQuery = ""; tab = CustomerTab.Category },
                        onAiShopping = { tab = CustomerTab.AiShopping },
                        onNotifications = onNotifications,
                        onCart = onCart,
                        onOpenSearch = { homeSearch = true },
                    )
                }
                // 검색 결과(HomeSearchResult)는 카테고리 탭에서 그 검색어로 보여 주고, 뒤로 가기는 홈으로.
                // 다른 탭에 다녀와도 보던 카테고리와 스크롤 위치가 그대로 남는다.
                CustomerTab.Category -> tabStates.SaveableStateProvider(CustomerTab.Category.name) {
                    CategoryScreen(
                        initialCategory = category, onProduct = onProduct, onCart = onCart,
                        query = searchQuery, onQueryChange = { searchQuery = ProductSearchRule.clean(it) },
                        onCategoryChange = { category = it },
                    )
                }
                // 키보드 높이는 화면 맨 아래부터 잰 값이라, 이미 하단 탭이 차지한 높이만큼 빼야 키보드 위에 빈 공간이 생기지 않는다.
                CustomerTab.AiShopping -> Box(Modifier.consumeWindowInsets(WindowInsets(bottom = bottomNavHeight))) {
                    AiShoppingRoute(onBack = null, onGoCart = onCart)
                }
                // 시스템 내비게이션 바 여백은 하단 탭이 이미 넣었다. 여기서 빼지 않으면 방 상세 버튼 아래에 한 번 더 들어간다.
                CustomerTab.GroupBuy -> Box(Modifier.consumeWindowInsets(WindowInsets.navigationBars)) {
                    GroupBuyTab(
                        onSmallCart = onSmallCart,
                        onCart = onCart,
                        onSplitOrder = onSplitOrder,
                        onExit = { tab = CustomerTab.Home },
                        requestedRoomId = requestedSplitRoom,
                        onRoomConsumed = onSplitRoomConsumed,
                        joinedRoomId = joinedSplitRoom,
                        onJoinedConsumed = onJoinedConsumed,
                        listRequested = groupBuyListRequested,
                        onListConsumed = { groupBuyListRequested = false },
                    )
                }
                CustomerTab.My -> MyPageScreen(
                    onLoggedOut = onLoggedOut,
                    onNotifications = onNotifications,
                    onOrders = onOrders,
                    onNickname = onNickname,
                    onCart = onCart,
                    onWishlist = onWishlist,
                    onOrder = onOrder,
                    onProfileEdit = onProfileEdit,
                )
            }
        }
    }
}
