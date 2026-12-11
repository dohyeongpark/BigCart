package com.bigcart.customer.ui.mypage

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcCard
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.util.NameMasker
import com.bigcart.customer.data.repository.AuthRepository
import com.bigcart.customer.data.repository.MemberRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MyPageUiState(val member: MemberDto? = null, val loggedOut: Boolean = false)

@HiltViewModel
class MyPageViewModel @Inject constructor(
    private val members: MemberRepository,
    private val auth: AuthRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(MyPageUiState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch { members.getMe().onSuccess { m -> _state.update { it.copy(member = m) } } }
    }

    fun logout() = viewModelScope.launch {
        auth.logout() // 서버 실패와 관계없이 로컬 세션은 지운다.
        _state.update { it.copy(loggedOut = true) }
    }
}

/** 하단 탭 "마이". 이름은 마스킹해서 보여 준다. */
@Composable
fun MyPageScreen(
    onLoggedOut: () -> Unit,
    onNotifications: () -> Unit,
    onOrders: () -> Unit,
    vm: MyPageViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.loggedOut) { if (s.loggedOut) onLoggedOut() }

    Column(Modifier.fillMaxSize().background(BcColor.Surface)) {
        DetailTopAppBar("마이", onBack = null)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BcCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(52.dp).background(BcColor.InfoSurface, CircleShape), contentAlignment = Alignment.Center) {
                        Text(s.member?.name?.take(1) ?: "🙂", style = BcType.title18, color = BcColor.Primary)
                    }
                    Column {
                        Text(s.member?.let { "${NameMasker.mask(it.name)}님" } ?: "불러오는 중", style = BcType.title18, color = BcColor.Text)
                        Text(s.member?.email ?: "", style = BcType.caption12, color = BcColor.Sub)
                    }
                }
            }
            BcCard {
                Column {
                    MenuRow(Icons.AutoMirrored.Outlined.ReceiptLong, "주문내역", onOrders)
                    MenuRow(Icons.Outlined.Notifications, "알림함", onNotifications)
                    MenuRow(Icons.Outlined.Storefront, "이용 매장 안내", {}) // TODO: 매장 안내 화면
                    MenuRow(Icons.Outlined.Shield, "개인정보 처리방침", {}) // TODO: 약관 URL
                }
            }
            Text(
                "AI 장보기 대화 내용과 주문 이력은 기기 안에서만 처리돼요.",
                style = BcType.caption12, color = BcColor.Sub, modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(Modifier.height(8.dp))
            BcButton("로그아웃", { vm.logout() }, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
        }
    }
}

@Composable
private fun MenuRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, tint = BcColor.Sub, modifier = Modifier.size(22.dp))
        Text(label, style = BcType.body15Medium, color = BcColor.Text, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = BcColor.Disabled)
    }
}
