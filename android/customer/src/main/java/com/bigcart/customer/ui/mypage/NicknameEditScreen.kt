package com.bigcart.customer.ui.mypage

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.NicknameRule
import com.bigcart.customer.data.repository.AuthRepository
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.ui.auth.NICKNAME_LENGTH_MESSAGE
import com.bigcart.customer.ui.auth.nicknameMessage
import com.bigcart.customer.ui.auth.userMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class NicknameEditUiState(
    val loading: Boolean = true,
    /** 내 정보를 못 불러왔을 때. 지금 닉네임을 모르면 바꾸지 않는다. */
    val loadError: String? = null,
    /** 지금 쓰는 닉네임(없으면 null). */
    val current: String? = null,
    val input: String = "",
    /** null = 확인 전, true = 사용 가능, false = 중복 */
    val available: Boolean? = null,
    val error: String? = null,
    val saving: Boolean = false,
    val done: Boolean = false,
) {
    /** 그대로이거나 대소문자만 바꾼 경우. 확인 API 는 내 닉네임도 "사용 중"이라고 답하므로 확인을 건너뛴다(SCRUM-64). */
    val sameAsCurrent: Boolean get() = current != null && input.trim().equals(current, ignoreCase = true)
}

@HiltViewModel
class NicknameEditViewModel @Inject constructor(
    private val members: MemberRepository,
    private val auth: AuthRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(NicknameEditUiState())
    val state = _state.asStateFlow()

    init { load() }

    fun load() {
        _state.update { it.copy(loading = true, loadError = null) }
        viewModelScope.launch {
            members.getMe()
                .onSuccess { m -> _state.update { it.copy(loading = false, current = m.nickname, input = m.nickname.orEmpty()) } }
                .onFailure { e -> _state.update { it.copy(loading = false, loadError = e.userMessage()) } }
        }
    }

    fun onInput(v: String) = _state.update { it.copy(input = v, available = null, error = null) }

    /** "중복 확인" 버튼. 글자 수와 쓸 수 없는 글자(줄바꿈, 보이지 않는 글자)만 앱에서 보고 비속어·중복은 서버가 판단한다. */
    fun check() {
        val s = _state.value
        val nickname = s.input.trim()
        if (nickname.isEmpty() || s.sameAsCurrent || !valid(nickname)) return
        viewModelScope.launch {
            val result = auth.isNicknameAvailable(nickname)
            // 확인하는 사이에 글자를 바꿨으면 앞 결과는 버린다.
            if (_state.value.input.trim() != nickname) return@launch
            result
                .onSuccess { ok -> _state.update { it.copy(available = ok, error = null) } }
                .onFailure { e -> _state.update { it.copy(available = null, error = e.nicknameMessage(nickname)) } }
        }
    }

    fun save() {
        val s = _state.value
        val nickname = s.input.trim()
        if (s.saving || !valid(nickname)) return
        if (!s.sameAsCurrent && s.available != true) {
            _state.update { it.copy(error = "닉네임 중복 확인을 해 주세요.") }; return
        }
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            members.updateNickname(nickname)
                .onSuccess { _state.update { it.copy(saving = false, done = true) } }
                .onFailure { e ->
                    // 확인 뒤에 다른 사람이 먼저 쓴 경우는 중복 안내로 보여 준다.
                    val duplicated = (e as? ApiException)?.code == ApiErrorCode.NICKNAME_DUPLICATED
                    _state.update {
                        it.copy(saving = false, available = if (duplicated) false else null, error = if (duplicated) null else e.nicknameMessage(nickname))
                    }
                }
        }
    }

    /** 앱이 먼저 보는 규칙(글자 수, 쓸 수 없는 글자). 어기면 안내를 띄우고 서버에 보내지 않는다. */
    private fun valid(nickname: String): Boolean {
        val message = when {
            !NicknameRule.isValidLength(nickname) -> NICKNAME_LENGTH_MESSAGE
            NicknameRule.hasBlockedCharacter(nickname) -> NicknameRule.CHARACTER_MESSAGE
            else -> return true
        }
        _state.update { it.copy(available = null, error = message) }
        return false
    }
}

/** 닉네임 설정·변경. 저장하면 마이 탭으로 돌아간다. */
@Composable
fun NicknameEditScreen(onBack: () -> Unit, vm: NicknameEditViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.done) { if (s.done) onBack() }
    NicknameEditContent(s, onBack, onInput = vm::onInput, onCheck = vm::check, onSave = vm::save, onRetry = vm::load)
}

/** 상태 없는 본문(미리보기·스냅샷용). */
@Composable
fun NicknameEditContent(
    s: NicknameEditUiState,
    onBack: () -> Unit,
    onInput: (String) -> Unit,
    onCheck: () -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(BcColor.Background).imePadding()) {
        DetailTopAppBar(if (s.current == null) "닉네임 설정" else "닉네임 변경", onBack)
        when {
            s.loading -> LoadingBox()
            s.loadError != null -> ContentState(BcIcons.warning, "내 정보를 불러오지 못했어요", s.loadError, "다시 시도", onRetry)
            else -> {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(BcSpace.lg.dp),
                    verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
                ) {
                    Text("상품평에 이름 대신 보이는 이름이에요.", style = BcType.body14Regular, color = BcColor.Sub)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                        BcTextField(s.input, onInput, "닉네임 (2~20자)", Modifier.weight(1f))
                        BcButton("중복 확인", onCheck, type = BcButtonType.Secondary, enabled = s.input.isNotBlank() && !s.sameAsCurrent)
                    }
                    when {
                        s.error != null -> Text(s.error, style = BcType.caption12, color = BcColor.ErrorText)
                        s.available == true -> Text("사용할 수 있는 닉네임이에요.", style = BcType.caption12, color = BcColor.SuccessText)
                        s.available == false -> Text("이미 사용 중인 닉네임이에요.", style = BcType.caption12, color = BcColor.ErrorText)
                    }
                }
                BottomActionBar {
                    BcButton(if (s.saving) "저장 중..." else "저장", onSave, Modifier.fillMaxWidth(), enabled = !s.saving && s.input.isNotBlank())
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun NicknameEditPreview() = BigCartTheme {
    NicknameEditContent(NicknameEditUiState(loading = false, current = "장보기왕", input = "대구장보기", available = true), {}, {}, {}, {}, {})
}
