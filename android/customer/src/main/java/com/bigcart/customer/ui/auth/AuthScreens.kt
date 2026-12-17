package com.bigcart.customer.ui.auth

import com.bigcart.customer.data.repository.RoleMismatchException
import com.bigcart.core.network.dto.Role
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcLoginTabs
import com.bigcart.core.designsystem.BcIcons
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcCheckRow
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcLinkRow
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcTextField
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BcUnderlineTextField
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.LoginResponse
import com.bigcart.core.network.dto.SignupRequest
import com.bigcart.customer.data.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

internal fun Throwable.userMessage() = (this as? ApiException)?.code?.message ?: "잠시 후 다시 시도해 주세요."

// ---------------- 로그인 ----------------

data class LoginUiState(
    /** 로그인 화면에서 고른 탭(고객 회원 / 쇼퍼 회원). 서버 role 과 다르면 로그인하지 않는다. */
    val role: Role = Role.CUSTOMER,
    val email: String = "",
    val password: String = "",
    /** "자동 로그인". 기본은 켜짐. 끄고 로그인하면 다음 실행 때 로그인 화면부터 나온다(TokenStore.restoreSession). */
    val autoLogin: Boolean = true,
    val loading: Boolean = false,
    val error: String? = null,
    val result: LoginResponse? = null,
)

@HiltViewModel
class LoginViewModel @Inject constructor(private val repo: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(LoginUiState())
    val state = _state.asStateFlow()

    fun onEmail(v: String) = _state.update { it.copy(email = v, error = null) }
    fun onPassword(v: String) = _state.update { it.copy(password = v, error = null) }
    fun onAutoLogin(v: Boolean) = _state.update { it.copy(autoLogin = v) }
    fun onRole(v: Role) = _state.update { it.copy(role = v, error = null) }

    fun login() {
        val s = _state.value
        if (s.loading) return
        if (s.email.isBlank() || s.password.isBlank()) {
            _state.update { it.copy(error = "아이디(이메일)와 비밀번호를 입력해 주세요.") }; return
        }
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            repo.login(s.email.trim(), s.password, s.autoLogin, expectedRole = s.role)
                .onSuccess { r -> _state.update { it.copy(loading = false, result = r) } }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.loginMessage()) } }
        }
    }
}

/** 로그인 성공 시 응답의 role 로 홈을 분기한다(분기는 호출 쪽 네비게이션). */
@Composable
fun LoginScreen(
    onLoggedIn: (LoginResponse) -> Unit,
    onSignup: () -> Unit,
    onFindId: (shopper: Boolean) -> Unit = {},
    onFindPassword: (shopper: Boolean) -> Unit = {},
    onShopperApply: () -> Unit = {},
    vm: LoginViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.result) { s.result?.let(onLoggedIn) }
    val shopper = s.role == Role.SHOPPER
    LoginContent(
        s,
        onRole = vm::onRole,
        onEmail = vm::onEmail, onPassword = vm::onPassword, onAutoLogin = vm::onAutoLogin, onLogin = vm::login,
        onFindId = { onFindId(shopper) }, onFindPassword = { onFindPassword(shopper) },
        onSignup = if (shopper) onShopperApply else onSignup,
    )
}

/** 로그인 실패 문구. 고른 탭과 계정 역할이 다르면 맞는 탭을 알려 준다. */
private fun Throwable.loginMessage(): String = when (val e = this) {
    is RoleMismatchException ->
        if (e.actual == Role.SHOPPER) "쇼퍼 계정이에요. 쇼퍼 회원 탭에서 로그인해 주세요." else "고객 계정이에요. 고객 회원 탭에서 로그인해 주세요."
    else -> userMessage()
}

private val LOGIN_TABS = listOf("고객 회원", "쇼퍼 회원")

/**
 * 상태 없는 로그인 본문: 회원 종류 탭 → 탭별 안내 → 밑줄 입력칸 2개 → 자동 로그인 체크 → 로그인 버튼 → 링크.
 * 링크 마지막은 고객이면 "회원가입", 쇼퍼면 "쇼퍼 지원하기"([onSignup] 에 호출 쪽이 맞는 동작을 넣는다).
 */
@Composable
fun LoginContent(
    s: LoginUiState,
    onRole: (Role) -> Unit,
    onEmail: (String) -> Unit,
    onPassword: (String) -> Unit,
    onAutoLogin: (Boolean) -> Unit,
    onLogin: () -> Unit,
    onFindId: () -> Unit,
    onFindPassword: () -> Unit,
    onSignup: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().background(BcColor.Background).systemBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(72.dp))
        Text("BigCart", style = BcType.brand, color = BcColor.Primary)
        Text("회원권 없이, 창고형 매장 장보기", style = BcType.body15Medium, color = BcColor.Sub)
        Spacer(Modifier.height(32.dp))
        val shopper = s.role == Role.SHOPPER
        BcLoginTabs(LOGIN_TABS, selected = if (shopper) 1 else 0, onSelect = { onRole(if (it == 1) Role.SHOPPER else Role.CUSTOMER) })
        Spacer(Modifier.height(BcSpace.lg.dp))
        if (shopper) {
            // 쇼퍼 모드 배지와 같은 색(연분홍 + 남색)으로 구분한다.
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.thumbnail.dp)).background(BcColor.PinkSurface)
                    .padding(horizontal = BcSpace.md.dp, vertical = BcSpace.md.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
            ) {
                Icon(BcIcons.shield, null, tint = BcColor.Navy, modifier = Modifier.size(20.dp))
                Column {
                    Text("쇼퍼 모드", style = BcType.label12, color = BcColor.Navy)
                    Text("인증된 쇼퍼만 로그인할 수 있어요", style = BcType.body14Regular, color = BcColor.Navy)
                }
            }
        } else {
            Text("로그인하고 AI 장보기와 빠른 배송을 이용하세요", style = BcType.body14Regular, color = BcColor.NeutralText)
        }
        Spacer(Modifier.height(BcSpace.sm.dp))
        BcUnderlineTextField(s.email, onEmail, "아이디(이메일)", keyboardType = KeyboardType.Email)
        Spacer(Modifier.height(BcSpace.sm.dp))
        BcUnderlineTextField(s.password, onPassword, "비밀번호", password = true, imeAction = ImeAction.Done, onImeAction = onLogin)
        Spacer(Modifier.height(BcSpace.lg.dp))
        BcCheckRow(s.autoLogin, onAutoLogin, "자동 로그인")
        s.error?.let {
            Spacer(Modifier.height(BcSpace.sm.dp))
            Text(it, style = BcType.caption12, color = BcColor.ErrorText)
        }
        Spacer(Modifier.height(BcSpace.lg.dp))
        BcButton(if (s.loading) "로그인 중..." else "로그인", onLogin, Modifier.fillMaxWidth().height(52.dp), enabled = !s.loading)
        Spacer(Modifier.height(BcSpace.md.dp))
        BcLinkRow(
            listOf("아이디 찾기" to onFindId, "비밀번호 찾기" to onFindPassword, (if (shopper) "쇼퍼 지원하기" else "회원가입") to onSignup),
            Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(32.dp))
        Text(
            "가짜 저장소: 아무 이메일 + 4자 이상 비밀번호. shopper 로 시작하면 쇼퍼, pending 으로 시작하면 쇼퍼(승인 대기).",
            style = BcType.caption11, color = BcColor.Neutral,
        )
    }
}
// ---------------- 회원가입 ----------------

data class SignupUiState(
    val email: String = "",
    val password: String = "",
    val name: String = "",
    val nickname: String = "",
    val phone: String = "",
    /** null = 확인 전, true = 사용 가능, false = 중복 */
    val emailAvailable: Boolean? = null,
    /** 닉네임 중복 확인 결과. null = 확인 전, true = 사용 가능, false = 중복 */
    val nicknameAvailable: Boolean? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val done: Boolean = false,
)

@HiltViewModel
class SignupViewModel @Inject constructor(private val repo: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(SignupUiState())
    val state = _state.asStateFlow()

    fun onEmail(v: String) = _state.update { it.copy(email = v, emailAvailable = null, error = null) }
    fun onPassword(v: String) = _state.update { it.copy(password = v) }
    fun onName(v: String) = _state.update { it.copy(name = v) }
    fun onNickname(v: String) = _state.update { it.copy(nickname = v, nicknameAvailable = null, error = null) }
    fun onPhone(v: String) = _state.update { it.copy(phone = v) }

    /**
     * 닉네임 "중복 확인" 버튼.
     * 지금은 화면만 있고 서버 확인이 없어서, 버튼을 누르면 일단 사용 가능으로 표시한다.
     */
    fun checkNickname() {
        // TODO(B-서버): 닉네임 중복 확인 API 필요(예: GET /api/auth/nickname-check?nickname=). TODO(명세 9장)
        //  생기면 AuthRepository 에 isNicknameAvailable 을 두고 checkEmail 과 같은 모양으로 바꾼다.
        if (_state.value.nickname.isBlank()) return
        _state.update { it.copy(nicknameAvailable = true) }
    }

    fun checkEmail() = viewModelScope.launch {
        repo.isEmailAvailable(_state.value.email.trim())
            .onSuccess { ok -> _state.update { it.copy(emailAvailable = ok) } }
            .onFailure { e -> _state.update { it.copy(error = e.userMessage()) } }
    }

    fun signup() {
        val s = _state.value
        if (s.emailAvailable != true) { _state.update { it.copy(error = "이메일 중복 확인을 해 주세요.") }; return }
        if (s.password.length < 8 || s.name.isBlank() || s.phone.isBlank()) {
            _state.update { it.copy(error = "모든 항목을 입력해 주세요. 비밀번호는 8자 이상.") }; return
        }
        // TODO(B-서버): 서버가 닉네임을 받게 되면 SignupRequest 에 nickname 을 추가해 함께 보내고,
        //  가입 전에 nicknameAvailable == true 인지 검사한다. 지금은 닉네임을 보내지 않는다. TODO(명세 9장)
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            repo.signup(SignupRequest(s.email.trim(), s.password, s.name.trim(), s.phone.trim()))
                .onSuccess { _state.update { it.copy(loading = false, done = true) } }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.userMessage()) } }
        }
    }
}

@Composable
fun SignupScreen(onDone: () -> Unit, vm: SignupViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.done) { if (s.done) onDone() }

    Column(Modifier.fillMaxSize().background(BcColor.Background).navigationBarsPadding().imePadding()) {
        DetailTopAppBar("회원가입", onBack = onDone)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BcTextField(s.email, vm::onEmail, "이메일", Modifier.weight(1f), keyboardType = KeyboardType.Email)
                BcButton("중복 확인", { vm.checkEmail() }, type = BcButtonType.Secondary, enabled = s.email.isNotBlank())
            }
            when (s.emailAvailable) {
                true -> Text("사용할 수 있는 이메일이에요.", style = BcType.caption12, color = BcColor.SuccessText)
                false -> Text("이미 가입된 이메일이에요.", style = BcType.caption12, color = BcColor.ErrorText)
                null -> Unit
            }
            BcTextField(s.password, vm::onPassword, "비밀번호 (8자 이상)", password = true)
            BcTextField(s.name, vm::onName, "이름")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                BcTextField(s.nickname, vm::onNickname, "닉네임", Modifier.weight(1f))
                BcButton("중복 확인", vm::checkNickname, type = BcButtonType.Secondary, enabled = s.nickname.isNotBlank())
            }
            when (s.nicknameAvailable) {
                true -> Text("사용할 수 있는 닉네임이에요.", style = BcType.caption12, color = BcColor.SuccessText)
                false -> Text("이미 사용 중인 닉네임이에요.", style = BcType.caption12, color = BcColor.ErrorText)
                null -> Unit
            }
            BcTextField(s.phone, vm::onPhone, "휴대폰 번호", keyboardType = KeyboardType.Phone)
            s.error?.let { Text(it, style = BcType.caption12, color = BcColor.ErrorText) }
        }
        BottomActionBar {
            BcButton(if (s.loading) "가입 중..." else "가입하기", vm::signup, Modifier.fillMaxWidth().height(52.dp), enabled = !s.loading)
        }
    }
}
