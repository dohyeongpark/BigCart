package com.bigcart.customer.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcCard
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcRoleBadge
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BcUnderlineTextField
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.designsystem.SheetResultHeader
import com.bigcart.core.navigation.Route
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.FindEmailResponse
import com.bigcart.customer.data.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/*
 * 아이디(이메일) 찾기 · 비밀번호 찾기 · 쇼퍼 지원 안내.
 * 고객/쇼퍼 어느 탭에서 들어왔는지는 제목 옆 배지만 다르고 흐름은 같다.
 * 회원 확인·인증번호 판단은 서버가 한다. 앱은 입력 형식만 확인한다.
 */

private val ApiException.isNotFound get() = code == ApiErrorCode.MEMBER_NOT_FOUND
private fun Throwable.isCode(c: ApiErrorCode) = (this as? ApiException)?.code == c
private fun digits(v: String) = v.filter(Char::isDigit)

/** 화면 맨 위: 뒤로 + 제목 + 고객/쇼퍼 배지. */
@Composable
private fun AuthTopBar(title: String, shopper: Boolean, onBack: () -> Unit) {
    DetailTopAppBar(title, onBack, actions = { BcRoleBadge(shopper, Modifier.padding(end = BcSpace.md.dp)) })
}

@Composable
private fun AuthBody(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = BcSpace.sm.dp),
    verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    content = content,
)

// ---------------- 아이디 찾기 ----------------

data class FindIdUiState(
    val name: String = "",
    val phone: String = "",
    val loading: Boolean = false,
    val error: String? = null,
    /** 찾은 결과(서버가 가린 이메일·가입일). */
    val result: FindEmailResponse? = null,
    /** 일치하는 회원이 없음. */
    val notFound: Boolean = false,
)

@HiltViewModel
class FindIdViewModel @Inject constructor(savedStateHandle: SavedStateHandle, private val repo: AuthRepository) : ViewModel() {
    val shopper = savedStateHandle.toRoute<Route.FindId>().shopper
    private val _state = MutableStateFlow(FindIdUiState())
    val state = _state.asStateFlow()

    fun onName(v: String) = _state.update { it.copy(name = v, error = null) }
    fun onPhone(v: String) = _state.update { it.copy(phone = digits(v).take(11), error = null) }

    fun find() {
        val s = _state.value
        if (s.loading) return
        if (s.name.isBlank()) return _state.update { it.copy(error = "이름을 입력해 주세요.") }
        if (s.phone.length !in 10..11) return _state.update { it.copy(error = "휴대폰 번호를 숫자만 10~11자리로 입력해 주세요.") }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            repo.findEmail(s.name.trim(), s.phone)
                .onSuccess { r -> _state.update { it.copy(loading = false, result = r) } }
                .onFailure { e ->
                    if ((e as? ApiException)?.isNotFound == true) _state.update { it.copy(loading = false, notFound = true) }
                    else _state.update { it.copy(loading = false, error = e.userMessage()) }
                }
        }
    }

    /** 결과·회원 없음 화면에서 다시 입력하기. 입력값은 남긴다. */
    fun retry() = _state.update { it.copy(result = null, notFound = false, error = null) }
}

@Composable
fun FindIdScreen(onBack: () -> Unit, onLogin: () -> Unit, onFindPassword: () -> Unit, vm: FindIdViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    FindIdContent(s, vm.shopper, onBack, vm::onName, vm::onPhone, vm::find, vm::retry, onLogin, onFindPassword)
}

@Composable
fun FindIdContent(
    s: FindIdUiState,
    shopper: Boolean,
    onBack: () -> Unit,
    onName: (String) -> Unit,
    onPhone: (String) -> Unit,
    onFind: () -> Unit,
    onRetry: () -> Unit,
    onLogin: () -> Unit,
    onFindPassword: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(BcColor.Background).navigationBarsPadding().imePadding()) {
        AuthTopBar("아이디 찾기", shopper, onBack)
        Column(Modifier.weight(1f)) {
            AuthBody {
                val r = s.result
                when {
                    r != null -> {
                        Spacer(Modifier.height(BcSpace.lg.dp))
                        SheetResultHeader(BcIcons.checkCircle, "아이디를 찾았어요", "가입할 때 입력한 정보와 일치하는 아이디예요.")
                        Spacer(Modifier.height(BcSpace.sm.dp))
                        BcCard(Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                                Text(r.maskedEmail, style = BcType.title18, color = BcColor.Navy)
                                Text("가입일 ${r.joinedAt.replace('-', '.')}", style = BcType.caption12, color = BcColor.Sub)
                            }
                        }
                        NoticeCard("개인정보 보호를 위해 일부만 보여 드려요", "전체 아이디가 기억나지 않으면 고객센터로 문의해 주세요.", NoticeTone.Neutral)
                    }
                    s.notFound -> {
                        Spacer(Modifier.height(BcSpace.lg.dp))
                        SheetResultHeader(BcIcons.warning, "일치하는 회원이 없어요", "이름과 휴대폰 번호를 다시 확인해 주세요.", tone = NoticeTone.Error)
                    }
                    else -> {
                        Text("가입할 때 입력한 이름과\n휴대폰 번호를 입력해 주세요.", style = BcType.title18, color = BcColor.Navy)
                        Spacer(Modifier.height(BcSpace.sm.dp))
                        BcUnderlineTextField(s.name, onName, "이름")
                        BcUnderlineTextField(
                            s.phone, onPhone, "휴대폰 번호 (숫자만)", keyboardType = KeyboardType.Phone,
                            imeAction = ImeAction.Done, onImeAction = onFind,
                        )
                        s.error?.let { Text(it, style = BcType.caption12, color = BcColor.ErrorText) }
                    }
                }
            }
        }
        BottomActionBar {
            val wide = Modifier.fillMaxWidth()
            when {
                s.result != null -> Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                    BcButton("로그인하기", onLogin, wide)
                    BcButton("비밀번호 찾기", onFindPassword, wide, type = BcButtonType.Secondary)
                }
                s.notFound -> BcButton("다시 입력하기", onRetry, wide)
                else -> BcButton(if (s.loading) "찾는 중..." else "아이디 찾기", onFind, wide, enabled = !s.loading)
            }
        }
    }
}

// ---------------- 비밀번호 찾기 ----------------

enum class FindPasswordStep { Request, Code, Reset, Done }

data class FindPasswordUiState(
    val step: FindPasswordStep = FindPasswordStep.Request,
    val email: String = "",
    val name: String = "",
    val code: String = "",
    /** 인증번호 남은 시간(초). 표시용이고, 만료 판단은 서버도 한다. */
    val remainingSeconds: Int = 0,
    val newPassword: String = "",
    val confirmPassword: String = "",
    val loading: Boolean = false,
    val error: String? = null,
    /** "인증번호를 다시 보냈어요" 같은 안내. */
    val info: String? = null,
) {
    val expired: Boolean get() = step == FindPasswordStep.Code && remainingSeconds <= 0
    val passwordTooShort: Boolean get() = newPassword.isNotEmpty() && newPassword.length < MIN_PASSWORD
    val passwordMismatch: Boolean get() = confirmPassword.isNotEmpty() && confirmPassword != newPassword
    val canReset: Boolean get() = newPassword.length >= MIN_PASSWORD && newPassword == confirmPassword && !loading
}

/** 비밀번호 최소 길이(회원가입과 같은 규칙). */
const val MIN_PASSWORD = 8
private const val CODE_LENGTH = 6

/** 3:00 형식. */
fun formatRemaining(seconds: Int): String = "%d:%02d".format(seconds.coerceAtLeast(0) / 60, seconds.coerceAtLeast(0) % 60)

@HiltViewModel
class FindPasswordViewModel @Inject constructor(savedStateHandle: SavedStateHandle, private val repo: AuthRepository) : ViewModel() {
    val shopper = savedStateHandle.toRoute<Route.FindPassword>().shopper
    private val _state = MutableStateFlow(FindPasswordUiState())
    val state = _state.asStateFlow()
    private var timer: Job? = null
    private var resetToken: String? = null

    fun onEmail(v: String) = _state.update { it.copy(email = v.trim(), error = null) }
    fun onName(v: String) = _state.update { it.copy(name = v, error = null) }
    fun onCode(v: String) = _state.update { it.copy(code = digits(v).take(CODE_LENGTH), error = null) }
    fun onNewPassword(v: String) = _state.update { it.copy(newPassword = v, error = null) }
    fun onConfirmPassword(v: String) = _state.update { it.copy(confirmPassword = v, error = null) }

    /** 인증번호 받기(처음·재요청 공통). */
    fun requestCode() {
        val s = _state.value
        if (s.loading) return
        if (!s.email.contains('@')) return _state.update { it.copy(error = "아이디(이메일)를 정확히 입력해 주세요.") }
        if (s.name.isBlank()) return _state.update { it.copy(error = "이름을 입력해 주세요.") }
        val resend = s.step == FindPasswordStep.Code
        _state.update { it.copy(loading = true, error = null, info = null) }
        viewModelScope.launch {
            repo.requestPasswordResetCode(s.email, s.name.trim())
                .onSuccess { seconds ->
                    _state.update {
                        it.copy(
                            loading = false, step = FindPasswordStep.Code, code = "", remainingSeconds = seconds,
                            info = if (resend) "인증번호를 다시 보냈어요." else null,
                        )
                    }
                    startTimer()
                }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.userMessage()) } }
        }
    }

    private fun startTimer() {
        timer?.cancel()
        timer = viewModelScope.launch {
            while (_state.value.remainingSeconds > 0) {
                delay(1_000)
                _state.update { it.copy(remainingSeconds = it.remainingSeconds - 1) }
            }
        }
    }

    fun verify() {
        val s = _state.value
        if (s.loading || s.code.length != CODE_LENGTH) return
        if (s.expired) return _state.update { it.copy(error = ApiErrorCode.VERIFICATION_CODE_EXPIRED.message) }
        _state.update { it.copy(loading = true, error = null, info = null) }
        viewModelScope.launch {
            repo.verifyPasswordResetCode(s.email, s.code)
                .onSuccess { token ->
                    resetToken = token
                    timer?.cancel()
                    _state.update { it.copy(loading = false, step = FindPasswordStep.Reset) }
                }
                .onFailure { e ->
                    timer?.let { if (e.isCode(ApiErrorCode.VERIFICATION_CODE_EXPIRED)) it.cancel() }
                    _state.update {
                        it.copy(
                            loading = false, error = e.userMessage(),
                            remainingSeconds = if (e.isCode(ApiErrorCode.VERIFICATION_CODE_EXPIRED)) 0 else it.remainingSeconds,
                        )
                    }
                }
        }
    }

    fun resetPassword() {
        val s = _state.value
        val token = resetToken ?: return
        if (!s.canReset) return
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            repo.resetPassword(token, s.newPassword)
                .onSuccess { _state.update { it.copy(loading = false, step = FindPasswordStep.Done, newPassword = "", confirmPassword = "") } }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.userMessage()) } }
        }
    }
}

@Composable
fun FindPasswordScreen(onBack: () -> Unit, onDone: () -> Unit, vm: FindPasswordViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    FindPasswordContent(
        s, vm.shopper, onBack,
        FindPasswordActions(
            onEmail = vm::onEmail, onName = vm::onName, onRequestCode = vm::requestCode,
            onCode = vm::onCode, onVerify = vm::verify,
            onNewPassword = vm::onNewPassword, onConfirmPassword = vm::onConfirmPassword, onReset = vm::resetPassword,
            onDone = onDone,
        ),
    )
}

data class FindPasswordActions(
    val onEmail: (String) -> Unit = {},
    val onName: (String) -> Unit = {},
    val onRequestCode: () -> Unit = {},
    val onCode: (String) -> Unit = {},
    val onVerify: () -> Unit = {},
    val onNewPassword: (String) -> Unit = {},
    val onConfirmPassword: (String) -> Unit = {},
    val onReset: () -> Unit = {},
    val onDone: () -> Unit = {},
)

@Composable
fun FindPasswordContent(s: FindPasswordUiState, shopper: Boolean, onBack: () -> Unit, a: FindPasswordActions = FindPasswordActions()) {
    Column(Modifier.fillMaxSize().background(BcColor.Background).navigationBarsPadding().imePadding()) {
        AuthTopBar("비밀번호 찾기", shopper, onBack)
        Column(Modifier.weight(1f)) {
            AuthBody {
                if (s.step != FindPasswordStep.Done) {
                    Text("${s.step.ordinal + 1} / 3", style = BcType.label12, color = BcColor.Primary)
                }
                when (s.step) {
                    FindPasswordStep.Request -> {
                        Text("가입한 아이디(이메일)와\n이름을 입력해 주세요.", style = BcType.title18, color = BcColor.Navy)
                        Spacer(Modifier.height(BcSpace.sm.dp))
                        BcUnderlineTextField(s.email, a.onEmail, "아이디(이메일)", keyboardType = KeyboardType.Email)
                        BcUnderlineTextField(s.name, a.onName, "이름", imeAction = ImeAction.Done, onImeAction = a.onRequestCode)
                        Text("입력한 이메일로 인증번호 6자리를 보내요.", style = BcType.caption12, color = BcColor.Sub)
                    }
                    FindPasswordStep.Code -> {
                        Text("인증번호 6자리를 입력해 주세요.", style = BcType.title18, color = BcColor.Navy)
                        Text("${s.email}(으)로 보냈어요.", style = BcType.body14Regular, color = BcColor.NeutralText)
                        Spacer(Modifier.height(BcSpace.sm.dp))
                        BcUnderlineTextField(
                            s.code, a.onCode, "인증번호 6자리", keyboardType = KeyboardType.NumberPassword,
                            imeAction = ImeAction.Done, onImeAction = a.onVerify, isError = s.expired,
                            trailing = {
                                Text(
                                    formatRemaining(s.remainingSeconds), style = BcType.body14Medium,
                                    color = if (s.expired) BcColor.ErrorText else BcColor.Primary,
                                )
                            },
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (s.expired) "인증 시간이 지났어요." else "인증번호가 오지 않았나요?",
                                style = BcType.caption12, color = if (s.expired) BcColor.ErrorText else BcColor.Sub,
                                modifier = Modifier.weight(1f),
                            )
                            BcButton("인증번호 다시 받기", a.onRequestCode, type = BcButtonType.Text, enabled = !s.loading)
                        }
                        s.info?.let { Text(it, style = BcType.caption12, color = BcColor.SuccessText) }
                    }
                    FindPasswordStep.Reset -> {
                        Text("새 비밀번호를 입력해 주세요.", style = BcType.title18, color = BcColor.Navy)
                        Spacer(Modifier.height(BcSpace.sm.dp))
                        BcUnderlineTextField(s.newPassword, a.onNewPassword, "새 비밀번호", password = true, isError = s.passwordTooShort)
                        Text(
                            "${MIN_PASSWORD}자 이상 입력해 주세요.", style = BcType.caption12,
                            color = if (s.passwordTooShort) BcColor.ErrorText else BcColor.Sub,
                        )
                        BcUnderlineTextField(
                            s.confirmPassword, a.onConfirmPassword, "새 비밀번호 확인", password = true, isError = s.passwordMismatch,
                            imeAction = ImeAction.Done, onImeAction = a.onReset,
                        )
                        if (s.passwordMismatch) Text("비밀번호가 서로 달라요.", style = BcType.caption12, color = BcColor.ErrorText)
                    }
                    FindPasswordStep.Done -> {
                        Spacer(Modifier.height(BcSpace.lg.dp))
                        SheetResultHeader(BcIcons.checkCircle, "비밀번호를 바꿨어요", "새 비밀번호로 다시 로그인해 주세요.")
                    }
                }
                s.error?.let { Text(it, style = BcType.caption12, color = BcColor.ErrorText) }
            }
        }
        BottomActionBar {
            val wide = Modifier.fillMaxWidth()
            when (s.step) {
                FindPasswordStep.Request -> BcButton(if (s.loading) "보내는 중..." else "인증번호 받기", a.onRequestCode, wide, enabled = !s.loading)
                FindPasswordStep.Code -> BcButton(
                    if (s.loading) "확인 중..." else "확인", a.onVerify, wide,
                    enabled = s.code.length == CODE_LENGTH && !s.expired && !s.loading,
                )
                FindPasswordStep.Reset -> BcButton(if (s.loading) "바꾸는 중..." else "비밀번호 변경", a.onReset, wide, enabled = s.canReset)
                FindPasswordStep.Done -> BcButton("로그인하기", a.onDone, wide)
            }
        }
    }
}

// ---------------- 쇼퍼 지원 안내 ----------------

/**
 * 로그인 화면 쇼퍼 회원 탭의 "쇼퍼 지원하기". 지원 자격·준비물 안내만 한다.
 * TODO(B-서버): 쇼퍼 지원서 제출 API(서류 업로드·심사 상태)가 생기면 [onApply] 를 연결한다. TODO(명세 9장)
 * TODO: 지원 자격·제출 서류 목록은 운영 정책이 정해지면 고친다(지금은 앱 기능에서 필요한 것만 적었다).
 */
@Composable
fun ShopperApplyScreen(onBack: () -> Unit, onApply: () -> Unit = {}, applied: Boolean = false) {
    Column(Modifier.fillMaxSize().background(BcColor.Background).navigationBarsPadding()) {
        DetailTopAppBar("쇼퍼 지원하기", onBack, actions = { BcRoleBadge(true, Modifier.padding(end = BcSpace.md.dp)) })
        Column(Modifier.weight(1f)) {
            AuthBody {
                Text("BigCart 쇼퍼가 되어\n장보기를 대신해 주세요", style = BcType.title20, color = BcColor.Navy)
                Text("회원권 없는 고객의 주문을 받아 창고형 매장에서 장을 보고 문 앞·픽업존으로 전달해요.", style = BcType.body14Regular, color = BcColor.NeutralText)
                Spacer(Modifier.height(BcSpace.sm.dp))
                ApplySection(
                    "지원 자격",
                    listOf(
                        BcIcons.store to "코스트코 대구점·대구혁신도시점으로 이동할 수 있어요",
                        BcIcons.nfc to "NFC·카메라가 되는 휴대폰이 있어요(픽업존 인증·영수증 촬영)",
                        BcIcons.location to "매장 도착 확인을 위해 위치 권한을 허용할 수 있어요",
                    ),
                )
                ApplySection(
                    "준비할 것",
                    listOf(
                        BcIcons.shield to "본인 확인 서류",
                        BcIcons.receipt to "정산 받을 계좌",
                    ),
                )
                NoticeCard("관리자 승인 후 주문을 받을 수 있어요", "승인 전에 로그인하면 \"인증 대기 중\" 화면이 보여요.", NoticeTone.Info, icon = BcIcons.clock)
                if (applied) NoticeCard("지원서 접수는 준비 중이에요", "접수가 열리면 이 화면에서 바로 지원할 수 있어요.", NoticeTone.Neutral)
            }
        }
        BottomActionBar { BcButton("지원하기", onApply, Modifier.fillMaxWidth(), enabled = !applied) }
    }
}

@Composable
private fun ApplySection(title: String, rows: List<Pair<androidx.compose.ui.graphics.vector.ImageVector, String>>) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface).padding(BcSpace.md.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Text(title, style = BcType.body15Medium, color = BcColor.Navy)
        rows.forEach { (icon, text) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                Icon(icon, null, tint = BcColor.Primary, modifier = Modifier.size(18.dp))
                Text(text, style = BcType.body14Regular, color = BcColor.Text)
            }
        }
    }
}
