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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.Role as SemanticsRole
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
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.LoginResponse
import com.bigcart.core.network.dto.NicknameRule
import com.bigcart.core.network.dto.PhoneRule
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
            .verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.xl.dp),
    ) {
        Spacer(Modifier.height((BcSpace.xxl + BcSpace.xxl + BcSpace.sm).dp))
        Text("BigCart", style = BcType.brand, color = BcColor.Primary)
        Text("회원권 없이, 창고형 매장 장보기", style = BcType.body15Medium, color = BcColor.Sub)
        Spacer(Modifier.height(BcSpace.xxl.dp))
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
    }
}
// ---------------- 회원가입 ----------------

data class SignupUiState(
    val email: String = "",
    val password: String = "",
    val name: String = "",
    val nickname: String = "",
    val phone: String = "",
    /** 카카오(Daum) 우편번호 서비스에서 고른 우편번호·주소. 직접 입력하지 않는다. */
    val zonecode: String = "",
    val address: String = "",
    /** 동·호수 등 상세 주소(직접 입력). */
    val addressDetail: String = "",
    /** null = 확인 전, true = 사용 가능, false = 중복 */
    val emailAvailable: Boolean? = null,
    /** 닉네임 확인 결과(GET /api/auth/nickname-check). null = 확인 전, true = 사용 가능, false = 중복 */
    val nicknameAvailable: Boolean? = null,
    /** 닉네임 칸 아래 오류(글자 수, 비속어 NICKNAME_NOT_ALLOWED 등). */
    val nicknameError: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val done: Boolean = false,
    /** 쇼퍼 지원으로 들어온 가입(SCRUM-99). role=SHOPPER 로 가입하고 바로 로그인해 회원권 인증으로 넘어간다. */
    val shopper: Boolean = false,
    /** 쇼퍼 가입 뒤 자동 로그인에 성공한 역할. 호출 쪽이 이 역할의 첫 화면(인증 대기)으로 보낸다. */
    val loggedInRole: Role? = null,
)

@HiltViewModel
class SignupViewModel @Inject constructor(private val repo: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(SignupUiState())
    val state = _state.asStateFlow()

    fun setShopper(v: Boolean) = _state.update { it.copy(shopper = v) }
    fun onEmail(v: String) = _state.update { it.copy(email = v, emailAvailable = null, error = null) }
    fun onPassword(v: String) = _state.update { it.copy(password = v) }
    fun onName(v: String) = _state.update { it.copy(name = v) }
    fun onNickname(v: String) = _state.update { it.copy(nickname = v, nicknameAvailable = null, nicknameError = null, error = null) }
    fun onPhone(v: String) = _state.update { it.copy(phone = v) }
    /** 주소를 새로 고르면 앞 주소의 상세 주소는 맞지 않으므로 비운다. */
    fun onAddressSelected(r: PostcodeResult) = _state.update { it.copy(zonecode = r.zonecode, address = r.address, addressDetail = "") }
    fun onAddressDetail(v: String) = _state.update { it.copy(addressDetail = v) }

    /**
     * 닉네임 "중복 확인" 버튼. 글자 수(2~20자)와 쓸 수 없는 글자(줄바꿈, 보이지 않는 글자)는 앱에서 먼저 보고,
     * 비속어·중복은 서버(GET /api/auth/nickname-check)가 판단한다.
     */
    fun checkNickname() {
        val nickname = _state.value.nickname.trim()
        if (nickname.isEmpty()) return
        if (!NicknameRule.isValidLength(nickname)) {
            _state.update { it.copy(nicknameAvailable = null, nicknameError = NICKNAME_LENGTH_MESSAGE) }
            return
        }
        if (NicknameRule.hasBlockedCharacter(nickname)) {
            _state.update { it.copy(nicknameAvailable = null, nicknameError = NicknameRule.CHARACTER_MESSAGE) }
            return
        }
        viewModelScope.launch {
            repo.isNicknameAvailable(nickname)
                .onSuccess { ok -> _state.update { it.copy(nicknameAvailable = ok, nicknameError = null) } }
                .onFailure { e -> _state.update { it.copy(nicknameAvailable = null, nicknameError = e.nicknameMessage(nickname)) } }
        }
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
        // 서버 가입 API 와 같은 형식 규칙. 서버 오류(INVALID_INPUT)는 어느 칸인지 알려 주지 못해 앱이 먼저 본다.
        if (!PhoneRule.isValid(s.phone)) { _state.update { it.copy(error = PhoneRule.MESSAGE) }; return }
        // 닉네임은 선택(서버도 생략하면 닉네임 없이 가입). 입력했으면 확인을 통과해야 보낸다.
        val nickname = s.nickname.trim().ifEmpty { null }
        if (nickname != null && s.nicknameAvailable != true) {
            _state.update { it.copy(error = "닉네임 중복 확인을 해 주세요.") }; return
        }
        _state.update { it.copy(loading = true) }
        // TODO(B-서버): POST /api/auth/signup 에 주소 칸(우편번호·주소·상세 주소)이 없어 아직 보내지 않는다. 생기면 SignupRequest 에 넣는다.
        viewModelScope.launch {
            val role = if (s.shopper) Role.SHOPPER else null
            repo.signup(SignupRequest(s.email.trim(), s.password, s.name.trim(), s.phone.trim(), role = role, nickname = nickname))
                .onSuccess {
                    if (!s.shopper) {
                        _state.update { it.copy(loading = false, done = true) }
                        return@onSuccess
                    }
                    // 쇼퍼는 가입한 계정으로 바로 로그인해 회원권 사진 제출(인증 대기 화면)로 이어 간다.
                    repo.login(s.email.trim(), s.password, autoLogin = true, expectedRole = Role.SHOPPER)
                        .onSuccess { r -> _state.update { it.copy(loading = false, loggedInRole = r.role) } }
                        // 가입은 됐으니 로그인 화면으로 돌아가 직접 로그인하게 한다.
                        .onFailure { _state.update { it.copy(loading = false, done = true) } }
                }
                .onFailure { e ->
                    val code = (e as? ApiException)?.code
                    _state.update {
                        when (code) {
                            // 확인 뒤 가입 사이에 다른 사람이 먼저 쓴 경우
                            ApiErrorCode.NICKNAME_DUPLICATED -> it.copy(loading = false, nicknameAvailable = false, error = e.userMessage())
                            ApiErrorCode.NICKNAME_NOT_ALLOWED -> it.copy(loading = false, nicknameAvailable = null, nicknameError = e.userMessage())
                            ApiErrorCode.EMAIL_DUPLICATED -> it.copy(loading = false, emailAvailable = false, error = e.userMessage())
                            else -> it.copy(loading = false, error = e.userMessage())
                        }
                    }
                }
        }
    }
}

internal const val NICKNAME_LENGTH_MESSAGE = "닉네임은 ${NicknameRule.MIN_LENGTH}~${NicknameRule.MAX_LENGTH}자로 입력해 주세요."

/** [nickname] 확인·저장 실패 문구. 글자 수나 글자 종류 오류(INVALID_INPUT)는 닉네임 규칙 문구로 바꿔 보여 준다. */
internal fun Throwable.nicknameMessage(nickname: String): String =
    if ((this as? ApiException)?.code == ApiErrorCode.INVALID_INPUT) NicknameRule.invalidMessage(nickname, NICKNAME_LENGTH_MESSAGE)
    else userMessage()

/**
 * 주소 칸과 "주소 검색" 버튼 둘 다 우편번호 서비스 창을 연다.
 * 고른 뒤에는 우편번호 · 주소(잘리지 않게 한 줄 전체) · 상세 주소로 나눠 보여 준다.
 */
@Composable
private fun SignupAddressFields(s: SignupUiState, onSearch: () -> Unit, onDetail: (String) -> Unit) {
    val selected = s.address.isNotEmpty()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
        AddressSearchField(s.zonecode, if (selected) "우편번호" else "주소 (선택)", onSearch, Modifier.weight(1f))
        BcButton("주소 검색", onSearch, type = BcButtonType.Secondary)
    }
    if (selected) {
        AddressSearchField(s.address, "주소", onSearch, Modifier.fillMaxWidth())
        BcTextField(s.addressDetail, onDetail, "상세 주소 (동·호수)")
    }
}

/** 직접 입력하지 않고 누르면 주소 검색을 여는 칸. 포커스(키보드)를 받지 않고, 위에 덮은 칸이 누르기를 받는다. */
@Composable
private fun AddressSearchField(value: String, label: String, onSearch: () -> Unit, modifier: Modifier) {
    Box(modifier) {
        BcTextField(value, {}, label, Modifier.fillMaxWidth().focusProperties { canFocus = false })
        Box(Modifier.matchParentSize().clickable(onClickLabel = "주소 검색", role = SemanticsRole.Button, onClick = onSearch))
    }
}

@Composable
fun SignupScreen(
    onDone: () -> Unit,
    vm: SignupViewModel = hiltViewModel(),
    shopper: Boolean = false,
    onLoggedIn: (Role) -> Unit = {},
) {
    LaunchedEffect(vm, shopper) { vm.setShopper(shopper) }
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.done) { if (s.done) onDone() }
    LaunchedEffect(s.loggedInRole) { s.loggedInRole?.let(onLoggedIn) }
    var searchingAddress by rememberSaveable { mutableStateOf(false) }
    if (searchingAddress) {
        PostcodeSearchDialog(
            onSelected = { vm.onAddressSelected(it); searchingAddress = false },
            onDismiss = { searchingAddress = false },
        )
    }

    Column(Modifier.fillMaxSize().background(BcColor.Background).navigationBarsPadding().imePadding()) {
        DetailTopAppBar(if (s.shopper) "쇼퍼 가입" else "회원가입", onBack = onDone)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.xl.dp, vertical = BcSpace.sm.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        ) {
            if (s.shopper) {
                NoticeCard(
                    "가입한 뒤 회원권 사진을 내 주세요",
                    "가입하면 바로 로그인돼 회원권 인증 화면으로 넘어가요. 관리자 승인 후 주문을 받을 수 있어요.",
                    NoticeTone.Info, icon = BcIcons.shield,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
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
                BcTextField(s.nickname, vm::onNickname, "닉네임 (선택, 2~20자)", Modifier.weight(1f))
                BcButton("중복 확인", vm::checkNickname, type = BcButtonType.Secondary, enabled = s.nickname.isNotBlank())
            }
            when {
                s.nicknameError != null -> Text(s.nicknameError.orEmpty(), style = BcType.caption12, color = BcColor.ErrorText)
                s.nicknameAvailable == true -> Text("사용할 수 있는 닉네임이에요.", style = BcType.caption12, color = BcColor.SuccessText)
                s.nicknameAvailable == false -> Text("이미 사용 중인 닉네임이에요.", style = BcType.caption12, color = BcColor.ErrorText)
            }
            BcTextField(s.phone, vm::onPhone, "휴대폰 번호", keyboardType = KeyboardType.Phone)
            SignupAddressFields(s, onSearch = { searchingAddress = true }, onDetail = vm::onAddressDetail)
            s.error?.let { Text(it, style = BcType.caption12, color = BcColor.ErrorText) }
        }
        BottomActionBar {
            BcButton(if (s.loading) "가입 중..." else if (s.shopper) "가입하고 회원권 인증하기" else "가입하기", vm::signup, Modifier.fillMaxWidth().height(52.dp), enabled = !s.loading)
        }
    }
}
