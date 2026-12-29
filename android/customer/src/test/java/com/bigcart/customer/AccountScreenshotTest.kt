package com.bigcart.customer

import androidx.compose.runtime.Composable
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.dto.PhoneRule
import com.bigcart.customer.ui.mypage.NAME_REQUIRED_MESSAGE
import com.bigcart.customer.ui.mypage.ProfileEditContent
import com.bigcart.customer.ui.mypage.ProfileEditUiState
import com.bigcart.customer.ui.mypage.WithdrawContent
import com.bigcart.customer.ui.mypage.WithdrawUiState
import org.junit.Rule
import org.junit.Test

/** 내 정보 수정과 회원 탈퇴 화면 PNG. 피그마에 없는 화면이라 공통 컴포넌트로 만들었다. 고객과 쇼퍼가 같이 쓴다. */
class AccountScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    private fun shot(name: String, content: @Composable () -> Unit) = paparazzi.snapshot(name) { BigCartTheme { content() } }

    private fun profile(name: String, s: ProfileEditUiState) = shot(name) { ProfileEditContent(s, {}, {}, {}, {}, {}, {}) }
    private val loaded = ProfileEditUiState(loading = false, email = "minji@bigcart.com", name = "김민지", phone = "010-1234-5678")

    @Test fun profileEdit() = profile("profileEdit", loaded)
    @Test fun profileEdit_invalid() =
        profile("profileEdit_invalid", loaded.copy(name = "", phone = "010-12", nameError = NAME_REQUIRED_MESSAGE, phoneError = PhoneRule.MESSAGE))
    @Test fun profileEdit_loading() = profile("profileEdit_loading", ProfileEditUiState())
    @Test fun profileEdit_loadError() = profile("profileEdit_loadError", ProfileEditUiState(loading = false, loadError = "네트워크 연결을 확인해 주세요."))

    private fun withdraw(name: String, s: WithdrawUiState) = shot(name) { WithdrawContent(s, {}, {}, {}, {}, {}) }

    @Test fun withdraw() = withdraw("withdraw", WithdrawUiState())
    @Test fun withdraw_wrongPassword() =
        withdraw("withdraw_wrongPassword", WithdrawUiState(password = "wrong", passwordError = ApiErrorCode.INVALID_PASSWORD.message))
    @Test fun withdraw_blocked() =
        withdraw("withdraw_blocked", WithdrawUiState(password = "password-1", error = ApiErrorCode.WITHDRAWAL_BLOCKED.message))
    @Test fun withdraw_confirm() = withdraw("withdraw_confirm", WithdrawUiState(password = "password-1", confirming = true))
}
