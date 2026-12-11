package com.bigcart.customer.ui.auth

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcType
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

private fun Throwable.userMessage() = (this as? ApiException)?.code?.message ?: "잠시 후 다시 시도해 주세요."

// ---------------- 로그인 ----------------

data class LoginUiState(
    val email: String = "",
    val password: String = "",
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

    fun login() {
        val s = _state.value
        if (s.email.isBlank() || s.password.isBlank()) {
            _state.update { it.copy(error = "이메일과 비밀번호를 입력해 주세요.") }; return
        }
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            repo.login(s.email.trim(), s.password)
                .onSuccess { r -> _state.update { it.copy(loading = false, result = r) } }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.userMessage()) } }
        }
    }
}

/** 로그인 성공 시 응답의 role 로 홈을 분기한다(분기는 호출 쪽 네비게이션). */
@Composable
fun LoginScreen(
    onLoggedIn: (LoginResponse) -> Unit,
    onSignup: () -> Unit,
    vm: LoginViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.result) { s.result?.let(onLoggedIn) }

    Column(
        Modifier.fillMaxSize().background(BcColor.Background).systemBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(72.dp))
        Text("BigCart", style = BcType.brand, color = BcColor.Primary)
        Text("회원권 없이, 창고형 매장 장보기", style = BcType.body15Medium, color = BcColor.Sub)
        Spacer(Modifier.height(32.dp))
        BcTextField(s.email, vm::onEmail, "이메일", keyboardType = KeyboardType.Email)
        BcTextField(s.password, vm::onPassword, "비밀번호", password = true)
        s.error?.let { Text(it, style = BcType.caption12, color = BcColor.ErrorText) }
        Spacer(Modifier.height(4.dp))
        BcButton(if (s.loading) "로그인 중..." else "로그인", vm::login, Modifier.fillMaxWidth().height(52.dp), enabled = !s.loading)
        BcButton("회원가입", onSignup, Modifier.fillMaxWidth(), type = BcButtonType.Text)
        Spacer(Modifier.height(24.dp))
        Text(
            "가짜 저장소: 아무 이메일 + 4자 이상 비밀번호. shopper 로 시작하면 쇼퍼(승인 대기).",
            style = BcType.caption11, color = BcColor.Neutral,
        )
    }
}

/** Figma 토큰을 입힌 입력칸(라운드 14, 라인 색 테두리). */
@Composable
private fun BcTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, style = BcType.body14Regular) },
        singleLine = true,
        textStyle = BcType.body15Regular,
        shape = RoundedCornerShape(BcRadius.button.dp),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = BcColor.Primary,
            unfocusedBorderColor = BcColor.Line,
            focusedLabelColor = BcColor.Primary,
            unfocusedLabelColor = BcColor.Sub,
            cursorColor = BcColor.Primary,
        ),
        modifier = modifier,
    )
}

// ---------------- 회원가입 ----------------

data class SignupUiState(
    val email: String = "",
    val password: String = "",
    val name: String = "",
    val phone: String = "",
    /** null = 확인 전, true = 사용 가능, false = 중복 */
    val emailAvailable: Boolean? = null,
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
    fun onPhone(v: String) = _state.update { it.copy(phone = v) }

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
            BcTextField(s.phone, vm::onPhone, "휴대폰 번호", keyboardType = KeyboardType.Phone)
            s.error?.let { Text(it, style = BcType.caption12, color = BcColor.ErrorText) }
        }
        BottomActionBar {
            BcButton(if (s.loading) "가입 중..." else "가입하기", vm::signup, Modifier.fillMaxWidth().height(52.dp), enabled = !s.loading)
        }
    }
}
