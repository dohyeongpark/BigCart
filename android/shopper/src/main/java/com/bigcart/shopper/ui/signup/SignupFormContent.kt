package com.bigcart.shopper.ui.signup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcFilledField
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.StatusNotice
import com.bigcart.core.designsystem.StatusNoticeKind
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.util.NameMasker
import com.bigcart.shopper.membership.CardPhoto
import com.bigcart.shopper.membership.ReadCard
import com.bigcart.shopper.membership.VerifiedCard
import com.bigcart.shopper.receipt.MemberNumber
import com.bigcart.shopper.ui.membership.MembershipScreen
import com.bigcart.shopper.ui.membership.TitleBlock

/** 시안 ShopperSignup · ShopperSignupReady: 회원 정보 입력 + 코스트코 멤버십 인증 + 가입하기. */
@Composable
fun SignupFormContent(state: SignupState, a: ShopperSignupActions) {
    val f = state.form
    MembershipScreen(
        "회원가입", a.onBack,
        buttons = { BcButton("가입하기", a.onRegister, Modifier.fillMaxWidth(), enabled = state.canRegister) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("쇼퍼로 가입할게요", style = BcType.title18, color = BcColor.Navy, modifier = Modifier.weight(1f))
            Text("쇼퍼", style = BcType.label14, color = BcColor.Primary)
        }
        CheckedField(f.email, a.onEmail, "이메일", f.emailCheck, a.onCheckEmail, EMAIL_TAKEN, KeyboardType.Email)
        BcFilledField(
            f.password, a.onPassword, "비밀번호", password = true,
            error = PASSWORD_MESSAGE.takeIf { f.password.isNotEmpty() && f.password.length !in PASSWORD_LENGTH },
        )
        BcFilledField(f.name, a.onName, "이름")
        BcFilledField(f.phone, a.onPhone, "휴대폰 번호", keyboardType = KeyboardType.Phone)
        CheckedField(f.nickname, a.onNickname, "닉네임", f.nicknameCheck, a.onCheckNickname, ApiErrorCode.NICKNAME_DUPLICATED.message, imeAction = ImeAction.Done)
        Box(Modifier.fillMaxWidth().height(1.dp).background(BcColor.Line))
        MembershipSection(state.verified, state.canCapture, a.onCapture)
        state.formError?.let { Text(it, style = BcType.caption12, color = BcColor.ErrorText) }
    }
}

/** 중복 확인이 붙은 칸: 확인 전에는 칸 안의 "중복 확인", 확인되면 "확인됨", 안 되면 칸 아래 이유. */
@Composable
private fun CheckedField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    check: FieldCheck,
    onCheck: () -> Unit,
    takenMessage: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
) {
    val canCheck = value.isNotBlank() && (check == FieldCheck.Unchecked || check is FieldCheck.Invalid)
    BcFilledField(
        value, onValueChange, label, keyboardType = keyboardType, imeAction = imeAction,
        trailingText = when {
            check == FieldCheck.Available -> "확인됨"
            check == FieldCheck.Checking -> "확인 중"
            canCheck -> "중복 확인"
            else -> null
        },
        trailingColor = if (check == FieldCheck.Available) BcColor.SuccessText else BcColor.NeutralText,
        onTrailingClick = onCheck.takeIf { canCheck },
        error = when (check) {
            FieldCheck.Taken -> takenMessage
            is FieldCheck.Invalid -> check.message
            else -> null
        },
    )
}

@Composable
private fun MembershipSection(verified: VerifiedCard?, canCapture: Boolean, onCapture: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
        Text("코스트코 멤버십 인증", style = BcType.title18, color = BcColor.Navy)
        if (verified == null) {
            Text("멤버십 카드의 회원 이름과 번호를 확인해요.", style = BcType.caption12, color = BcColor.NeutralText)
            BcButton("멤버십 카드 촬영", onCapture, Modifier.fillMaxWidth(), type = BcButtonType.Secondary, enabled = canCapture)
            // 시안에 있는 비활성 자리 버튼이다. 실제 인증하기는 촬영 뒤 "멤버십 정보 확인" 화면에 있다.
            BcButton("인증하기", {}, Modifier.fillMaxWidth(), enabled = false)
        } else {
            Text("가입하면 사진과 회원 정보를 함께 제출해요.", style = BcType.caption12, color = BcColor.NeutralText)
            StatusNotice(
                StatusNoticeKind.Success, "카드 확인이 완료되었습니다.",
                "회원 이름 ${NameMasker.mask(verified.card.name)} · 회원번호 ${verified.card.number.masked}",
            )
        }
    }
}

/** 시안 ShopperSignupCompleted: 가입 신청 완료 → 로그인으로. 승인은 관리자 웹에서 한다. */
@Composable
fun SignupCompletedContent(onBack: () -> Unit, onLogin: () -> Unit) {
    MembershipScreen(
        "가입 신청 완료", onBack,
        buttons = { BcButton("로그인으로 이동", onLogin, Modifier.fillMaxWidth()) },
    ) {
        TitleBlock("쇼퍼 가입을 신청했어요", "가입 신청이 완료됐어요. 관리자가 멤버십 정보를 확인하고 있어요.")
        StatusNotice(StatusNoticeKind.Warning, "승인 대기", "승인이 완료되면 쇼퍼 서비스를 이용할 수 있어요.")
    }
}

private const val EMAIL_TAKEN = "이미 가입된 이메일이에요. 쇼퍼 가입을 마치지 못했다면 로그인해서 이어 가 주세요."
private const val PASSWORD_MESSAGE = "비밀번호는 8~64자로 입력해 주세요."

// ---------------- 미리보기 ----------------

private val previewForm = SignupForm("shopper@example.com", "password-1201", "이서진", "010-0000-1201", "서진쇼퍼")

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun EmptyFormPreview() = BigCartTheme { SignupFormContent(SignupState(), ShopperSignupActions()) }

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun CheckedFormPreview() = BigCartTheme {
    SignupFormContent(SignupState(previewForm.copy(emailCheck = FieldCheck.Available, nicknameCheck = FieldCheck.Available)), ShopperSignupActions())
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun ErrorFormPreview() = BigCartTheme {
    SignupFormContent(
        SignupState(previewForm.copy(password = "1234", emailCheck = FieldCheck.Taken, nicknameCheck = FieldCheck.Invalid(NICKNAME_LENGTH_MESSAGE))),
        ShopperSignupActions(),
    )
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun ReadyFormPreview() = BigCartTheme {
    SignupFormContent(
        SignupState(
            previewForm.copy(emailCheck = FieldCheck.Available, nicknameCheck = FieldCheck.Available),
            verified = VerifiedCard(CardPhoto(byteArrayOf(1)), ReadCard("이서진", MemberNumber("000000000001"))),
        ),
        ShopperSignupActions(),
    )
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun CompletedPreview() = BigCartTheme { SignupCompletedContent(onBack = {}, onLogin = {}) }
