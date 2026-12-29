package com.bigcart.customer.ui.mypage

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcTextField
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.PhoneRule
import com.bigcart.customer.data.repository.AuthRepository
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.ui.auth.userMessage
import com.bigcart.customer.ui.groupbuy.SplitConfirmDialog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

// ---------------- 내 정보 수정 ----------------

/** 이름 길이 상한. 서버 MemberUpdateRequestDto 와 같다. */
internal const val NAME_MAX_LENGTH = 50
internal const val NAME_REQUIRED_MESSAGE = "이름을 입력해 주세요."
internal const val NAME_LENGTH_MESSAGE = "이름은 ${NAME_MAX_LENGTH}자까지 쓸 수 있어요."
/** 서버가 형식 오류(INVALID_INPUT)로 거절했을 때. 어느 칸인지는 서버 문구에 섞여 있어 화면에 쓰지 않는다. */
internal const val PROFILE_INVALID_MESSAGE = "이름과 휴대폰 번호를 다시 확인해 주세요."

data class ProfileEditUiState(
    val loading: Boolean = true,
    /** 내 정보를 못 불러왔을 때. 지금 값을 모르면 고치지 않는다. */
    val loadError: String? = null,
    /** 보여 주기만 한다. 이메일은 바꿀 수 없다. */
    val email: String = "",
    val name: String = "",
    val phone: String = "",
    val nameError: String? = null,
    val phoneError: String? = null,
    /** 저장하다가 난 오류. */
    val error: String? = null,
    val saving: Boolean = false,
    val done: Boolean = false,
)

/** 내 정보 수정(PUT /api/members/me): 이름과 휴대폰 번호. 고객과 쇼퍼가 같이 쓴다. */
@HiltViewModel
class ProfileEditViewModel @Inject constructor(private val members: MemberRepository) : ViewModel() {
    private val _state = MutableStateFlow(ProfileEditUiState())
    val state = _state.asStateFlow()

    init { load() }

    fun load() {
        _state.update { it.copy(loading = true, loadError = null) }
        viewModelScope.launch {
            members.getMe()
                .onSuccess { m -> _state.update { it.copy(loading = false, email = m.email, name = m.name, phone = m.phone) } }
                .onFailure { e -> _state.update { it.copy(loading = false, loadError = e.userMessage()) } }
        }
    }

    fun onName(v: String) = _state.update { it.copy(name = v, nameError = null, error = null) }
    fun onPhone(v: String) = _state.update { it.copy(phone = v, phoneError = null, error = null) }

    /** 형식은 앱에서 먼저 본다(가입 화면과 같은 규칙). 맞으면 서버에 보내고, 저장되면 [ProfileEditUiState.done]. */
    fun save() {
        val s = _state.value
        if (s.saving || s.loading || s.loadError != null) return
        val name = s.name.trim()
        val phone = s.phone.trim()
        val nameError = when {
            name.isEmpty() -> NAME_REQUIRED_MESSAGE
            name.length > NAME_MAX_LENGTH -> NAME_LENGTH_MESSAGE
            else -> null
        }
        val phoneError = if (PhoneRule.isValid(phone)) null else PhoneRule.MESSAGE
        if (nameError != null || phoneError != null) {
            _state.update { it.copy(nameError = nameError, phoneError = phoneError) }
            return
        }
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            members.updateMe(name, phone)
                .onSuccess { _state.update { it.copy(saving = false, done = true) } }
                .onFailure { e ->
                    val invalid = (e as? ApiException)?.code == ApiErrorCode.INVALID_INPUT
                    _state.update { it.copy(saving = false, error = if (invalid) PROFILE_INVALID_MESSAGE else e.userMessage()) }
                }
        }
    }
}

/** 내 정보 수정. 저장하면 마이 탭으로 돌아간다. 아래의 "회원 탈퇴"로 탈퇴 화면을 연다. */
@Composable
fun ProfileEditScreen(onBack: () -> Unit, onWithdraw: () -> Unit, vm: ProfileEditViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(s.done) {
        if (s.done) {
            Toast.makeText(context, "내 정보를 고쳤어요.", Toast.LENGTH_SHORT).show()
            onBack()
        }
    }
    ProfileEditContent(s, onBack, onName = vm::onName, onPhone = vm::onPhone, onSave = vm::save, onRetry = vm::load, onWithdraw = onWithdraw)
}

/** 상태 없는 본문(미리보기·스냅샷용). */
@Composable
fun ProfileEditContent(
    s: ProfileEditUiState,
    onBack: () -> Unit,
    onName: (String) -> Unit,
    onPhone: (String) -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit,
    onWithdraw: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(BcColor.Background).imePadding()) {
        DetailTopAppBar("내 정보 수정", onBack)
        when {
            s.loading -> LoadingBox()
            s.loadError != null -> ContentState(BcIcons.warning, "내 정보를 불러오지 못했어요", s.loadError, "다시 시도", onRetry)
            else -> {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(BcSpace.lg.dp),
                    verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                        Text("이메일", style = BcType.caption12, color = BcColor.Sub)
                        Text(s.email, style = BcType.body15Medium, color = BcColor.Text)
                        Text("이메일은 바꿀 수 없어요.", style = BcType.caption12, color = BcColor.Sub)
                    }
                    BcTextField(s.name, onName, "이름", isError = s.nameError != null, supportingText = s.nameError)
                    BcTextField(
                        s.phone, onPhone, "휴대폰 번호", keyboardType = KeyboardType.Phone,
                        isError = s.phoneError != null, supportingText = s.phoneError,
                    )
                    if (s.error != null) Text(s.error, style = BcType.caption12, color = BcColor.ErrorText)
                    BcButton("회원 탈퇴", onWithdraw, type = BcButtonType.Text)
                }
                BottomActionBar {
                    BcButton(if (s.saving) "저장 중..." else "저장", onSave, Modifier.fillMaxWidth(), enabled = !s.saving)
                }
            }
        }
    }
}

// ---------------- 회원 탈퇴 ----------------

internal const val PASSWORD_REQUIRED_MESSAGE = "비밀번호를 입력해 주세요."

data class WithdrawUiState(
    val password: String = "",
    /** 비밀번호 칸의 안내(비었음, 틀림). */
    val passwordError: String? = null,
    /** 비밀번호와 상관없이 탈퇴하지 못한 이유(끝나지 않은 주문, 시도 횟수, 연결 오류). */
    val error: String? = null,
    /** "정말 탈퇴할까요?" 확인 창이 떠 있다. */
    val confirming: Boolean = false,
    val submitting: Boolean = false,
    /** 탈퇴가 끝났다. 화면이 시작 화면으로 보낸다. */
    val done: Boolean = false,
)

/**
 * 회원 탈퇴(POST /api/auth/withdraw). 비밀번호를 다시 받고, 확인 창에서 한 번 더 물은 뒤에 보낸다.
 * 탈퇴할 수 있는지(끝나지 않은 주문, 모집 중인 소분 방)는 서버가 판단한다.
 */
@HiltViewModel
class WithdrawViewModel @Inject constructor(private val auth: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(WithdrawUiState())
    val state = _state.asStateFlow()

    fun onPassword(v: String) = _state.update { it.copy(password = v, passwordError = null, error = null) }

    /** [탈퇴하기] 버튼. 비밀번호를 적었을 때만 확인 창을 띄운다. 여기서는 서버에 아무것도 보내지 않는다. */
    fun askConfirm() {
        val s = _state.value
        if (s.submitting || s.done) return
        if (s.password.isBlank()) {
            _state.update { it.copy(passwordError = PASSWORD_REQUIRED_MESSAGE, error = null) }
            return
        }
        _state.update { it.copy(confirming = true, passwordError = null, error = null) }
    }

    fun dismissConfirm() = _state.update { it.copy(confirming = false) }

    /** 확인 창의 [탈퇴하기]. 성공하면 저장소가 이 기기의 세션과 장바구니 사본을 지운다. */
    fun withdraw() {
        val s = _state.value
        if (!s.confirming || s.submitting || s.done) return
        _state.update { it.copy(confirming = false, submitting = true, passwordError = null, error = null) }
        viewModelScope.launch {
            auth.withdraw(s.password)
                .onSuccess { _state.update { it.copy(submitting = false, done = true) } }
                .onFailure { e ->
                    val wrongPassword = (e as? ApiException)?.code == ApiErrorCode.INVALID_PASSWORD
                    _state.update {
                        if (wrongPassword) it.copy(submitting = false, passwordError = e.userMessage())
                        else it.copy(submitting = false, error = e.userMessage())
                    }
                }
        }
    }
}

/** 회원 탈퇴. 끝나면 [onWithdrawn] 으로 시작 화면에 보낸다. */
@Composable
fun WithdrawScreen(onBack: () -> Unit, onWithdrawn: () -> Unit, vm: WithdrawViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(s.done) {
        if (s.done) {
            Toast.makeText(context, "회원 탈퇴가 끝났어요.", Toast.LENGTH_SHORT).show()
            onWithdrawn()
        }
    }
    WithdrawContent(s, onBack, onPassword = vm::onPassword, onSubmit = vm::askConfirm, onDismiss = vm::dismissConfirm, onConfirm = vm::withdraw)
}

/** 상태 없는 본문(미리보기·스냅샷용). */
@Composable
fun WithdrawContent(
    s: WithdrawUiState,
    onBack: () -> Unit,
    onPassword: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(BcColor.Background).imePadding()) {
        DetailTopAppBar("회원 탈퇴", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        ) {
            NoticeCard("탈퇴하면 되돌릴 수 없어요", tone = NoticeTone.Error, icon = BcIcons.warning) {
                Column(verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                    WITHDRAW_POINTS.forEach { Text(it, style = BcType.caption12, color = BcColor.Text) }
                }
            }
            Text("본인 확인을 위해 비밀번호를 다시 입력해 주세요.", style = BcType.body14Regular, color = BcColor.Sub)
            BcTextField(s.password, onPassword, "비밀번호", password = true, isError = s.passwordError != null, supportingText = s.passwordError)
            if (s.error != null) Text(s.error, style = BcType.caption12, color = BcColor.ErrorText)
        }
        BottomActionBar {
            BcButton(
                if (s.submitting) "탈퇴하는 중..." else "탈퇴하기", onSubmit, Modifier.fillMaxWidth(),
                type = BcButtonType.Danger, enabled = !s.submitting && !s.done,
            )
        }
    }
    if (s.confirming) {
        SplitConfirmDialog("정말 탈퇴할까요?", "탈퇴한 계정과 지워진 정보는 되돌릴 수 없어요.", "탈퇴하기", danger = true, onDismiss, onConfirm)
    }
}

/** 탈퇴하면 서버가 하는 일. 서버 동작과 다르게 적지 않는다. */
private val WITHDRAW_POINTS = listOf(
    "이름·휴대폰 번호·닉네임·프로필 사진과 저장한 배송지·장바구니·찜·알림이 지워져요.",
    "주문 기록(배송 주소 포함)과 내가 쓴 상품평은 남고, 이름은 '탈퇴한 회원'으로 보여요.",
    "끝나지 않은 주문이나 모집 중인 소분 방이 있으면 탈퇴할 수 없어요.",
    "같은 이메일로 다시 가입할 수 있지만 스탬프와 주문 내역은 이어지지 않아요.",
)

@Preview(showBackground = true)
@Composable
private fun ProfileEditPreview() = BigCartTheme {
    ProfileEditContent(ProfileEditUiState(loading = false, email = "minji@bigcart.com", name = "김민지", phone = "010-1234-5678"), {}, {}, {}, {}, {}, {})
}

@Preview(showBackground = true)
@Composable
private fun ProfileEditErrorPreview() = BigCartTheme {
    ProfileEditContent(
        ProfileEditUiState(loading = false, email = "minji@bigcart.com", name = "", phone = "0101234", nameError = NAME_REQUIRED_MESSAGE, phoneError = PhoneRule.MESSAGE),
        {}, {}, {}, {}, {}, {},
    )
}

@Preview(showBackground = true)
@Composable
private fun ProfileEditLoadingPreview() = BigCartTheme { ProfileEditContent(ProfileEditUiState(), {}, {}, {}, {}, {}, {}) }

@Preview(showBackground = true)
@Composable
private fun ProfileEditLoadErrorPreview() = BigCartTheme {
    ProfileEditContent(ProfileEditUiState(loading = false, loadError = "네트워크 연결을 확인해 주세요."), {}, {}, {}, {}, {}, {})
}

@Preview(showBackground = true)
@Composable
private fun WithdrawPreview() = BigCartTheme { WithdrawContent(WithdrawUiState(password = "password1"), {}, {}, {}, {}, {}) }

@Preview(showBackground = true)
@Composable
private fun WithdrawErrorPreview() = BigCartTheme {
    WithdrawContent(WithdrawUiState(password = "wrong", passwordError = ApiErrorCode.INVALID_PASSWORD.message), {}, {}, {}, {}, {})
}

@Preview(showBackground = true)
@Composable
private fun WithdrawBlockedPreview() = BigCartTheme {
    WithdrawContent(WithdrawUiState(password = "password1", error = ApiErrorCode.WITHDRAWAL_BLOCKED.message), {}, {}, {}, {}, {})
}
