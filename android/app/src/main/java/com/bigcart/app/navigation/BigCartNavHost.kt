package com.bigcart.app.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.bigcart.core.datastore.TokenStore
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.navigation.Route
import com.bigcart.core.network.dto.Role
import com.bigcart.customer.navigation.customerGraph
import com.bigcart.customer.ui.auth.LoginScreen
import com.bigcart.customer.ui.auth.SignupScreen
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

@Composable
fun BigCartNavHost(session: SessionViewModel = hiltViewModel()) {
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()
    val logout: () -> Unit = {
        scope.launch {
            session.tokenStore.clear()
            nav.resetTo(Route.Login)
        }
    }

    Surface {
        NavHost(navController = nav, startDestination = Route.Splash) {
            // 자동 로그인: 저장된 토큰이 있으면 역할별 홈으로 바로 간다.
            composable<Route.Splash> {
                LoadingBox()
                LaunchedEffect(Unit) {
                    val s = session.tokenStore.currentSession()
                    nav.resetTo(if (s == null) Route.Login else homeFor(s.role, s.approved))
                }
            }
            composable<Route.Login> {
                LoginScreen(
                    onLoggedIn = { nav.resetTo(homeFor(it.role, it.approved)) },
                    onSignup = { nav.navigate(Route.Signup) },
                )
            }
            composable<Route.Signup> { SignupScreen(onDone = { nav.popBackStack() }) }

            customerGraph(nav, onLoggedOut = { nav.resetTo(Route.Login) })

            // 쇼퍼 영역: B 담당. 실제 화면은 shopper 모듈에서 shopperGraph 로 제공받아 교체한다.
            composable<Route.ShopperPending> {
                Placeholder("인증 대기 중", "관리자 승인 후 쇼퍼 기능을 쓸 수 있어요.", logout)
            }
            composable<Route.ShopperHome> {
                Placeholder("쇼퍼 홈", "TODO(B): shopper 모듈 화면 연결", logout)
            }
        }
    }
}

@Composable
private fun Placeholder(title: String, body: String, onLogout: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Text(body)
        OutlinedButton(onClick = onLogout) { Text("로그아웃") }
    }
}
