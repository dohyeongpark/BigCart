package com.bigcart.app.navigation

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.compose.ui.platform.LocalContext
import com.bigcart.app.SplashGate
import com.bigcart.shopper.device.StoreGeofence
import androidx.navigation.toRoute
import com.bigcart.core.datastore.TokenStore
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.navigation.Route
import com.bigcart.core.network.dto.Role
import com.bigcart.customer.data.repository.AuthRepository
import com.bigcart.customer.navigation.GroupBuyRoute
import com.bigcart.customer.navigation.customerGraph
import com.bigcart.customer.ui.auth.FindIdScreen
import com.bigcart.customer.ui.auth.FindPasswordScreen
import com.bigcart.customer.ui.auth.LoginScreen
import com.bigcart.customer.ui.auth.ShopperApplyScreen
import com.bigcart.customer.ui.auth.SignupScreen
import com.bigcart.shopper.navigation.shopperGraph
import com.bigcart.shopper.ui.signup.ShopperSignupScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SessionViewModel @Inject constructor(
    val tokenStore: TokenStore,
    /** 쇼퍼 로그아웃도 POST /api/auth/logout 을 불러 서버가 FCM 토큰을 지우게 한다(고객은 마이페이지 ViewModel 이 부른다). */
    val auth: AuthRepository,
) : ViewModel()

/**
 * 역할로 첫 화면을 고른다. 쇼퍼는 로그인 때 받은(또는 자동 로그인에 저장된) approved 를 믿지 않고 항상 인증 화면(ShopperPending)을 거친다.
 * 그 화면이 GET /api/shoppers/membership 으로 지금 상태를 확인해 APPROVED 일 때만 쇼퍼 홈으로 보낸다.
 * 그래서 관리자가 승인하면 다시 로그인하지 않아도 반영되고, 만료(EXPIRED)되면 저장된 승인 여부와 상관없이 막힌다.
 */
fun homeFor(role: Role): Route = when (role) {
    Role.CUSTOMER -> Route.CustomerHome
    Role.SHOPPER -> Route.ShopperPending
}

private fun NavHostController.resetTo(route: Route) = navigate(route) {
    popUpTo(graph.id) { inclusive = true }
    launchSingleTop = true
}

/**
 * @param openOrder 알림(주문 푸시·매장 도착)을 눌러 들어왔을 때 열 주문. 고객 화면이나 승인된 쇼퍼 화면에 도착하면 그 역할의 주문 화면으로 보내고 [onOrderOpened] 를 부른다.
 * @param openSplitRoom 소분 구매 알림을 눌러 들어왔을 때 배달 과정을 열 방(고객만). 처리하면 [onSplitRoomOpened] 를 부른다.
 */
@Composable
fun BigCartNavHost(
    openOrder: Long? = null,
    onOrderOpened: () -> Unit = {},
    openSplitRoom: Long? = null,
    onSplitRoomOpened: () -> Unit = {},
    session: SessionViewModel = hiltViewModel(),
) {
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val logout: () -> Unit = {
        scope.launch {
            StoreGeofence.removeAll(context) // 로그아웃한 쇼퍼의 매장 도착 알림이 남지 않게
            session.auth.logout() // 서버가 FCM 토큰을 지워 로그아웃한 기기로 푸시가 가지 않게. 실패해도 로컬 세션은 지운다.
            session.tokenStore.clear()
            nav.resetTo(Route.Login)
        }
    }

    // 알림 → 그 주문 화면. 자동 로그인(Splash)이 끝나 고객 화면이나 승인된 쇼퍼 화면에 온 뒤에 연다.
    val current by nav.currentBackStackEntryAsState()
    // 자동 로그인 확인이 끝나 첫 화면으로 넘어가면 시작 화면 애니메이션이 출발해도 된다고 알린다.
    LaunchedEffect(current) {
        val here = current?.destination
        if (here != null && !here.hasRoute(Route.Splash::class)) SplashGate.firstScreenShown = true
    }
    LaunchedEffect(openOrder, openSplitRoom, current) {
        if (openOrder == null && openSplitRoom == null) return@LaunchedEffect
        val here = current?.destination ?: return@LaunchedEffect
        val inShopper = listOf(Route.ShopperHome::class, Route.ShopperOrder::class, Route.ShopperReceipt::class, Route.ShopperSettlement::class, Route.ShopperCompletedDeliveries::class).any { here.hasRoute(it) } ||
            // 상품 상세와 알림함은 고객과 함께 쓰는 화면이라 쇼퍼가 연 것인지 경로 값으로 가른다.
            (here.hasRoute(Route.ProductDetail::class) && current?.toRoute<Route.ProductDetail>()?.shopper == true) ||
            (here.hasRoute(Route.Notifications::class) && current?.toRoute<Route.Notifications>()?.shopper == true)
        val inAuthFlow = listOf(
            Route.Splash::class, Route.Login::class, Route.Signup::class, Route.FindId::class, Route.FindPassword::class,
            Route.ShopperApply::class, Route.ShopperSignup::class, Route.ShopperPending::class, Route.ShopperMembership::class,
        ).any { here.hasRoute(it) }
        if (inAuthFlow) return@LaunchedEffect
        if (openSplitRoom != null) {
            onSplitRoomOpened()
            // 소분 구매 배달 과정은 고객 화면이다. 쇼퍼로 로그인해 있으면 열지 않는다.
            if (!inShopper) {
                if (here.hasRoute(GroupBuyRoute.SplitOrder::class)) nav.popBackStack()
                nav.navigate(GroupBuyRoute.SplitOrder(openSplitRoom))
            }
            return@LaunchedEffect
        }
        val id = openOrder ?: return@LaunchedEffect
        val target: Route = if (inShopper) Route.ShopperOrder(id) else Route.OrderDetail(id)
        onOrderOpened()
        // 다른 주문 화면이 열려 있으면 그 화면을 바꿔 끼운다(singleTop 은 앞 주문의 ViewModel 을 그대로 써서 주문이 안 바뀐다).
        if (here.hasRoute(Route.ShopperOrder::class) || here.hasRoute(Route.OrderDetail::class)) nav.popBackStack()
        nav.navigate(target)
    }

    // 토큰 만료(401): 어느 화면에 있든 로그인 화면으로 돌려보낸다. 로그인·가입 흐름 중이면 그대로 둔다.
    LaunchedEffect(Unit) {
        session.tokenStore.sessionExpired.collect {
            val here = nav.currentDestination
            val inAuthFlow = here != null && listOf(
                Route.Splash::class, Route.Login::class, Route.Signup::class,
                Route.FindId::class, Route.FindPassword::class, Route.ShopperApply::class, Route.ShopperSignup::class,
            ).any { here.hasRoute(it) }
            if (!inAuthFlow) nav.resetTo(Route.Login)
        }
    }

    Surface {
        NavHost(navController = nav, startDestination = Route.Splash) {
            // 자동 로그인: "자동 로그인"을 켜고 로그인했으면 저장된 토큰으로 역할별 홈으로 바로 간다.
            composable<Route.Splash> {
                LoadingBox()
                LaunchedEffect(Unit) {
                    val s = session.tokenStore.restoreSession()
                    nav.resetTo(if (s == null) Route.Login else homeFor(s.role))
                }
            }
            composable<Route.Login> {
                LoginScreen(
                    onLoggedIn = { nav.resetTo(homeFor(it.role)) },
                    onSignup = { nav.navigate(Route.Signup) },
                    onFindId = { shopper -> nav.navigate(Route.FindId(shopper)) },
                    onFindPassword = { shopper -> nav.navigate(Route.FindPassword(shopper)) },
                    onShopperApply = { nav.navigate(Route.ShopperApply) },
                )
            }
            composable<Route.Signup> { SignupScreen(onDone = { nav.popBackStack() }) }
            composable<Route.FindId> { entry ->
                val shopper = entry.toRoute<Route.FindId>().shopper
                FindIdScreen(
                    onBack = { nav.popBackStack() },
                    onLogin = { nav.popBackStack(Route.Login, inclusive = false) },
                    onFindPassword = { nav.navigate(Route.FindPassword(shopper)) { popUpTo(Route.Login) } },
                )
            }
            composable<Route.ShopperApply> {
                ShopperApplyScreen(onBack = { nav.popBackStack() }, onApply = { nav.navigate(Route.ShopperSignup) })
            }
            composable<Route.ShopperSignup> {
                ShopperSignupScreen(onBack = { nav.popBackStack() }, onFinished = { nav.popBackStack(Route.Login, inclusive = false) })
            }
            composable<Route.FindPassword> {
                FindPasswordScreen(onBack = { nav.popBackStack() }, onDone = { nav.popBackStack(Route.Login, inclusive = false) })
            }

            customerGraph(
                nav,
                onLoggedOut = { nav.resetTo(Route.Login) },
                // 탈퇴 화면은 고객과 쇼퍼가 같이 쓴다. 세션과 장바구니 사본은 저장소가 이미 지웠다.
                onWithdrawn = {
                    StoreGeofence.removeAll(context) // 탈퇴한 쇼퍼의 매장 도착 알림이 남지 않게
                    nav.resetTo(Route.Login)
                },
            )

            shopperGraph(nav, onLogout = logout)
        }
    }
}

