package com.bigcart.shopper.ui.membership

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcFilledField
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.StatusNotice
import com.bigcart.core.designsystem.StatusNoticeKind
import com.bigcart.core.util.NameMasker
import com.bigcart.shopper.membership.CardPhoto
import com.bigcart.shopper.membership.CardStep
import com.bigcart.shopper.membership.MembershipCardVerifier
import com.bigcart.shopper.membership.ReadCard
import com.bigcart.shopper.membership.UnreadableGuide
import com.bigcart.shopper.receipt.MemberNumber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * 멤버십 카드 촬영·확인·요청 화면(시안 01_Shopper_Membership_Registration). 상태 없는 화면이라 가입과 재인증이 같이 쓴다.
 * 시안의 "시연용" 문구와 SAMPLE 표시는 넣지 않고, 사진 자리에는 실제로 찍은 사진을 그린다.
 */

/** 촬영 단계 버튼 동작. 쓰지 않는 단계의 동작은 비워 둔다. */
class CardCaptureActions(
    val onBack: () -> Unit = {},
    val onCapture: () -> Unit = {},
    val onRequestPermission: () -> Unit = {},
    val onRead: () -> Unit = {},
    val onRetake: () -> Unit = {},
    val onVerify: () -> Unit = {},
)

/**
 * 촬영 단계별 화면. [memberName] 은 사진을 그릴 수 없을 때 대신 그리는 카드의 이름.
 * [cameraPreview] 는 권한을 받은 뒤의 CameraX 미리보기(미리보기·스냅샷에서는 null), [cameraDenied] 면 권한 안내를 띄운다.
 */
@Composable
fun CardCaptureContent(
    step: CardStep,
    memberName: String,
    actions: CardCaptureActions,
    cameraPreview: (@Composable () -> Unit)? = null,
    cameraDenied: Boolean = false,
) {
    when (step) {
        CardStep.Camera -> CardCameraContent(memberName, actions, cameraPreview, cameraDenied)
        is CardStep.Preview -> MembershipScreen(
            "촬영 사진 확인", actions.onBack,
            buttons = {
                BcButton("회원 정보 읽기", actions.onRead, Modifier.fillMaxWidth())
                BcButton("다시 촬영", actions.onRetake, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
            },
        ) {
            TitleBlock("이름과 번호가 잘 보이나요?", "카드의 네 모서리와 글자가 선명한지 확인해 주세요.")
            CardPhotoFrame(step.photo, memberName, UNREAD_NUMBER)
            StatusNotice(StatusNoticeKind.Info, "회원 정보 보호", "촬영한 사진은 멤버십 심사에 사용돼요.")
        }
        is CardStep.Reading -> MembershipScreen(
            "회원 정보 읽기", actions.onBack,
            buttons = { BcButton("분석 중", {}, Modifier.fillMaxWidth(), enabled = false) },
        ) {
            TitleBlock("카드에서 회원 정보를 읽고 있어요", "잠시만 기다려 주세요.")
            CardPhotoFrame(step.photo, memberName, UNREAD_NUMBER)
            LinearProgressIndicator(
                Modifier.fillMaxWidth().padding(vertical = BcSpace.xs.dp).clip(RoundedCornerShape(BcRadius.button.dp)),
                color = BcColor.Primary, trackColor = BcColor.Line,
            )
            StatusNotice(StatusNoticeKind.Info, "확인하는 항목", "코스트코 회원 이름과 회원번호")
        }
        is CardStep.Review -> MembershipScreen(
            "멤버십 정보 확인", actions.onBack,
            buttons = {
                BcButton("인증하기", actions.onVerify, Modifier.fillMaxWidth())
                BcButton("다시 촬영", actions.onRetake, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
            },
        ) {
            StatusNotice(StatusNoticeKind.Info, "회원 정보를 읽었어요", "카드의 실제 이름·번호와 일치하는지 확인해 주세요.")
            CardPhotoFrame(step.photo, step.card.name, step.card.number.masked)
            // 이름은 카드와 비교하도록 그대로 보여 주고, 회원번호는 가린 값만 있다(개인정보 규칙).
            BcFilledField(step.card.name, {}, "OCR로 읽은 회원 이름", readOnly = true)
            BcFilledField(step.card.number.masked, {}, "OCR로 읽은 회원번호", readOnly = true)
            Text("정보가 다르거나 누락됐다면 카드를 다시 촬영해 주세요.", style = BcType.caption12, color = BcColor.NeutralText)
        }
        is CardStep.Unreadable -> MembershipScreen(
            "회원 정보 확인", actions.onBack,
            buttons = { BcButton("다시 촬영", actions.onRetake, Modifier.fillMaxWidth()) },
        ) {
            val guide = UnreadableGuide.of(step.reason)
            StatusNotice(StatusNoticeKind.Error, guide.title, step.reason.ifBlank { "회원 이름이나 번호가 흐리거나 잘려 있어요." })
            CardPhotoFrame(step.photo, NameMasker.mask(memberName), UNREAD_NUMBER)
            Text(guide.tip, style = BcType.body14Regular, color = BcColor.NeutralText)
        }
    }
}

@Composable
private fun CardCameraContent(memberName: String, actions: CardCaptureActions, cameraPreview: (@Composable () -> Unit)?, denied: Boolean) {
    MembershipScreen(
        "멤버십 카드 촬영", actions.onBack,
        buttons = {
            if (denied) BcButton("카메라 권한 허용하기", actions.onRequestPermission, Modifier.fillMaxWidth())
            else BcButton("촬영하기", actions.onCapture, Modifier.fillMaxWidth())
        },
    ) {
        TitleBlock("카드를 가이드에 맞춰 주세요", "이름과 회원번호가 보이는 면을 촬영해 주세요.")
        Box(
            Modifier.fillMaxWidth().aspectRatio(FRAME_RATIO).clip(FrameShape).background(BcColor.CameraSurface)
                .border(1.dp, BcColor.GuideLine, FrameShape),
            contentAlignment = Alignment.Center,
        ) {
            when {
                denied -> Text("카메라 권한이 필요해요", style = BcType.label14, color = BcColor.OnPrimary)
                else -> {
                    cameraPreview?.invoke()
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                        // 미리보기가 있으면 카드 자리 테두리만, 없으면(미리보기·스냅샷) 시안의 가상 카드를 그린다.
                        if (cameraPreview != null) CardGuide() else FictionalCard(memberName, UNREAD_NUMBER)
                        Text("가이드 안에서 모서리 4곳을 맞춰 주세요.", style = BcType.caption11, color = BcColor.OnPrimary)
                    }
                }
            }
        }
        StatusNotice(StatusNoticeKind.Info, "잘 보이게 찍는 방법", "빛 반사를 피하고 카드 전체가 화면에 들어오도록 맞춰 주세요.")
    }
}

/** 가입하기·재인증 제출 중(시안 MembershipSubmitting). 카드에는 가린 이름과 회원번호만 보여 준다. */
@Composable
fun MembershipSendingContent(card: ReadCard, onBack: () -> Unit) {
    MembershipScreen(
        "인증 요청", onBack,
        buttons = { BcButton("요청 보내는 중", {}, Modifier.fillMaxWidth(), enabled = false) },
    ) {
        TitleBlock("인증 요청을 보내고 있어요", "촬영한 카드 사진과 회원 정보를 전송 중이에요.")
        StatusNotice(StatusNoticeKind.Info, "전송 후 관리자 확인", "관리자가 관리자 웹에서 제출 내용을 확인해요.")
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.button.dp)).background(BcColor.Surface).padding(BcSpace.md.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
        ) {
            Text(NameMasker.mask(card.name), style = BcType.label14, color = BcColor.Text)
            Text(card.number.masked, style = BcType.body14Regular, color = BcColor.NeutralText)
        }
    }
}

/** 가입하기 실패(시안 MembershipRequestFailed). 가입·로그인·사진 전송 중 어디서 실패해도 이 화면이라 제목은 가입 기준으로 쓴다. 사진과 읽은 값은 그대로 두고 다시 시도한다. [message] 는 실패 이유. */
@Composable
fun MembershipSendFailedContent(photo: CardPhoto, card: ReadCard, message: String, onBack: () -> Unit, onRetry: () -> Unit, onReview: () -> Unit) {
    MembershipScreen(
        "인증 요청", onBack,
        buttons = {
            BcButton("다시 시도", onRetry, Modifier.fillMaxWidth(), type = BcButtonType.Error)
            BcButton("회원 정보 다시 보기", onReview, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
        },
    ) {
        StatusNotice(StatusNoticeKind.Error, "가입을 완료하지 못했어요", "사진과 회원 정보는 이 화면에서 유지돼요.")
        Text(message.ifBlank { "연결을 확인한 뒤 다시 시도해 주세요." }, style = BcType.body14Regular, color = BcColor.NeutralText)
        CardPhotoFrame(photo, card.name, card.number.masked)
    }
}

/** 완료 안내(시안 MembershipRequestSuccess 배치): 제목 + 성공 안내 + 연초록 버튼. 문구는 화면마다 다르다. */
@Composable
fun MembershipDoneContent(
    topTitle: String,
    title: String,
    description: String,
    noticeTitle: String,
    noticeBody: String,
    buttonLabel: String,
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    MembershipScreen(
        topTitle, onBack,
        buttons = { BcButton(buttonLabel, onDone, Modifier.fillMaxWidth(), type = BcButtonType.Success) },
    ) {
        TitleBlock(title, description)
        StatusNotice(StatusNoticeKind.Success, noticeTitle, noticeBody)
    }
}

// ---------------- 공통 틀 ----------------

/** 시안 화면 틀: 남색 제목 상단 바 · 스크롤 본문(좌우 16, 간격 12) · 하단 고정 버튼(간격 8). */
@Composable
internal fun MembershipScreen(
    title: String,
    onBack: () -> Unit,
    buttons: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().background(BcColor.Background).imePadding()) {
        DetailTopAppBar(title, onBack, titleColor = BcColor.Navy)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.md.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
            content = content,
        )
        BottomActionBar { Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp), content = buttons) }
    }
}

/** 시안 Heading: 24 굵은 남색 제목 + 회색 설명. */
@Composable
internal fun TitleBlock(title: String, description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
        Text(title, style = BcType.title24, color = BcColor.Navy)
        Text(description, style = BcType.body14Regular, color = BcColor.NeutralText)
    }
}

/**
 * 찍은 카드 사진(시안 CardPhotoPreview 자리). 메모리를 아끼려고 줄여서 디코드한다.
 * 디코드할 수 없는 바이트(미리보기·스냅샷)면 시안의 가상 카드에 [placeholderName]·[placeholderNumber] 를 적어 대신 그린다.
 */
@Composable
fun CardPhotoFrame(photo: CardPhoto, placeholderName: String, placeholderNumber: String, modifier: Modifier = Modifier) {
    val inspection = LocalInspectionMode.current
    val decoded by produceState<DecodedPhoto>(if (inspection) DecodedPhoto.Failed else DecodedPhoto.Loading, photo, inspection) {
        if (!inspection) value = withContext(Dispatchers.Default) { decodeCardPhoto(photo.jpeg) }?.let(DecodedPhoto::Ready) ?: DecodedPhoto.Failed
    }
    Box(
        modifier.fillMaxWidth().aspectRatio(FRAME_RATIO).clip(FrameShape).background(BcColor.Surface).border(1.dp, BcColor.Line, FrameShape),
        contentAlignment = Alignment.Center,
    ) {
        when (val d = decoded) {
            is DecodedPhoto.Ready -> Image(d.bitmap, "촬영한 멤버십 카드", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            DecodedPhoto.Failed -> FictionalCard(placeholderName, placeholderNumber)
            DecodedPhoto.Loading -> Unit
        }
    }
}

private sealed interface DecodedPhoto {
    data object Loading : DecodedPhoto
    data object Failed : DecodedPhoto
    data class Ready(val bitmap: ImageBitmap) : DecodedPhoto
}

/** 긴 변이 [MAX_PREVIEW_PX] 이하가 되게 2의 배수로 줄여 디코드한다. JPEG 가 아니면 null. */
private fun decodeCardPhoto(jpeg: ByteArray): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_PREVIEW_PX) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, options)?.asImageBitmap()
}

/** 시안 FictionalMembershipCard: 남색 카드에 "멤버십 카드" · 이름 · 회원번호. 실제 사진을 그릴 수 없을 때만 쓴다. */
@Composable
private fun FictionalCard(name: String, number: String) {
    Column(
        Modifier.fillMaxWidth(CARD_WIDTH_FRACTION).aspectRatio(CARD_RATIO).clip(RoundedCornerShape(BcRadius.button.dp))
            .background(BcColor.Navy).padding(BcSpace.md.dp),
    ) {
        Text("멤버십 카드", style = BcType.label14, color = BcColor.OnPrimary)
        Spacer(Modifier.height(BcSpace.sm.dp))
        Text(name, style = BcType.label14, color = BcColor.OnPrimary, maxLines = 1)
        Text(number, style = BcType.label14, color = BcColor.OnPrimary, maxLines = 1)
    }
}

/** 카메라 미리보기 위 카드 자리 테두리. */
@Composable
private fun CardGuide() {
    Box(
        Modifier.fillMaxWidth(CARD_WIDTH_FRACTION).aspectRatio(CARD_RATIO).drawBehind {
            drawRoundRect(
                color = BcColor.GuideLine,
                style = Stroke(width = 2.dp.toPx()),
                cornerRadius = CornerRadius(BcRadius.button.dp.toPx()),
            )
        },
    )
}

private val FrameShape = RoundedCornerShape(BcRadius.card.dp)

// 시안 비율: 사진 칸 328×188, 가상 카드 224×108.
private const val FRAME_RATIO = 328f / 188f
private const val CARD_WIDTH_FRACTION = 224f / 328f
private const val CARD_RATIO = 224f / 108f
private const val MAX_PREVIEW_PX = 1024

/** 아직 읽지 않은 회원번호 자리(가상 카드에 적는 형식 예시). */
private const val UNREAD_NUMBER = "0000 0000 0000"

// ---------------- 미리보기 ----------------

private val previewPhoto = CardPhoto(byteArrayOf(1, 2, 3))
private val previewCard = ReadCard("이서진", MemberNumber("000000000001"))

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun CameraPreview() = BigCartTheme { CardCaptureContent(CardStep.Camera, "이서진", CardCaptureActions()) }

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun CameraDeniedPreview() = BigCartTheme { CardCaptureContent(CardStep.Camera, "이서진", CardCaptureActions(), cameraDenied = true) }

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun PhotoPreview() = BigCartTheme { CardCaptureContent(CardStep.Preview(previewPhoto), "이서진", CardCaptureActions()) }

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun ReadingPreview() = BigCartTheme { CardCaptureContent(CardStep.Reading(previewPhoto), "이서진", CardCaptureActions()) }

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun ReviewPreview() = BigCartTheme { CardCaptureContent(CardStep.Review(previewPhoto, previewCard), "이서진", CardCaptureActions()) }

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun UnreadablePreview() = BigCartTheme {
    CardCaptureContent(CardStep.Unreadable(previewPhoto, "회원번호를 읽지 못했어요. 빛 반사가 없게 다시 찍어 주세요."), "이서진", CardCaptureActions())
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun NameMismatchPreview() = BigCartTheme {
    CardCaptureContent(CardStep.Unreadable(previewPhoto, MembershipCardVerifier.REASON_NAME_MISMATCH), "이서진", CardCaptureActions())
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun NotBackPreview() = BigCartTheme {
    CardCaptureContent(CardStep.Unreadable(previewPhoto, MembershipCardVerifier.REASON_NOT_BACK), "이서진", CardCaptureActions())
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun SendingPreview() = BigCartTheme { MembershipSendingContent(previewCard, onBack = {}) }

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun SendFailedPreview() = BigCartTheme {
    MembershipSendFailedContent(previewPhoto, previewCard, "네트워크 연결을 확인해 주세요.", onBack = {}, onRetry = {}, onReview = {})
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun DonePreview() = BigCartTheme {
    MembershipDoneContent(
        "카드 확인 완료", "카드 확인이 완료되었습니다.", "이제 쇼퍼 가입 신청을 마칠 수 있어요.",
        "가입하면 사진을 제출해요", "가입하기를 누르면 카드 사진이 관리자에게 전달돼요. 승인 상태는 가입 후 로그인하면 확인할 수 있어요.",
        "가입 정보로 돌아가기", onBack = {}, onDone = {},
    )
}
