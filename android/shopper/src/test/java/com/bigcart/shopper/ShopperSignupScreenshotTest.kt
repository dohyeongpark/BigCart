package com.bigcart.shopper

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.shopper.membership.CardPhoto
import com.bigcart.shopper.membership.CardStep
import com.bigcart.shopper.membership.MembershipCardVerifier
import com.bigcart.shopper.membership.ReadCard
import com.bigcart.shopper.membership.VerifiedCard
import com.bigcart.shopper.receipt.MemberNumber
import com.bigcart.shopper.ui.signup.FieldCheck
import com.bigcart.shopper.ui.signup.ShopperSignupActions
import com.bigcart.shopper.ui.signup.ShopperSignupContent
import com.bigcart.shopper.ui.signup.SignupForm
import com.bigcart.shopper.ui.signup.SignupPage
import com.bigcart.shopper.ui.signup.SignupState
import org.junit.Rule
import org.junit.Test

/**
 * 쇼퍼 회원가입 PNG. 시안(01_Shopper_Membership_Registration) 프레임과 같은 360×800dp 로 찍는다.
 * 실행: ./gradlew :shopper:recordPaparazziDebug --tests "*ShopperSignupScreenshotTest"
 */
class ShopperSignupScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 1080, screenHeight = 2400, xdpi = 480, ydpi = 480, density = Density.XXHIGH),
        maxPercentDifference = 0.1,
    )

    // Paparazzi 는 LocalInspectionMode 를 켜 주지 않는다. 사진 칸이 사진을 백그라운드에서 해석하면
    // 찍는 순간에 끝났는지가 기기 부하에 따라 달라지므로, 미리보기와 같은 즉시 그리기 경로로 고정한다.
    private fun shot(name: String, state: SignupState, cameraDenied: Boolean = false) =
        paparazzi.snapshot(name) {
            CompositionLocalProvider(LocalInspectionMode provides true) { BigCartTheme { Content(state, cameraDenied) } }
        }

    @Composable
    private fun Content(state: SignupState, cameraDenied: Boolean) = ShopperSignupContent(state, ShopperSignupActions(), cameraDenied = cameraDenied)

    // 사진 바이트는 그림이 아니라서 사진 칸에는 시안의 가상 카드가 그려진다.
    private val photo = CardPhoto(byteArrayOf(1, 2, 3))
    private val card = ReadCard("이서진", MemberNumber("000000000001"))
    private val filled = SignupForm("shopper@example.com", "password-1201", "이서진", "010-0000-1201", "서진쇼퍼")
    private val checked = filled.copy(emailCheck = FieldCheck.Available, nicknameCheck = FieldCheck.Available)
    private val verified = VerifiedCard(photo, card)

    private fun capture(step: CardStep) = SignupState(filled, page = SignupPage.Capture(step))

    @Test fun signup_form() = shot("signup_form", SignupState(filled))
    @Test fun signup_form_checked() = shot("signup_form_checked", SignupState(checked))
    @Test fun signup_form_ready() = shot("signup_form_ready", SignupState(checked, verified))

    @Test fun capture_camera() = shot("capture_camera", capture(CardStep.Camera))
    @Test fun capture_camera_noPermission() = shot("capture_camera_noPermission", capture(CardStep.Camera), cameraDenied = true)
    @Test fun capture_preview() = shot("capture_preview", capture(CardStep.Preview(photo)))
    @Test fun capture_reading() = shot("capture_reading", capture(CardStep.Reading(photo)))
    @Test fun capture_review() = shot("capture_review", capture(CardStep.Review(photo, card)))
    @Test fun capture_unreadable() =
        shot("capture_unreadable", capture(CardStep.Unreadable(photo, "회원 이름이나 번호가 흐리거나 잘려 있어요.")))

    @Test fun capture_nameMismatch() =
        shot("capture_nameMismatch", capture(CardStep.Unreadable(photo, MembershipCardVerifier.REASON_NAME_MISMATCH)))
    @Test fun capture_notBack() =
        shot("capture_notBack", capture(CardStep.Unreadable(photo, MembershipCardVerifier.REASON_NOT_BACK)))

    @Test fun card_checked() = shot("card_checked", SignupState(checked, verified, SignupPage.CardChecked))
    @Test fun register_sending() = shot("register_sending", SignupState(checked, verified, SignupPage.Registering))
    @Test fun register_failed() =
        shot("register_failed", SignupState(checked, verified, SignupPage.RegisterFailed("연결을 확인한 뒤 다시 시도해 주세요.")))
    @Test fun signup_completed() = shot("signup_completed", SignupState(checked, verified, SignupPage.Completed))
}
