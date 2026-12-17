package com.bigcart.app.navigation

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.compose.ui.platform.LocalContext
import com.bigcart.shopper.device.StoreGeofence
import androidx.navigation.toRoute
import com.bigcart.core.datastore.TokenStore
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.navigation.Route
import com.bigcart.core.network.dto.Role
import com.bigcart.customer.navigation.customerGraph
import com.bigcart.customer.ui.auth.FindIdScreen
import com.bigcart.customer.ui.auth.FindPasswordScreen
import com.bigcart.customer.ui.auth.LoginScreen
import com.bigcart.customer.ui.auth.ShopperApplyScreen
import com.bigcart.customer.ui.auth.SignupScreen
import com.bigcart.shopper.navigation.shopperGraph
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SessionViewModel @Inject constructor(val tokenStore: TokenStore) : ViewModel()

/** 로그인 결과(역할·승인 여부)로 홈을 고른다. */
fun homeFor(role: Role, approved: Boolean): Route = when {
    role == Role.CUSTOMER -> Route.CustomerHome
    !approved -> Route.ShopperPending
    else -> Route.ShopperHome
}

private fun NavHostController.resetTo(route: Route) = navigate(route) {
    popUpTo(graph.id) { inclusive = true }
    launchSingleTop = true
}

/**
 * @param openShopperOrder 매장 도착 알림을 눌러 들어왔을 때 열 쇼퍼 주문. 승인된 쇼퍼 화면에 도착하면 그 주문 화면으로 보내고 [onShopperOrderOpened] 를 부른다.
 */
@Composable
fun BigCartNavHost(
    openShopperOrder: Long? = null,
    onShopperOrderOpened: () -> Unit = {},
    session: SessionViewModel = hiltViewModel(),
) {
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val logout: () -> Unit = {
        scope.launch {
            StoreGeofence.removeAll(context) // 로그아웃한 쇼퍼의 매장 도착 알림이 남지 않게
            session.tokenStore.clear()
            nav.resetTo(Route.Login)
        }
    }

    // 매장 도착 알림 → 그 주문 화면. 자동 로그인(Splash)이 끝나 승인된 쇼퍼 화면에 온 뒤에 연다.
    val current by nav.currentBackStackEntryAsState()
    LaunchedEffect(openShopperOrder, current) {
        val id = openShopperOrder ?: return@LaunchedEffect
        val here = current?.destination ?: return@LaunchedEffect
        val inShopper = listOf(Route.ShopperHome::class, Route.ShopperOrder::class, Route.ShopperReceipt::class).any { here.hasRoute(it) }
        if (!inShopper) return@LaunchedEffect
        onShopperOrderOpened()
        nav.navigate(Route.ShopperOrder(id)) { launchSingleTop = true }
    }

    // 토큰 만료(401): 어느 화면에 있든 로그인 화면으로 돌려보낸다. 로그인·가입 흐름 중이면 그대로 둔다.
    LaunchedEffect(Unit) {
        session.tokenStore.sessionExpired.collect {
            val here = nav.currentDestination
            val inAuthFlow = here != null && listOf(
                Route.Splash::class, Route.Login::class, Route.Signup::class,
                Route.FindId::class, Route.FindPassword::class, Route.ShopperApply::class,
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
                    nav.resetTo(if (s == null) Route.Login else homeFor(s.role, s.approved))
                }
            }
            composable<Route.Login> {
                LoginScreen(
                    onLoggedIn = { nav.resetTo(homeFor(it.role, it.approved)) },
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
                // TODO(B-서버): 쇼퍼 지원서 제출 API 가 생기면 실제로 제출한다. 지금은 접수 준비 중 안내만.
                var applied by rememberSaveable { mutableStateOf(false) }
                ShopperApplyScreen(onBack = { nav.popBackStack() }, onApply = { applied = true }, applied = applied)
            }
            composable<Route.FindPassword> {
                FindPasswordScreen(onBack = { nav.popBackStack() }, onDone = { nav.popBackStack(Route.Login, inclusive = false) })
            }

            customerGraph(nav, onLoggedOut = { nav.resetTo(Route.Login) })

            shopperGraph(nav, onLogout = logout)
        }
    }
}

