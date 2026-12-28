package com.bigcart.shopper

import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.LoginResponse
import com.bigcart.core.network.dto.MembershipStatusDto
import com.bigcart.core.network.dto.Role
import com.bigcart.core.network.dto.SignupRequest
import com.bigcart.shopper.data.fake.FakeShopperRepository
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.data.repository.ShopperSignupRepository
import com.bigcart.shopper.membership.CardPhoto
import com.bigcart.shopper.membership.CardStep
import com.bigcart.shopper.membership.MembershipCardReader
import com.bigcart.shopper.membership.ReadCard
import com.bigcart.shopper.membership.VerifiedCard
import com.bigcart.shopper.receipt.MemberNumber
import com.bigcart.shopper.receipt.OcrFragment
import com.bigcart.shopper.receipt.ReceiptReader
import com.bigcart.shopper.ui.signup.FieldCheck
import com.bigcart.shopper.ui.signup.NICKNAME_LENGTH_MESSAGE
import com.bigcart.shopper.ui.signup.ShopperSignupViewModel
import com.bigcart.shopper.ui.signup.SignupForm
import com.bigcart.shopper.ui.signup.SignupPage
import com.bigcart.shopper.ui.signup.SignupState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 쇼퍼 회원가입: 입력 → 카드 촬영·기기 확인 → 가입하기(가입 → 쇼퍼 로그인 → 사진 업로드).
 * 가짜 서버는 계정을 기억해서 실제 서버처럼 중복 가입·로그인·중복 업로드를 판단한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShopperSignupViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    // ---------------- 가입하기 ----------------

    @Test fun `가입하기는 입력한 값과 쇼퍼 역할로 가입을 요청한다`() = runTest(dispatcher) {
        val server = FakeServer()
        val vm = readyVm(server)
        vm.register(); advanceUntilIdle()

        assertEquals(SignupRequest(EMAIL, PASSWORD, NAME, PHONE, role = Role.SHOPPER, nickname = NICKNAME), server.signupRequests.single())
    }

    @Test fun `가입 다음 쇼퍼 로그인 다음 확인한 카드 사진을 올리고 완료된다`() = runTest(dispatcher) {
        val server = FakeServer()
        val vm = readyVm(server)
        vm.register(); advanceUntilIdle()

        assertEquals(listOf("signup", "login", "upload"), server.calls)
        assertArrayEquals(PHOTO, server.photos.getValue(EMAIL))
        assertEquals(SignupPage.Completed, vm.state.value.page)
    }

    @Test fun `사진 업로드가 한 번 끊겨도 다시 시도하면 계정 하나와 사진 하나로 끝난다`() = runTest(dispatcher) {
        val server = FakeServer().apply { uploadNetworkFailures = 1 }
        val vm = readyVm(server)
        vm.register(); advanceUntilIdle()
        assertEquals(SignupPage.RegisterFailed(ApiErrorCode.NETWORK.message), vm.state.value.page)

        vm.register(); advanceUntilIdle() // 다시 시도

        assertEquals(SignupPage.Completed, vm.state.value.page)
        assertEquals(1, server.accounts.size)
        assertEquals(1, server.photos.size)
    }

    @Test fun `가입이 서버에 저장됐는데 응답을 못 받아도 다시 시도하면 같은 계정으로 이어서 끝난다`() = runTest(dispatcher) {
        val server = FakeServer().apply { lostSignupResponses = 1 }
        val vm = readyVm(server)
        vm.register(); advanceUntilIdle()
        assertTrue(vm.state.value.page is SignupPage.RegisterFailed)
        assertEquals(1, server.accounts.size) // 계정은 이미 만들어졌다

        vm.register(); advanceUntilIdle()

        assertEquals(SignupPage.Completed, vm.state.value.page)
        assertEquals(1, server.accounts.size)
        assertArrayEquals(PHOTO, server.photos.getValue(EMAIL))
    }

    @Test fun `확인한 뒤 다른 사람이 같은 이메일로 먼저 가입했으면 입력 화면에서 이메일 중복을 알린다`() = runTest(dispatcher) {
        val server = FakeServer()
        val vm = readyVm(server)
        server.accounts[EMAIL] = SignupRequest(EMAIL, "someone-else-1", "김다른", "010-1111-2222", role = Role.SHOPPER)

        vm.register(); advanceUntilIdle()

        val s = vm.state.value
        assertEquals(SignupPage.Form, s.page)
        assertEquals(FieldCheck.Taken, s.form.emailCheck)
        assertTrue(server.photos.isEmpty())
        assertFalse("upload" in server.calls)
    }

    @Test fun `닉네임 중복과 금지어는 닉네임 칸으로 돌려보내고 로그인하지 않는다`() = runTest(dispatcher) {
        val taken = FakeServer()
        val vm = readyVm(taken)
        taken.accounts["other@example.com"] = SignupRequest("other@example.com", "password-2", "김다른", "010-1", role = Role.SHOPPER, nickname = NICKNAME)
        vm.register(); advanceUntilIdle()
        assertEquals(SignupPage.Form, vm.state.value.page)
        assertEquals(FieldCheck.Taken, vm.state.value.form.nicknameCheck)
        assertEquals(listOf("signup"), taken.calls)

        val banned = FakeServer().apply { signupRejections += ApiErrorCode.NICKNAME_NOT_ALLOWED }
        val vm2 = readyVm(banned)
        vm2.register(); advanceUntilIdle()
        assertEquals(SignupPage.Form, vm2.state.value.page)
        assertEquals(FieldCheck.Invalid(ApiErrorCode.NICKNAME_NOT_ALLOWED.message), vm2.state.value.form.nicknameCheck)
        assertEquals(listOf("signup"), banned.calls)
    }

    @Test fun `입력값 오류는 입력 화면에 안내한다`() = runTest(dispatcher) {
        val server = FakeServer().apply { signupRejections += ApiErrorCode.INVALID_INPUT }
        val vm = readyVm(server)
        vm.register(); advanceUntilIdle()

        assertEquals(SignupPage.Form, vm.state.value.page)
        assertEquals(ApiErrorCode.INVALID_INPUT.message, vm.state.value.formError)
        assertEquals(listOf("signup"), server.calls)
    }

    @Test fun `사진이 이미 심사 중이라 업로드가 거절되면 가입 완료로 본다`() = runTest(dispatcher) {
        val server = FakeServer().apply { uploadRejections += ApiErrorCode.INVALID_STATUS }
        val vm = readyVm(server)
        vm.register(); advanceUntilIdle()

        assertEquals(SignupPage.Completed, vm.state.value.page)
    }

    @Test fun `가입 요청이 연결 오류면 실패 화면을 보여 주고 다시 시도하면 처음부터 다시 한다`() = runTest(dispatcher) {
        val server = FakeServer().apply { signupNetworkFailures = 1 }
        val vm = readyVm(server)
        vm.register(); advanceUntilIdle()
        assertEquals(SignupPage.RegisterFailed(ApiErrorCode.NETWORK.message), vm.state.value.page)
        assertTrue(server.accounts.isEmpty())

        vm.register(); advanceUntilIdle()

        assertEquals(SignupPage.Completed, vm.state.value.page)
        assertEquals(listOf("signup", "signup", "login", "upload"), server.calls)
    }

    @Test fun `가입 요청 중에 가입하기를 또 눌러도 한 번만 보낸다`() = runTest(dispatcher) {
        val server = FakeServer()
        val vm = readyVm(server)
        vm.register()
        vm.register()
        advanceUntilIdle()

        assertEquals(1, server.signupRequests.size)
        assertEquals(listOf("signup", "login", "upload"), server.calls)
    }

    // ---------------- 가입 조건 ----------------

    @Test fun `가입하기는 모든 조건을 채워야 켜진다`() {
        val ready = SignupState(
            form = SignupForm(EMAIL, PASSWORD, NAME, PHONE, NICKNAME, FieldCheck.Available, FieldCheck.Available),
            verified = VerifiedCard(CardPhoto(PHOTO), ReadCard(NAME, MemberNumber("912345678901"))),
        )
        assertTrue(ready.canRegister)

        val missing = mapOf(
            "이메일 없음" to ready.copy(form = ready.form.copy(email = " ")),
            "이메일 확인 전" to ready.copy(form = ready.form.copy(emailCheck = FieldCheck.Unchecked)),
            "이메일 확인 중" to ready.copy(form = ready.form.copy(emailCheck = FieldCheck.Checking)),
            "이메일 중복" to ready.copy(form = ready.form.copy(emailCheck = FieldCheck.Taken)),
            "비밀번호 7자" to ready.copy(form = ready.form.copy(password = "a".repeat(7))),
            "비밀번호 65자" to ready.copy(form = ready.form.copy(password = "a".repeat(65))),
            "이름 없음" to ready.copy(form = ready.form.copy(name = " ")),
            "휴대폰 없음" to ready.copy(form = ready.form.copy(phone = "")),
            "휴대폰 번호 형식 아님" to ready.copy(form = ready.form.copy(phone = "010-1")),
            "닉네임 1자" to ready.copy(form = ready.form.copy(nickname = "서")),
            "닉네임 확인 전" to ready.copy(form = ready.form.copy(nicknameCheck = FieldCheck.Unchecked)),
            "닉네임 금지어" to ready.copy(form = ready.form.copy(nicknameCheck = FieldCheck.Invalid("x"))),
            "카드 확인 전" to ready.copy(verified = null),
            "가입 요청 중" to ready.copy(page = SignupPage.Registering),
        )
        missing.forEach { (why, state) -> assertFalse(why, state.canRegister) }
        assertTrue("다시 시도는 가능", ready.copy(page = SignupPage.RegisterFailed("x")).canRegister)
    }

    @Test fun `이름을 고치면 확인한 카드가 지워지고 이메일과 닉네임을 고치면 다시 확인해야 한다`() = runTest(dispatcher) {
        val vm = readyVm(FakeServer())
        assertTrue(vm.state.value.canRegister)

        vm.onName("이서준")
        assertNull(vm.state.value.verified)

        vm.onEmail("new@example.com")
        assertEquals(FieldCheck.Unchecked, vm.state.value.form.emailCheck)
        vm.onNickname("새닉네임")
        assertEquals(FieldCheck.Unchecked, vm.state.value.form.nicknameCheck)
    }

    @Test fun `중복 확인은 서버 답을 칸에 보여 주고 닉네임 글자 수는 앱이 먼저 본다`() = runTest(dispatcher) {
        val server = FakeServer()
        server.accounts[EMAIL] = SignupRequest(EMAIL, "password-1", "김다른", "010-1", role = Role.CUSTOMER, nickname = "있는닉")
        val vm = signupVm(server)
        vm.onEmail(EMAIL); vm.checkEmail(); advanceUntilIdle()
        assertEquals(FieldCheck.Taken, vm.state.value.form.emailCheck)

        vm.onNickname("서"); vm.checkNickname(); advanceUntilIdle()
        assertEquals(FieldCheck.Invalid(NICKNAME_LENGTH_MESSAGE), vm.state.value.form.nicknameCheck)
        vm.onNickname("있는닉"); vm.checkNickname(); advanceUntilIdle()
        assertEquals(FieldCheck.Taken, vm.state.value.form.nicknameCheck)
        vm.onNickname("바보쇼퍼"); vm.checkNickname(); advanceUntilIdle()
        assertEquals(FieldCheck.Invalid(ApiErrorCode.NICKNAME_NOT_ALLOWED.message), vm.state.value.form.nicknameCheck)
    }

    // ---------------- 카드 촬영 ----------------

    @Test fun `이름을 넣어야 카드를 찍을 수 있다`() = runTest(dispatcher) {
        val vm = signupVm(FakeServer())
        vm.openCamera()
        assertEquals(SignupPage.Form, vm.state.value.page)
        vm.onName(NAME); vm.openCamera()
        assertEquals(SignupPage.Capture(CardStep.Camera), vm.state.value.page)
    }

    @Test fun `카드 이름이 다르면 읽지 못한 이유를 보여 주고 다시 찍으면 사진과 읽은 값이 사라진다`() = runTest(dispatcher) {
        val vm = signupVm(FakeServer(), ocr = backOf("박다른"))
        vm.onName(NAME); vm.openCamera(); vm.onPhotoTaken(PHOTO); vm.readCard(); advanceUntilIdle()
        val unreadable = vm.state.value.step as CardStep.Unreadable
        assertEquals("카드의 이름이 가입한 회원 이름과 달라요. 본인 카드만 인증할 수 있어요.", unreadable.reason)

        vm.retake()
        assertEquals(CardStep.Camera, vm.state.value.step)

        vm.onPhotoTaken(PHOTO); vm.readCard(); advanceUntilIdle()
        assertTrue(vm.state.value.step is CardStep.Unreadable)
        assertTrue(vm.back())
        assertEquals("뒤로도 다시 촬영과 같다", CardStep.Camera, vm.state.value.step)
    }

    @Test fun `가입 실패 뒤 확인한 카드를 다시 보다가 다시 찍으면 확인한 카드도 지운다`() = runTest(dispatcher) {
        val vm = readyVm(FakeServer().apply { uploadNetworkFailures = 1 })
        vm.register(); advanceUntilIdle()
        vm.reviewCard() // 실패 화면의 "회원 정보 다시 보기"
        assertArrayEquals(PHOTO, (vm.state.value.step as CardStep.Review).photo.jpeg)

        vm.retake()
        assertEquals(CardStep.Camera, vm.state.value.step)
        assertNull(vm.state.value.verified)
        assertFalse(vm.state.value.canRegister)
    }

    @Test fun `뒤로 가기는 단계마다 정해진 화면으로 간다`() = runTest(dispatcher) {
        val vm = signupVm(FakeServer())
        assertFalse("입력 화면은 화면을 떠난다", vm.back())

        vm.onName(NAME); vm.openCamera()
        assertTrue(vm.back()); assertEquals(SignupPage.Form, vm.state.value.page)

        vm.openCamera(); vm.onPhotoTaken(PHOTO)
        assertTrue(vm.back()); assertEquals(CardStep.Camera, vm.state.value.step)

        vm.onPhotoTaken(PHOTO); vm.readCard()
        val photo = (vm.state.value.step as CardStep.Reading).photo
        assertTrue(vm.back())
        assertEquals(CardStep.Preview(photo), vm.state.value.step)
        advanceUntilIdle()
        assertEquals("읽기를 취소했으니 결과가 들어오지 않는다", CardStep.Preview(photo), vm.state.value.step)

        vm.readCard(); advanceUntilIdle()
        assertTrue(vm.state.value.step is CardStep.Review)
        assertTrue(vm.back()); assertEquals(CardStep.Camera, vm.state.value.step)

        vm.onPhotoTaken(PHOTO); vm.readCard(); advanceUntilIdle(); vm.verify()
        assertEquals(SignupPage.Form, vm.state.value.page)
        assertFalse("인증을 마친 입력 화면도 화면을 떠난다", vm.back())
    }

    @Test fun `인증하기를 누르면 적던 값이 그대로 남은 입력 화면으로 바로 돌아간다`() = runTest(dispatcher) {
        val server = FakeServer()
        val vm = signupVm(server)
        vm.onEmail(EMAIL); vm.onPassword(PASSWORD); vm.onName(NAME); vm.onPhone(PHONE); vm.onNickname(NICKNAME)
        vm.checkEmail(); vm.checkNickname(); advanceUntilIdle()
        val before = vm.state.value.form

        vm.openCamera(); vm.onPhotoTaken(PHOTO); vm.readCard(); advanceUntilIdle(); vm.verify()

        val s = vm.state.value
        assertEquals(SignupPage.Form, s.page)
        assertEquals(before, s.form)
        assertArrayEquals(PHOTO, s.verified!!.photo.jpeg)
        assertTrue(s.canRegister)
        assertTrue("인증하기만으로는 서버에 보내지 않는다", server.calls.isEmpty())
    }

    @Test fun `가입 요청 중 뒤로는 무시하고 실패 화면 뒤로는 확인한 카드를 다시 보여 주고 완료 뒤로는 화면을 떠난다`() = runTest(dispatcher) {
        val server = FakeServer().apply { uploadNetworkFailures = 1 }
        val vm = readyVm(server)
        val verified = vm.state.value.verified!!

        vm.register()
        assertTrue(vm.back()); assertEquals(SignupPage.Registering, vm.state.value.page)
        advanceUntilIdle()
        assertTrue(vm.state.value.page is SignupPage.RegisterFailed)

        assertTrue(vm.back())
        val review = vm.state.value.step as CardStep.Review
        assertSame(verified.photo, review.photo)
        assertEquals(verified.card, review.card)

        vm.verify(); vm.register(); advanceUntilIdle()
        assertEquals(SignupPage.Completed, vm.state.value.page)
        assertFalse("완료되면 로그인으로 떠난다", vm.back())
    }

    // ---------------- 도우미 ----------------

    private fun signupVm(server: FakeServer, ocr: List<String> = backOf(NAME)) =
        ShopperSignupViewModel(server, server.shopperApi, MembershipCardReader(Ocr(ocr)))

    /** 시안 예시 값으로 입력하고, 중복 확인과 카드 인증까지 마친 가입하기 직전 상태. */
    private fun TestScope.readyVm(server: FakeServer): ShopperSignupViewModel {
        val vm = signupVm(server)
        vm.onEmail(EMAIL); vm.onPassword(PASSWORD); vm.onName(NAME); vm.onPhone(PHONE); vm.onNickname(NICKNAME)
        vm.checkEmail(); vm.checkNickname(); advanceUntilIdle()
        vm.openCamera(); vm.onPhotoTaken(PHOTO); vm.readCard(); advanceUntilIdle()
        vm.verify()
        assertTrue("준비 상태", vm.state.value.canRegister)
        return vm
    }

    private val SignupState.step: CardStep? get() = (page as? SignupPage.Capture)?.step

    /**
     * 계정을 기억하는 가짜 서버. 실제 서버처럼 가입은 이메일 중복을 닉네임보다 먼저 보고, 로그인은 저장된 비밀번호를 확인하며,
     * 사진은 로그인한 계정에 한 번만 받는다(이미 있으면 INVALID_STATUS).
     */
    private class FakeServer : ShopperSignupRepository {
        val accounts = linkedMapOf<String, SignupRequest>()
        val photos = linkedMapOf<String, ByteArray>()
        val calls = mutableListOf<String>()
        val signupRequests = mutableListOf<SignupRequest>()
        val signupRejections = ArrayDeque<ApiErrorCode>()
        val uploadRejections = ArrayDeque<ApiErrorCode>()
        var signupNetworkFailures = 0
        /** 가입은 저장되지만 응답이 끊겨 앱은 NETWORK 를 받는 횟수. */
        var lostSignupResponses = 0
        var uploadNetworkFailures = 0
        private var session: String? = null

        override suspend fun isEmailAvailable(email: String) = Result.success(email !in accounts)

        override suspend fun isNicknameAvailable(nickname: String): Result<Boolean> =
            if (BANNED in nickname) fail(ApiErrorCode.NICKNAME_NOT_ALLOWED) else Result.success(accounts.values.none { it.nickname == nickname })

        override suspend fun signup(request: SignupRequest): Result<Unit> {
            calls += "signup"; signupRequests += request
            if (signupNetworkFailures > 0) { signupNetworkFailures--; return fail(ApiErrorCode.NETWORK) }
            signupRejections.removeFirstOrNull()?.let { return fail(it) }
            if (request.email in accounts) return fail(ApiErrorCode.EMAIL_DUPLICATED)
            if (request.nickname != null && accounts.values.any { it.nickname == request.nickname }) return fail(ApiErrorCode.NICKNAME_DUPLICATED)
            accounts[request.email] = request
            if (lostSignupResponses > 0) { lostSignupResponses--; return fail(ApiErrorCode.NETWORK) }
            return Result.success(Unit)
        }

        override suspend fun login(email: String, password: String): Result<LoginResponse> {
            calls += "login"
            val account = accounts[email]
            if (account == null || account.password != password) return fail(ApiErrorCode.INVALID_CREDENTIALS)
            // 쇼퍼 세션 로그인(어댑터가 expectedRole = SHOPPER 로 부른다): 고객 계정이면 세션을 만들지 않는다.
            if (account.role != Role.SHOPPER) return Result.failure(IllegalStateException("role mismatch"))
            session = email
            return Result.success(LoginResponse("token", Role.SHOPPER, approved = false))
        }

        val shopperApi: ShopperRepository = object : ShopperRepository by FakeShopperRepository() {
            override suspend fun submitMembership(photo: ByteArray): Result<MembershipStatusDto> {
                calls += "upload"
                val who = session ?: return fail(ApiErrorCode.UNAUTHORIZED)
                if (uploadNetworkFailures > 0) { uploadNetworkFailures--; return fail(ApiErrorCode.NETWORK) }
                uploadRejections.removeFirstOrNull()?.let { return fail(it) }
                if (who in photos) return fail(ApiErrorCode.INVALID_STATUS)
                photos[who] = photo
                return Result.success(MembershipStatusDto("PENDING"))
            }
        }

        private fun <T> fail(code: ApiErrorCode): Result<T> = Result.failure(ApiException(code))
    }

    /** 사진과 상관없이 [lines] 를 글자 조각으로 돌려주는 OCR 대역(줄 높이 30px). */
    private class Ocr(private val lines: List<String>) : ReceiptReader {
        override suspend fun read(image: ByteArray) = lines.mapIndexed { i, t -> OcrFragment(t, 0, i * 60, 400, i * 60 + 30) }
    }

    private companion object {
        const val EMAIL = "shopper@example.com"
        const val PASSWORD = "password-1201"
        const val NAME = "이서진"
        const val PHONE = "010-0000-1201"
        const val NICKNAME = "서진쇼퍼"
        const val BANNED = "바보"
        val PHOTO = byteArrayOf(7, 7, 7)

        fun backOf(name: String) = listOf("본 카드는 대여가 되지 않습니다", "9123 4567 8901 G 1", name, "KOREA MEMBER", "SINCE 2020/01")
    }
}
