package com.bigcart.shopper.ui.signup

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.shopper.device.ReceiptCameraPreview
import com.bigcart.shopper.device.hasPermission
import com.bigcart.shopper.device.rememberReceiptCameraState
import com.bigcart.shopper.membership.CardStep
import com.bigcart.shopper.ui.membership.CardCaptureActions
import com.bigcart.shopper.ui.membership.CardCaptureContent
import com.bigcart.shopper.ui.membership.MembershipDoneContent
import com.bigcart.shopper.ui.membership.MembershipSendFailedContent
import com.bigcart.shopper.ui.membership.MembershipSendingContent

/**
 * 로그인 화면 "쇼퍼 지원하기" → 쇼퍼 회원가입. 카메라는 앱 안 촬영만 쓴다(갤러리 없음).
 * [onBack] 은 입력 화면에서 뒤로, [onFinished] 는 가입 신청 완료 뒤 로그인 화면으로.
 */
@Composable
fun ShopperSignupScreen(onBack: () -> Unit, onFinished: () -> Unit, vm: ShopperSignupViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by vm.state.collectAsStateWithLifecycle()

    var cameraGranted by remember { mutableStateOf(context.hasPermission(Manifest.permission.CAMERA)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { cameraGranted = it }
    val onCamera = state.page == SignupPage.Capture(CardStep.Camera)
    LaunchedEffect(onCamera) { if (onCamera && !cameraGranted) permission.launch(Manifest.permission.CAMERA) }
    val camera = rememberReceiptCameraState()

    // 시스템 뒤로와 상단 화살표가 같은 규칙을 따른다.
    val goBack: () -> Unit = {
        if (!vm.back()) if (state.page == SignupPage.Completed) onFinished() else onBack()
    }
    BackHandler(onBack = goBack)

    ShopperSignupContent(
        state,
        ShopperSignupActions(
            onBack = goBack,
            onEmail = vm::onEmail, onCheckEmail = vm::checkEmail,
            onPassword = vm::onPassword, onName = vm::onName, onPhone = vm::onPhone,
            onNickname = vm::onNickname, onCheckNickname = vm::checkNickname,
            onCapture = vm::openCamera,
            onTakePhoto = {
                camera.capture(context, onPhoto = vm::onPhotoTaken, onError = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() })
            },
            onRequestPermission = { permission.launch(Manifest.permission.CAMERA) },
            onRead = vm::readCard, onRetake = vm::retake, onVerify = vm::verify,
            onBackToForm = vm::backToForm,
            onRegister = vm::register, onReviewCard = vm::reviewCard,
            onFinished = onFinished,
        ),
        cameraPreview = if (cameraGranted) { { ReceiptCameraPreview(camera, Modifier.fillMaxSize()) } } else null,
        cameraDenied = !cameraGranted,
    )
}

/** 쇼퍼 회원가입 화면의 모든 버튼 동작. 미리보기·스냅샷은 기본값(아무 일도 하지 않음)을 쓴다. */
class ShopperSignupActions(
    val onBack: () -> Unit = {},
    val onEmail: (String) -> Unit = {},
    val onCheckEmail: () -> Unit = {},
    val onPassword: (String) -> Unit = {},
    val onName: (String) -> Unit = {},
    val onPhone: (String) -> Unit = {},
    val onNickname: (String) -> Unit = {},
    val onCheckNickname: () -> Unit = {},
    /** 입력 화면 "멤버십 카드 촬영". */
    val onCapture: () -> Unit = {},
    /** 촬영 화면 "촬영하기". */
    val onTakePhoto: () -> Unit = {},
    val onRequestPermission: () -> Unit = {},
    val onRead: () -> Unit = {},
    val onRetake: () -> Unit = {},
    val onVerify: () -> Unit = {},
    val onBackToForm: () -> Unit = {},
    val onRegister: () -> Unit = {},
    val onReviewCard: () -> Unit = {},
    val onFinished: () -> Unit = {},
)

/** 상태 없는 쇼퍼 회원가입 화면. [SignupState.page] 마다 시안의 한 화면을 그린다. */
@Composable
fun ShopperSignupContent(
    state: SignupState,
    actions: ShopperSignupActions,
    cameraPreview: (@Composable () -> Unit)? = null,
    cameraDenied: Boolean = false,
) {
    val a = actions
    when (val page = state.page) {
        SignupPage.Form -> SignupFormContent(state, a)
        is SignupPage.Capture -> CardCaptureContent(
            page.step, state.form.name,
            CardCaptureActions(a.onBack, a.onTakePhoto, a.onRequestPermission, a.onRead, a.onRetake, a.onVerify),
            cameraPreview, cameraDenied,
        )
        // 인증하기는 기기 안 확인이라 서버에 보낸 것처럼 쓰지 않는다. 사진은 가입하기 때 올라간다.
        SignupPage.CardChecked -> MembershipDoneContent(
            topTitle = "카드 확인 완료",
            title = "카드 확인이 완료되었습니다.",
            description = "이제 쇼퍼 가입 신청을 마칠 수 있어요.",
            noticeTitle = "가입하면 사진을 제출해요",
            noticeBody = "가입하기를 누르면 카드 사진이 관리자에게 전달돼요. 승인 상태는 가입 후 로그인하면 확인할 수 있어요.",
            buttonLabel = "가입 정보로 돌아가기",
            onBack = a.onBack, onDone = a.onBackToForm,
        )
        SignupPage.Registering -> state.verified?.let { MembershipSendingContent(it.card, a.onBack) } ?: SignupFormContent(state, a)
        is SignupPage.RegisterFailed -> state.verified
            ?.let { MembershipSendFailedContent(it.photo, it.card, page.message, a.onBack, onRetry = a.onRegister, onReview = a.onReviewCard) }
            ?: SignupFormContent(state, a)
        SignupPage.Completed -> SignupCompletedContent(a.onBack, a.onFinished)
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun ShopperSignupPreview() = BigCartTheme { ShopperSignupContent(SignupState(), ShopperSignupActions()) }
