package com.bigcart.shopper

import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.LoginResponse
import com.bigcart.core.network.dto.NicknameRule
import com.bigcart.core.network.dto.SignupRequest
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.data.repository.ShopperSignupRepository
import com.bigcart.shopper.membership.MembershipCardReader
import com.bigcart.shopper.receipt.OcrFragment
import com.bigcart.shopper.receipt.ReceiptReader
import com.bigcart.shopper.ui.signup.FieldCheck
import com.bigcart.shopper.ui.signup.NICKNAME_LENGTH_MESSAGE
import com.bigcart.shopper.ui.signup.ShopperSignupViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 쇼퍼 가입 화면의 닉네임 확인: 화면을 깨뜨리는 글자는 서버에 묻기 전에 거른다(고객 앱과 같은 규칙). */
@OptIn(ExperimentalCoroutinesApi::class)
class ShopperNicknameCharacterTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `줄바꿈이나 보이지 않는 글자가 있으면 서버에 묻지 않고 안내한다`() = runTest(dispatcher) {
        val server = Server()
        val vm = vm(server)
        for (nickname in listOf("쇼퍼\u200B왕", "쇼퍼\n왕", "쇼퍼\u202E왕", "쇼퍼\u3164왕")) {
            vm.onNickname(nickname)
            vm.checkNickname(); advanceUntilIdle()
            assertEquals(FieldCheck.Invalid(NicknameRule.CHARACTER_MESSAGE), vm.state.value.form.nicknameCheck)
        }
        assertTrue(server.nicknameChecks.isEmpty())

        vm.onNickname("쇼퍼왕")
        vm.checkNickname(); advanceUntilIdle()
        assertEquals(listOf("쇼퍼왕"), server.nicknameChecks)
        assertEquals(FieldCheck.Available, vm.state.value.form.nicknameCheck)
    }

    @Test fun `서버가 글자 때문에 거절하면 글자 수 안내가 아니라 글자 안내를 보여 준다`() = runTest(dispatcher) {
        val server = Server(nickname = Result.failure(ApiException(ApiErrorCode.INVALID_INPUT)))
        val vm = vm(server)
        // 앱은 거르지 못하고 서버만 거르는 글자(겹쳐 쌓은 결합 문자).
        vm.onNickname("a\u0301\u0301\u0301\u0301b")
        vm.checkNickname(); advanceUntilIdle()
        assertEquals(1, server.nicknameChecks.size)
        assertEquals(FieldCheck.Invalid(NicknameRule.CHARACTER_MESSAGE), vm.state.value.form.nicknameCheck)

        vm.onNickname("서")
        vm.checkNickname(); advanceUntilIdle()
        assertEquals(FieldCheck.Invalid(NICKNAME_LENGTH_MESSAGE), vm.state.value.form.nicknameCheck)
        assertEquals(1, server.nicknameChecks.size)
    }

    /** 닉네임 확인은 쇼퍼 API 와 카드 인식을 쓰지 않는다. 쓰면 실패한다. */
    private val noShopperApi = java.lang.reflect.Proxy.newProxyInstance(
        ShopperRepository::class.java.classLoader, arrayOf(ShopperRepository::class.java),
    ) { _, method, _ -> error("부르면 안 됨: ${method.name}") } as ShopperRepository

    private fun vm(server: Server) = ShopperSignupViewModel(server, noShopperApi, MembershipCardReader(NoOcr))

    private object NoOcr : ReceiptReader {
        override suspend fun read(image: ByteArray): List<OcrFragment> = error("부르면 안 됨")
    }

    private class Server(private val nickname: Result<Boolean> = Result.success(true)) : ShopperSignupRepository {
        val nicknameChecks = mutableListOf<String>()
        override suspend fun isNicknameAvailable(nickname: String): Result<Boolean> { nicknameChecks += nickname; return this.nickname }
        override suspend fun isEmailAvailable(email: String): Result<Boolean> = error("부르면 안 됨")
        override suspend fun signup(request: SignupRequest): Result<Unit> = error("부르면 안 됨")
        override suspend fun login(email: String, password: String): Result<LoginResponse> = error("부르면 안 됨")
    }
}
