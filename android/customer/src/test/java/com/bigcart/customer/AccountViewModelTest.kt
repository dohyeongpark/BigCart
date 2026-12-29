package com.bigcart.customer

import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.FindEmailResponse
import com.bigcart.core.network.dto.LoginResponse
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.NicknameRule
import com.bigcart.core.network.dto.NotificationDto
import com.bigcart.core.network.dto.PhoneRule
import com.bigcart.core.network.dto.Role
import com.bigcart.core.network.dto.SignupRequest
import com.bigcart.customer.data.repository.AuthRepository
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.ui.auth.NICKNAME_LENGTH_MESSAGE
import com.bigcart.customer.ui.auth.SignupViewModel
import com.bigcart.customer.ui.mypage.NAME_LENGTH_MESSAGE
import com.bigcart.customer.ui.mypage.NAME_REQUIRED_MESSAGE
import com.bigcart.customer.ui.mypage.NicknameEditViewModel
import com.bigcart.customer.ui.mypage.PASSWORD_REQUIRED_MESSAGE
import com.bigcart.customer.ui.mypage.PROFILE_INVALID_MESSAGE
import com.bigcart.customer.ui.mypage.ProfileEditViewModel
import com.bigcart.customer.ui.mypage.WithdrawViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 내 정보 수정·회원 탈퇴 화면과, 닉네임 화면들이 보내기 전에 거르는 글자. */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val me = MemberDto(7, "minji@bigcart.com", "김민지", "010-1234-5678", Role.CUSTOMER, nickname = "장보기왕")

    // ---------------- 내 정보 수정 ----------------

    @Test fun `지금 이름과 휴대폰 번호를 채워서 보여 주고 이메일은 보여 주기만 한다`() = runTest(dispatcher) {
        val vm = ProfileEditViewModel(Members(me)); advanceUntilIdle()
        val s = vm.state.value
        assertFalse(s.loading)
        assertEquals(listOf("minji@bigcart.com", "김민지", "010-1234-5678"), listOf(s.email, s.name, s.phone))
    }

    @Test fun `고친 값을 앞뒤 빈칸 없이 보내고 저장되면 끝난다`() = runTest(dispatcher) {
        val members = Members(me)
        val vm = ProfileEditViewModel(members); advanceUntilIdle()
        vm.onName("  김민서 "); vm.onPhone(" 01099990000 ")
        vm.save(); advanceUntilIdle()
        assertEquals(listOf("김민서" to "01099990000"), members.updates)
        assertTrue(vm.state.value.done)
        assertNull(vm.state.value.error)
    }

    @Test fun `이름이 비었거나 길거나 휴대폰 번호 형식이 틀리면 서버에 보내지 않는다`() = runTest(dispatcher) {
        val members = Members(me)
        val vm = ProfileEditViewModel(members); advanceUntilIdle()
        vm.onName("   "); vm.onPhone("010-12")
        vm.save(); advanceUntilIdle()
        assertEquals(NAME_REQUIRED_MESSAGE, vm.state.value.nameError)
        assertEquals(PhoneRule.MESSAGE, vm.state.value.phoneError)

        vm.onName("가".repeat(51)); vm.onPhone("010-1234-5678")
        vm.save(); advanceUntilIdle()
        assertEquals(NAME_LENGTH_MESSAGE, vm.state.value.nameError)
        assertNull(vm.state.value.phoneError)

        assertTrue(members.updates.isEmpty())
        assertFalse(vm.state.value.done)
        // 고쳐 쓰면 그 칸의 안내가 사라진다.
        vm.onName("김민서")
        assertNull(vm.state.value.nameError)
    }

    @Test fun `서버가 형식 오류로 거절하면 다시 확인하라고 알리고 화면에 남는다`() = runTest(dispatcher) {
        val members = Members(me, update = Result.failure(ApiException(ApiErrorCode.INVALID_INPUT)))
        val vm = ProfileEditViewModel(members); advanceUntilIdle()
        vm.onName("탈퇴한 회원")
        vm.save(); advanceUntilIdle()
        assertEquals(PROFILE_INVALID_MESSAGE, vm.state.value.error)
        assertFalse(vm.state.value.done)
        assertFalse(vm.state.value.saving)

        members.update = Result.failure(ApiException(ApiErrorCode.NETWORK))
        vm.save(); advanceUntilIdle()
        assertEquals(ApiErrorCode.NETWORK.message, vm.state.value.error)
    }

    @Test fun `내 정보를 못 읽었으면 저장하지 않고 다시 읽을 수 있다`() = runTest(dispatcher) {
        val members = Members(me).apply { get = Result.failure(ApiException(ApiErrorCode.NETWORK)) }
        val vm = ProfileEditViewModel(members); advanceUntilIdle()
        assertEquals(ApiErrorCode.NETWORK.message, vm.state.value.loadError)
        vm.save(); advanceUntilIdle()
        assertTrue("빈 값으로 덮어쓰지 않는다", members.updates.isEmpty())

        members.get = Result.success(me)
        vm.load(); advanceUntilIdle()
        assertNull(vm.state.value.loadError)
        assertEquals("김민지", vm.state.value.name)
    }

    @Test fun `저장하는 동안 다시 눌러도 한 번만 보낸다`() = runTest(dispatcher) {
        val members = Members(me)
        val vm = ProfileEditViewModel(members); advanceUntilIdle()
        vm.save(); vm.save(); vm.save()
        advanceUntilIdle()
        assertEquals(1, members.updates.size)
    }

    // ---------------- 회원 탈퇴 ----------------

    @Test fun `비밀번호를 적지 않으면 확인 창을 띄우지 않는다`() = runTest(dispatcher) {
        val auth = Auth()
        val vm = WithdrawViewModel(auth)
        vm.askConfirm()
        assertFalse(vm.state.value.confirming)
        assertEquals(PASSWORD_REQUIRED_MESSAGE, vm.state.value.passwordError)
        vm.onPassword("   "); vm.askConfirm()
        assertFalse(vm.state.value.confirming)
        advanceUntilIdle()
        assertTrue(auth.withdrawals.isEmpty())
    }

    @Test fun `확인 창에서 탈퇴하기를 눌러야 서버에 보낸다`() = runTest(dispatcher) {
        val auth = Auth()
        val vm = WithdrawViewModel(auth)
        vm.onPassword("password-1")
        vm.withdraw(); advanceUntilIdle()
        assertTrue("확인 창을 거치지 않으면 보내지 않는다", auth.withdrawals.isEmpty())

        vm.askConfirm()
        assertTrue(vm.state.value.confirming)
        advanceUntilIdle()
        assertTrue("확인 창을 띄운 것만으로는 보내지 않는다", auth.withdrawals.isEmpty())

        vm.dismissConfirm()
        assertFalse(vm.state.value.confirming)
        vm.withdraw(); advanceUntilIdle()
        assertTrue("취소하면 보내지 않는다", auth.withdrawals.isEmpty())

        vm.askConfirm(); vm.withdraw(); advanceUntilIdle()
        assertEquals(listOf("password-1"), auth.withdrawals)
        assertTrue(vm.state.value.done)
        assertFalse(vm.state.value.confirming)
    }

    @Test fun `비밀번호가 틀리면 안내하고 화면에 남아 다시 할 수 있다`() = runTest(dispatcher) {
        val auth = Auth(withdraw = Result.failure(ApiException(ApiErrorCode.INVALID_PASSWORD)))
        val vm = WithdrawViewModel(auth)
        vm.onPassword("wrong"); vm.askConfirm(); vm.withdraw(); advanceUntilIdle()
        assertEquals("비밀번호가 맞지 않아요.", vm.state.value.passwordError)
        assertNull("비밀번호 칸에만 안내한다", vm.state.value.error)
        assertFalse(vm.state.value.done)
        assertFalse(vm.state.value.submitting)

        // 다시 적으면 안내가 사라지고, 맞으면 탈퇴한다.
        vm.onPassword("password-1")
        assertNull(vm.state.value.passwordError)
        auth.withdraw = Result.success(Unit)
        vm.askConfirm(); vm.withdraw(); advanceUntilIdle()
        assertTrue(vm.state.value.done)
        assertEquals(listOf("wrong", "password-1"), auth.withdrawals)
    }

    @Test fun `끝나지 않은 주문이 있거나 여러 번 틀렸으면 그 이유를 보여 준다`() = runTest(dispatcher) {
        for (code in listOf(ApiErrorCode.WITHDRAWAL_BLOCKED, ApiErrorCode.TOO_MANY_REQUESTS, ApiErrorCode.NETWORK)) {
            val vm = WithdrawViewModel(Auth(withdraw = Result.failure(ApiException(code))))
            vm.onPassword("password-1"); vm.askConfirm(); vm.withdraw(); advanceUntilIdle()
            assertEquals(code.message, vm.state.value.error)
            assertNull("비밀번호가 틀린 것이 아니다", vm.state.value.passwordError)
            assertFalse(vm.state.value.done)
        }
    }

    @Test fun `탈퇴를 보내는 동안과 끝난 뒤에는 다시 보내지 않는다`() = runTest(dispatcher) {
        val auth = Auth()
        val vm = WithdrawViewModel(auth)
        vm.onPassword("password-1"); vm.askConfirm()
        vm.withdraw(); vm.withdraw()
        vm.askConfirm(); vm.withdraw()
        advanceUntilIdle()
        vm.askConfirm(); vm.withdraw(); advanceUntilIdle()
        assertEquals(1, auth.withdrawals.size)
    }

    // ---------------- 닉네임: 보내기 전에 거르는 글자 ----------------

    @Test fun `닉네임 변경은 줄바꿈이나 보이지 않는 글자가 있으면 서버에 묻지 않고 안내한다`() = runTest(dispatcher) {
        val auth = Auth()
        val members = Members(me)
        val vm = NicknameEditViewModel(members, auth); advanceUntilIdle()
        for (nickname in listOf("장보기\u200B왕", "장보기\n왕", "장보기\u202E왕")) {
            vm.onInput(nickname)
            vm.check(); advanceUntilIdle()
            assertEquals(NicknameRule.CHARACTER_MESSAGE, vm.state.value.error)
            vm.save(); advanceUntilIdle()
            assertEquals(NicknameRule.CHARACTER_MESSAGE, vm.state.value.error)
        }
        assertTrue(auth.nicknameChecks.isEmpty())
        assertTrue(members.nicknames.isEmpty())
    }

    @Test fun `서버가 글자 때문에 거절하면 글자 수 안내가 아니라 글자 안내를 보여 준다`() = runTest(dispatcher) {
        val auth = Auth(nickname = Result.failure(ApiException(ApiErrorCode.INVALID_INPUT)))
        val vm = NicknameEditViewModel(Members(me), auth); advanceUntilIdle()
        // 앱은 거르지 못하고 서버만 거르는 글자(겹쳐 쌓은 결합 문자).
        vm.onInput("a\u0301\u0301\u0301\u0301b")
        vm.check(); advanceUntilIdle()
        assertEquals(1, auth.nicknameChecks.size)
        assertEquals(NicknameRule.CHARACTER_MESSAGE, vm.state.value.error)

        // 글자 수가 틀리면 전처럼 앱이 먼저 글자 수를 안내한다.
        vm.onInput("가")
        vm.check(); advanceUntilIdle()
        assertEquals(NICKNAME_LENGTH_MESSAGE, vm.state.value.error)
        assertEquals(1, auth.nicknameChecks.size)
    }

    @Test fun `가입 화면의 닉네임 확인도 같은 글자를 먼저 거른다`() = runTest(dispatcher) {
        val auth = Auth()
        val vm = SignupViewModel(auth)
        vm.onNickname("장보기\u3164왕")
        vm.checkNickname(); advanceUntilIdle()
        assertEquals(NicknameRule.CHARACTER_MESSAGE, vm.state.value.nicknameError)
        assertNull(vm.state.value.nicknameAvailable)
        assertTrue(auth.nicknameChecks.isEmpty())

        vm.onNickname("장보기왕")
        vm.checkNickname(); advanceUntilIdle()
        assertEquals(listOf("장보기왕"), auth.nicknameChecks)
        assertEquals(true, vm.state.value.nicknameAvailable)
        assertNull(vm.state.value.nicknameError)
    }

    private class Members(private val me: MemberDto, var update: Result<MemberDto>? = null) : MemberRepository {
        var get: Result<MemberDto> = Result.success(me)
        val updates = mutableListOf<Pair<String, String>>()
        val nicknames = mutableListOf<String>()
        override suspend fun getMe() = get
        override suspend fun updateMe(name: String, phone: String): Result<MemberDto> {
            updates += name to phone
            kotlinx.coroutines.yield()
            return update ?: Result.success(me.copy(name = name, phone = phone))
        }
        override suspend fun updateNickname(nickname: String): Result<Unit> { nicknames += nickname; return Result.success(Unit) }
        override suspend fun getNotifications(): Result<List<NotificationDto>> = Result.success(emptyList())
        override suspend fun markAllNotificationsRead(): Result<Unit> = Result.success(Unit)
        override suspend fun deleteNotification(notificationId: Long): Result<Unit> = Result.success(Unit)
        override suspend fun registerFcmToken(token: String): Result<Unit> = Result.success(Unit)
    }

    private class Auth(var withdraw: Result<Unit> = Result.success(Unit), var nickname: Result<Boolean> = Result.success(true)) : AuthRepository {
        val withdrawals = mutableListOf<String>()
        val nicknameChecks = mutableListOf<String>()
        override suspend fun withdraw(password: String): Result<Unit> {
            withdrawals += password
            kotlinx.coroutines.yield()
            return withdraw
        }
        override suspend fun isNicknameAvailable(nickname: String): Result<Boolean> { nicknameChecks += nickname; return this.nickname }
        override suspend fun signup(request: SignupRequest): Result<Unit> = error("부르면 안 됨")
        override suspend fun isEmailAvailable(email: String): Result<Boolean> = error("부르면 안 됨")
        override suspend fun login(email: String, password: String, autoLogin: Boolean, expectedRole: Role?): Result<LoginResponse> = error("부르면 안 됨")
        override suspend fun logout(): Result<Unit> = error("부르면 안 됨")
        override suspend fun findEmail(name: String, phone: String): Result<FindEmailResponse> = error("부르면 안 됨")
        override suspend fun requestPasswordResetCode(email: String, name: String): Result<Int> = error("부르면 안 됨")
        override suspend fun verifyPasswordResetCode(email: String, code: String): Result<String> = error("부르면 안 됨")
        override suspend fun resetPassword(resetToken: String, newPassword: String): Result<Unit> = error("부르면 안 됨")
    }
}
