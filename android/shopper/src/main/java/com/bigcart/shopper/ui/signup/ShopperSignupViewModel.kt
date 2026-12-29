package com.bigcart.shopper.ui.signup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.NicknameRule
import com.bigcart.core.network.dto.PhoneRule
import com.bigcart.core.network.dto.Role
import com.bigcart.core.network.dto.SignupRequest
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.data.repository.ShopperSignupRepository
import com.bigcart.shopper.membership.CardPhoto
import com.bigcart.shopper.membership.CardReadResult
import com.bigcart.shopper.membership.CardStep
import com.bigcart.shopper.membership.MembershipCardReader
import com.bigcart.shopper.membership.VerifiedCard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/*
 * 쇼퍼 회원가입(시안 01_Shopper_Membership_Registration): 회원 정보 입력 → 멤버십 카드 촬영·기기 OCR 확인 → 가입하기.
 * 서버에는 가입 전 인증 요청 API 가 없어서 "인증하기"는 기기 안 확인(카드 이름 = 입력한 이름)이고,
 * 가입하기를 눌러야 가입 → 쇼퍼 로그인 → 카드 사진 업로드가 차례로 서버에 간다.
 */

/** 이메일·닉네임 중복 확인 결과. [Invalid] 는 칸 아래에 보여 줄 문구. */
sealed interface FieldCheck {
    data object Unchecked : FieldCheck
    data object Checking : FieldCheck
    data object Available : FieldCheck
    data object Taken : FieldCheck
    data class Invalid(val message: String) : FieldCheck
}

data class SignupForm(
    val email: String = "",
    val password: String = "",
    val name: String = "",
    val phone: String = "",
    val nickname: String = "",
    val emailCheck: FieldCheck = FieldCheck.Unchecked,
    val nicknameCheck: FieldCheck = FieldCheck.Unchecked,
)

sealed interface SignupPage {
    data object Form : SignupPage
    data class Capture(val step: CardStep) : SignupPage
    /** 가입 → 로그인 → 사진 업로드 진행 중. */
    data object Registering : SignupPage
    data class RegisterFailed(val message: String) : SignupPage
    /** 가입 신청이 끝났다. 화면은 바로 로그인으로 떠난다. */
    data object Completed : SignupPage
}

data class SignupState(
    val form: SignupForm = SignupForm(),
    val verified: VerifiedCard? = null,
    val page: SignupPage = SignupPage.Form,
    val formError: String? = null,
) {
    /** 카드 이름과 비교할 이름이 있어야 촬영할 수 있다. */
    val canCapture: Boolean get() = form.name.isNotBlank()

    val canRegister: Boolean get() = page != SignupPage.Registering &&
        form.email.isNotBlank() && form.emailCheck == FieldCheck.Available &&
        form.password.length in PASSWORD_LENGTH &&
        form.name.isNotBlank() && PhoneRule.isValid(form.phone) &&
        NicknameRule.isValidLength(form.nickname) && form.nicknameCheck == FieldCheck.Available &&
        verified != null
}

/** 서버 SignupRequest 비밀번호 규칙(8~64자). */
val PASSWORD_LENGTH = 8..64
const val NICKNAME_LENGTH_MESSAGE = "닉네임은 ${NicknameRule.MIN_LENGTH}~${NicknameRule.MAX_LENGTH}자로 입력해 주세요."

@HiltViewModel
class ShopperSignupViewModel @Inject constructor(
    private val auth: ShopperSignupRepository,
    private val shopper: ShopperRepository,
    private val cardReader: MembershipCardReader,
) : ViewModel() {
    private val _state = MutableStateFlow(SignupState())
    val state = _state.asStateFlow()

    private var readJob: Job? = null

    // ---------------- 회원 정보 ----------------

    fun onEmail(v: String) = editForm { it.copy(email = v, emailCheck = FieldCheck.Unchecked) }
    fun onPassword(v: String) = editForm { it.copy(password = v) }
    fun onPhone(v: String) = editForm { it.copy(phone = v) }
    fun onNickname(v: String) = editForm { it.copy(nickname = v, nicknameCheck = FieldCheck.Unchecked) }

    /** 카드 확인은 이 이름과 비교한 결과라서 이름을 바꾸면 확인한 카드를 지운다. */
    fun onName(v: String) = _state.update { it.copy(form = it.form.copy(name = v), verified = null, formError = null) }

    private fun editForm(change: (SignupForm) -> SignupForm) = _state.update { it.copy(form = change(it.form), formError = null) }

    fun checkEmail() {
        val form = _state.value.form
        val email = form.email.trim()
        if (email.isEmpty() || form.emailCheck == FieldCheck.Checking) return
        _state.update { it.copy(form = it.form.copy(emailCheck = FieldCheck.Checking)) }
        viewModelScope.launch {
            val result = auth.isEmailAvailable(email).fold(
                onSuccess = { if (it) FieldCheck.Available else FieldCheck.Taken },
                onFailure = { FieldCheck.Invalid(it.userMessage()) },
            )
            // 확인하는 동안 이메일을 고쳤으면 옛 결과는 버린다.
            _state.update { s -> if (s.form.email.trim() == email) s.copy(form = s.form.copy(emailCheck = result)) else s }
        }
    }

    /** 글자 수와 쓸 수 없는 글자(줄바꿈, 보이지 않는 글자)는 앱에서 먼저 보고, 비속어·중복은 서버가 판단한다. */
    fun checkNickname() {
        val form = _state.value.form
        val nickname = form.nickname.trim()
        if (nickname.isEmpty() || form.nicknameCheck == FieldCheck.Checking) return
        if (!NicknameRule.isValidLength(nickname)) {
            _state.update { it.copy(form = it.form.copy(nicknameCheck = FieldCheck.Invalid(NICKNAME_LENGTH_MESSAGE))) }
            return
        }
        if (NicknameRule.hasBlockedCharacter(nickname)) {
            _state.update { it.copy(form = it.form.copy(nicknameCheck = FieldCheck.Invalid(NicknameRule.CHARACTER_MESSAGE))) }
            return
        }
        _state.update { it.copy(form = it.form.copy(nicknameCheck = FieldCheck.Checking)) }
        viewModelScope.launch {
            val result = auth.isNicknameAvailable(nickname).fold(
                onSuccess = { if (it) FieldCheck.Available else FieldCheck.Taken },
                onFailure = {
                    FieldCheck.Invalid(
                        if (it.apiCode() == ApiErrorCode.INVALID_INPUT) NicknameRule.invalidMessage(nickname, NICKNAME_LENGTH_MESSAGE)
                        else it.userMessage(),
                    )
                },
            )
            _state.update { s -> if (s.form.nickname.trim() == nickname) s.copy(form = s.form.copy(nicknameCheck = result)) else s }
        }
    }

    // ---------------- 카드 촬영 ----------------

    fun openCamera() = _state.update { if (it.page == SignupPage.Form && it.canCapture) it.copy(page = SignupPage.Capture(CardStep.Camera)) else it }

    /** 촬영이 끝나기 전에 화면을 벗어났으면 사진을 버린다. */
    fun onPhotoTaken(jpeg: ByteArray) = _state.update {
        if (it.step == CardStep.Camera) it.copy(page = SignupPage.Capture(CardStep.Preview(CardPhoto(jpeg)))) else it
    }

    fun readCard() {
        val preview = _state.value.step as? CardStep.Preview ?: return
        val reading = CardStep.Reading(preview.photo)
        _state.update { it.copy(page = SignupPage.Capture(reading)) }
        readJob = viewModelScope.launch {
            val next = when (val r = cardReader.read(preview.photo, _state.value.form.name)) {
                is CardReadResult.Readable -> CardStep.Review(preview.photo, r.card)
                is CardReadResult.Unreadable -> CardStep.Unreadable(preview.photo, r.reason)
            }
            // 읽는 동안 뒤로 갔으면 결과를 버린다.
            _state.update { if (it.step == reading) it.copy(page = SignupPage.Capture(next)) else it }
        }
    }

    /** 다시 촬영: 찍은 사진과 읽은 값을 모두 지운다(확인한 카드 포함). */
    fun retake() = _state.update { it.retaken() }

    private fun SignupState.retaken(): SignupState = when (step) {
        is CardStep.Preview, is CardStep.Review, is CardStep.Unreadable -> copy(page = SignupPage.Capture(CardStep.Camera), verified = null)
        else -> this
    }

    /** 인증하기: 읽은 값을 확인한 카드를 들고 적던 입력 화면으로 돌아간다. 서버 전송은 가입하기 때 한다. */
    fun verify() = _state.update {
        val review = it.step as? CardStep.Review ?: return@update it
        it.copy(verified = VerifiedCard(review.photo, review.card), page = SignupPage.Form)
    }

    /** 가입 실패 화면의 "회원 정보 다시 보기": 확인한 카드의 읽은 값을 다시 보여 준다. */
    fun reviewCard() = _state.update { it.reviewing() }

    private fun SignupState.reviewing(): SignupState {
        val card = verified ?: return copy(page = SignupPage.Form)
        return copy(page = SignupPage.Capture(CardStep.Review(card.photo, card.card)))
    }

    /**
     * 시스템 뒤로·상단 화살표. 이 화면을 떠나야 하면 false 를 돌려준다(입력 화면 → 이전 화면, 가입 완료 → 로그인).
     * 가입 요청 중에는 무시한다.
     */
    fun back(): Boolean {
        val s = _state.value
        val next = when (val page = s.page) {
            SignupPage.Form, SignupPage.Completed -> return false
            SignupPage.Registering -> return true
            is SignupPage.RegisterFailed -> s.reviewing()
            is SignupPage.Capture -> when (val step = page.step) {
                CardStep.Camera -> s.copy(page = SignupPage.Form)
                is CardStep.Reading -> {
                    readJob?.cancel()
                    s.copy(page = SignupPage.Capture(CardStep.Preview(step.photo)))
                }
                is CardStep.Preview, is CardStep.Review, is CardStep.Unreadable -> s.retaken()
            }
        }
        _state.value = next
        return true
    }

    // ---------------- 가입하기 ----------------

    /** 가입하기·다시 시도. 진행 중에 다시 눌러도 새로 시작하지 않는다. */
    fun register() {
        val s = _state.value
        val card = s.verified
        if (!s.canRegister || card == null) return
        _state.value = s.copy(page = SignupPage.Registering, formError = null)
        viewModelScope.launch {
            val outcome = registerChain(s.form, card)
            _state.update { it.after(outcome) }
        }
    }

    /**
     * 가입 → 쇼퍼 로그인 → 카드 사진 업로드. 진행 기록 없이 서버 상태에서 이어 가므로 몇 번을 다시 해도 같은 끝에 닿는다.
     * 앞선 시도가 계정을 만들었으면 가입은 EMAIL_DUPLICATED 가 되고 같은 비밀번호로 로그인해 이어 간다.
     * 사진이 이미 올라가 있으면 업로드는 INVALID_STATUS(심사 대기·승인 상태)라서 완료로 본다.
     * TODO(B-서버): 가입 전 인증 요청(영수증) API가 생기면 인증하기에서 바로 보내고 가입 때 영수증을 넘긴다. TODO(명세 9장)
     */
    private suspend fun registerChain(form: SignupForm, card: VerifiedCard): RegisterOutcome {
        val email = form.email.trim()
        val request = SignupRequest(email, form.password, form.name.trim(), form.phone.trim(), role = Role.SHOPPER, nickname = form.nickname.trim())
        val signupError = auth.signup(request).exceptionOrNull()
        val duplicated = signupError?.apiCode() == ApiErrorCode.EMAIL_DUPLICATED
        if (signupError != null && !duplicated) {
            return when (signupError.apiCode()) {
                ApiErrorCode.NICKNAME_DUPLICATED -> RegisterOutcome.FixForm(nicknameCheck = FieldCheck.Taken)
                ApiErrorCode.NICKNAME_NOT_ALLOWED -> RegisterOutcome.FixForm(nicknameCheck = FieldCheck.Invalid(signupError.userMessage()))
                ApiErrorCode.INVALID_INPUT -> RegisterOutcome.FixForm(formError = signupError.userMessage())
                else -> RegisterOutcome.Failed(signupError.userMessage())
            }
        }
        auth.login(email, form.password).onFailure {
            // 이미 있는 이메일인데 이 비밀번호로 들어갈 수 없으면 다른 사람의 계정이다.
            return if (duplicated && !it.isTransient()) RegisterOutcome.FixForm(emailCheck = FieldCheck.Taken) else RegisterOutcome.Failed(it.userMessage())
        }
        shopper.submitMembership(card.photo.jpeg).onFailure {
            if (it.apiCode() != ApiErrorCode.INVALID_STATUS) return RegisterOutcome.Failed(it.userMessage())
        }
        return RegisterOutcome.Completed
    }

    private fun SignupState.after(outcome: RegisterOutcome): SignupState = when (outcome) {
        RegisterOutcome.Completed -> copy(page = SignupPage.Completed)
        is RegisterOutcome.Failed -> copy(page = SignupPage.RegisterFailed(outcome.message))
        is RegisterOutcome.FixForm -> copy(
            page = SignupPage.Form,
            form = form.copy(emailCheck = outcome.emailCheck ?: form.emailCheck, nicknameCheck = outcome.nicknameCheck ?: form.nicknameCheck),
            formError = outcome.formError,
        )
    }
}

private sealed interface RegisterOutcome {
    data object Completed : RegisterOutcome
    data class Failed(val message: String) : RegisterOutcome
    /** 입력 화면으로 돌아가 고칠 칸을 알려 준다. */
    data class FixForm(val emailCheck: FieldCheck? = null, val nicknameCheck: FieldCheck? = null, val formError: String? = null) : RegisterOutcome
}

private val SignupState.step: CardStep? get() = (page as? SignupPage.Capture)?.step

private fun Throwable.apiCode(): ApiErrorCode? = (this as? ApiException)?.code
private fun Throwable.userMessage(): String = apiCode()?.message ?: ApiErrorCode.UNKNOWN.message

/** 다시 시도하면 될 수 있는 실패(연결·서버 오류). 계정이 남의 것인지 판단할 근거가 아니다. */
private fun Throwable.isTransient(): Boolean = apiCode() in setOf(ApiErrorCode.NETWORK, ApiErrorCode.INTERNAL_ERROR, ApiErrorCode.UNKNOWN)
