package com.bigcart.customer

import androidx.lifecycle.SavedStateHandle
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.FindEmailResponse
import com.bigcart.core.network.dto.LoginResponse
import com.bigcart.core.network.dto.PhoneRule
import com.bigcart.core.network.dto.Role
import com.bigcart.core.network.dto.SignupRequest
import com.bigcart.customer.data.repository.AuthRepository
import com.bigcart.customer.data.repository.RoleMismatchException
import com.bigcart.customer.ui.auth.FindIdViewModel
import com.bigcart.customer.ui.auth.FindPasswordStep
import com.bigcart.customer.ui.auth.FindPasswordViewModel
import com.bigcart.customer.ui.auth.LoginViewModel
import com.bigcart.customer.ui.auth.NICKNAME_LENGTH_MESSAGE
import com.bigcart.customer.ui.auth.PostcodeResult
import com.bigcart.customer.ui.auth.SignupViewModel
import kotlinx.coroutines.test.TestScope
import com.bigcart.customer.ui.auth.formatRemaining
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 로그인(자동 로그인·고객/쇼퍼 탭)과 아이디·비밀번호 찾기 버튼 흐름. 판단은 저장소(서버) 응답을 그대로 따른다. */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthFlowViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repo = RecordingAuth()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    // ---------- 로그인 ----------

    @Test fun `자동 로그인은 기본으로 켜져 있고 끄면 저장소에 false 로 넘긴다`() = runTest(dispatcher) {
        val vm = LoginViewModel(repo)
        assertTrue(vm.state.value.autoLogin)
        vm.onEmail("bigcart@gmail.com"); vm.onPassword("bigcart1"); vm.onAutoLogin(false)
        vm.login(); advanceUntilIdle()
        assertEquals(false, repo.lastAutoLogin)
        assertEquals(Role.CUSTOMER, repo.lastExpectedRole)
        assertNotNull(vm.state.value.result)
    }

    @Test fun `쇼퍼 탭에서 고객 계정이면 로그인하지 않고 고객 탭을 안내한다`() = runTest(dispatcher) {
        val vm = LoginViewModel(repo)
        vm.onRole(Role.SHOPPER)
        vm.onEmail("bigcart@gmail.com"); vm.onPassword("bigcart1")
        vm.login(); advanceUntilIdle()
        assertNull(vm.state.value.result)
        assertEquals("고객 계정이에요. 고객 회원 탭에서 로그인해 주세요.", vm.state.value.error)
    }

    @Test fun `고객 탭에서 쇼퍼 계정이면 쇼퍼 탭을 안내한다`() = runTest(dispatcher) {
        val vm = LoginViewModel(repo)
        vm.onEmail("shopper@gmail.com"); vm.onPassword("bigcart1")
        vm.login(); advanceUntilIdle()
        assertNull(vm.state.value.result)
        assertEquals("쇼퍼 계정이에요. 쇼퍼 회원 탭에서 로그인해 주세요.", vm.state.value.error)
    }

    @Test fun `빈 칸이면 저장소를 부르지 않는다`() = runTest(dispatcher) {
        val vm = LoginViewModel(repo)
        vm.login(); advanceUntilIdle()
        assertNull(repo.lastExpectedRole)
        assertNotNull(vm.state.value.error)
    }

    // ---------- 회원가입 주소 ----------

    @Test fun `우편번호 서비스에서 주소를 다시 고르면 상세 주소를 비운다`() {
        val vm = SignupViewModel(repo)
        vm.onAddressSelected(PostcodeResult("41585", "대구 북구 대학로 80"))
        vm.onAddressDetail("101호")
        assertEquals("101호", vm.state.value.addressDetail)
        vm.onAddressSelected(PostcodeResult("13529", "경기 성남시 분당구 판교역로 166"))
        assertEquals("13529", vm.state.value.zonecode)
        assertEquals("경기 성남시 분당구 판교역로 166", vm.state.value.address)
        assertEquals("", vm.state.value.addressDetail)
    }

    // ---------- 아이디 찾기 ----------

    private fun findId(shopper: Boolean = false) = FindIdViewModel(SavedStateHandle(mapOf("shopper" to shopper)), repo)

    @Test fun `아이디 찾기 성공이면 서버가 가린 이메일을 그대로 보여 준다`() = runTest(dispatcher) {
        val vm = findId(shopper = true)
        assertTrue(vm.shopper)
        vm.onName("김빅카"); vm.onPhone("010-1234-5678")
        assertEquals("01012345678", vm.state.value.phone)
        vm.find(); advanceUntilIdle()
        assertEquals("bi***@gmail.com", vm.state.value.result?.maskedEmail)
    }

    @Test fun `일치하는 회원이 없으면 회원 없음 상태, 다시 입력하면 입력 화면`() = runTest(dispatcher) {
        val vm = findId()
        vm.onName("김빅카"); vm.onPhone("01012340000")
        vm.find(); advanceUntilIdle()
        assertTrue(vm.state.value.notFound)
        vm.retry()
        assertFalse(vm.state.value.notFound)
        assertEquals("01012340000", vm.state.value.phone)
    }

    @Test fun `휴대폰 번호가 짧으면 요청하지 않는다`() = runTest(dispatcher) {
        val vm = findId()
        vm.onName("김빅카"); vm.onPhone("0101234")
        vm.find(); advanceUntilIdle()
        assertNull(vm.state.value.result)
        assertNotNull(vm.state.value.error)
    }

    // ---------- 비밀번호 찾기 ----------

    private fun findPw() = FindPasswordViewModel(SavedStateHandle(mapOf("shopper" to false)), repo)

    @Test fun `인증번호 요청부터 새 비밀번호 변경까지 단계가 넘어간다`() = runTest(dispatcher) {
        val vm = findPw()
        vm.onEmail("bigcart@gmail.com"); vm.onName("김빅카")
        vm.requestCode(); runCurrent()
        assertEquals(FindPasswordStep.Code, vm.state.value.step)
        assertEquals(180, vm.state.value.remainingSeconds)
        advanceTimeBy(5_001); runCurrent()
        assertEquals(175, vm.state.value.remainingSeconds)

        vm.onCode("12-34-56")
        vm.verify(); runCurrent()
        assertEquals(FindPasswordStep.Reset, vm.state.value.step)

        vm.onNewPassword("bigcart12"); vm.onConfirmPassword("bigcart1")
        assertTrue(vm.state.value.passwordMismatch)
        assertFalse(vm.state.value.canReset)
        vm.onConfirmPassword("bigcart12")
        vm.resetPassword(); advanceUntilIdle()
        assertEquals(FindPasswordStep.Done, vm.state.value.step)
        assertEquals("bigcart12", repo.lastNewPassword)
    }

    @Test fun `틀린 인증번호는 오류만 보이고 단계는 그대로`() = runTest(dispatcher) {
        val vm = findPw()
        vm.onEmail("bigcart@gmail.com"); vm.onName("김빅카")
        vm.requestCode(); runCurrent()
        vm.onCode("111111"); vm.verify(); runCurrent()
        assertEquals(FindPasswordStep.Code, vm.state.value.step)
        assertEquals(ApiErrorCode.INVALID_VERIFICATION_CODE.message, vm.state.value.error)
    }

    @Test fun `시간이 다 지나면 확인을 막고 다시 받으면 3분부터`() = runTest(dispatcher) {
        val vm = findPw()
        vm.onEmail("bigcart@gmail.com"); vm.onName("김빅카")
        vm.requestCode(); runCurrent()
        advanceTimeBy(180_001); runCurrent()
        assertTrue(vm.state.value.expired)
        vm.onCode("123456"); vm.verify(); runCurrent()
        assertEquals(FindPasswordStep.Code, vm.state.value.step)
        assertEquals(ApiErrorCode.VERIFICATION_CODE_EXPIRED.message, vm.state.value.error)

        vm.requestCode(); runCurrent()
        assertEquals(180, vm.state.value.remainingSeconds)
        assertEquals("인증번호를 다시 보냈어요.", vm.state.value.info)
        assertEquals("", vm.state.value.code)
    }

    // ---------- 회원가입 닉네임 ----------

    private fun TestScope.filledSignup(): SignupViewModel {
        val vm = SignupViewModel(repo)
        vm.onEmail("new@bigcart.com"); vm.checkEmail(); advanceUntilIdle()
        vm.onPassword("password1"); vm.onName("홍길동"); vm.onPhone("01012345678")
        return vm
    }

    @Test fun `닉네임 확인은 앞뒤 공백을 빼고 서버에 묻고 결과를 표시한다`() = runTest(dispatcher) {
        val vm = filledSignup()
        vm.onNickname("  장보기왕 "); vm.checkNickname(); advanceUntilIdle()
        assertEquals(true, vm.state.value.nicknameAvailable)
        vm.onNickname("빅카트"); vm.checkNickname(); advanceUntilIdle()
        assertEquals(false, vm.state.value.nicknameAvailable)
    }

    @Test fun `닉네임 글자 수가 안 맞으면 서버에 묻지 않는다`() = runTest(dispatcher) {
        val vm = filledSignup()
        vm.onNickname("가"); vm.checkNickname(); advanceUntilIdle()
        assertEquals(0, repo.nicknameChecks)
        assertEquals(NICKNAME_LENGTH_MESSAGE, vm.state.value.nicknameError)
        vm.onNickname("가".repeat(21)); vm.checkNickname(); advanceUntilIdle()
        assertEquals(0, repo.nicknameChecks)
    }

    @Test fun `비속어 닉네임은 서버 문구를 닉네임 칸에 보여 준다`() = runTest(dispatcher) {
        val vm = filledSignup()
        vm.onNickname("바보야"); vm.checkNickname(); advanceUntilIdle()
        assertNull(vm.state.value.nicknameAvailable)
        assertEquals(ApiErrorCode.NICKNAME_NOT_ALLOWED.message, vm.state.value.nicknameError)
        vm.onNickname("장보기왕")
        assertNull(vm.state.value.nicknameError)
    }

    @Test fun `닉네임을 입력하고 확인하지 않으면 가입하지 않는다`() = runTest(dispatcher) {
        val vm = filledSignup()
        vm.onNickname("장보기왕"); vm.signup(); advanceUntilIdle()
        assertNull(repo.lastSignup)
        assertEquals("닉네임 중복 확인을 해 주세요.", vm.state.value.error)
    }

    @Test fun `확인한 닉네임은 공백을 빼고 가입 요청에 담는다`() = runTest(dispatcher) {
        val vm = filledSignup()
        vm.onNickname(" 장보기왕 "); vm.checkNickname(); advanceUntilIdle()
        vm.signup(); advanceUntilIdle()
        assertEquals("장보기왕", repo.lastSignup?.nickname)
        assertTrue(vm.state.value.done)
    }

    @Test fun `휴대폰 번호 형식이 아니면 서버에 보내지 않고 이유를 알려 준다`() = runTest(dispatcher) {
        val vm = filledSignup()
        listOf("없음", "1234", "02-123-4567").forEach { phone ->
            vm.onPhone(phone); vm.signup(); advanceUntilIdle()
            assertNull(phone, repo.lastSignup)
            assertEquals(phone, PhoneRule.MESSAGE, vm.state.value.error)
        }
        vm.onPhone(" 010-1234-5678 "); vm.signup(); advanceUntilIdle()
        assertEquals("010-1234-5678", repo.lastSignup?.phone)
        assertTrue(vm.state.value.done)
    }

    @Test fun `닉네임 없이도 가입할 수 있다`() = runTest(dispatcher) {
        val vm = filledSignup()
        vm.signup(); advanceUntilIdle()
        assertNotNull(repo.lastSignup)
        assertNull(repo.lastSignup?.nickname)
        assertTrue(vm.state.value.done)
    }

    @Test fun `가입 때 닉네임이 겹치면 사용 중으로 바꾸고 가입을 끝내지 않는다`() = runTest(dispatcher) {
        val vm = filledSignup()
        vm.onNickname("장보기왕"); vm.checkNickname(); advanceUntilIdle()
        repo.signupError = ApiErrorCode.NICKNAME_DUPLICATED
        vm.signup(); advanceUntilIdle()
        assertEquals(false, vm.state.value.nicknameAvailable)
        assertFalse(vm.state.value.done)
        assertFalse(vm.state.value.loading)
    }

    @Test fun `남은 시간 표시`() {
        assertEquals("3:00", formatRemaining(180))
        assertEquals("0:09", formatRemaining(9))
        assertEquals("0:00", formatRemaining(-3))
    }

    /** 가짜 저장소와 같은 규칙(shopper* = 쇼퍼, 0000 끝 = 회원 없음, 123456 만 통과)으로 응답하고 받은 값을 기록한다. */
    private class RecordingAuth : AuthRepository {
        var lastAutoLogin: Boolean? = null
        var lastExpectedRole: Role? = null
        var lastNewPassword: String? = null
        var lastSignup: SignupRequest? = null
        var nicknameChecks = 0
        /** 가입 때 서버가 돌려줄 오류(확인 뒤 다른 사람이 먼저 쓴 경우 등). */
        var signupError: ApiErrorCode? = null

        override suspend fun signup(request: SignupRequest): Result<Unit> {
            lastSignup = request
            return signupError?.let { Result.failure(ApiException(it)) } ?: Result.success(Unit)
        }
        override suspend fun isEmailAvailable(email: String) = Result.success(true)
        /** 서버 흉내: "빅카트"는 이미 사용 중, "바보"가 들어 있으면 비속어. */
        override suspend fun isNicknameAvailable(nickname: String): Result<Boolean> {
            nicknameChecks++
            if ("바보" in nickname) return Result.failure(ApiException(ApiErrorCode.NICKNAME_NOT_ALLOWED))
            if (nickname.length !in 2..20) return Result.failure(ApiException(ApiErrorCode.INVALID_INPUT))
            return Result.success(nickname != "빅카트")
        }
        override suspend fun login(email: String, password: String, autoLogin: Boolean, expectedRole: Role?): Result<LoginResponse> {
            lastAutoLogin = autoLogin; lastExpectedRole = expectedRole
            val role = if (email.startsWith("shopper")) Role.SHOPPER else Role.CUSTOMER
            if (expectedRole != null && expectedRole != role) return Result.failure(RoleMismatchException(role))
            return Result.success(LoginResponse("t", role))
        }
        override suspend fun logout() = Result.success(Unit)
        override suspend fun findEmail(name: String, phone: String): Result<FindEmailResponse> =
            if (phone.endsWith("0000")) Result.failure(ApiException(ApiErrorCode.MEMBER_NOT_FOUND))
            else Result.success(FindEmailResponse("bi***@gmail.com", "2026-12-11"))
        override suspend fun requestPasswordResetCode(email: String, name: String) = Result.success(180)
        override suspend fun verifyPasswordResetCode(email: String, code: String): Result<String> =
            if (code == "123456") Result.success("token") else Result.failure(ApiException(ApiErrorCode.INVALID_VERIFICATION_CODE))
        override suspend fun resetPassword(resetToken: String, newPassword: String): Result<Unit> {
            lastNewPassword = newPassword
            return Result.success(Unit)
        }
    }
}
