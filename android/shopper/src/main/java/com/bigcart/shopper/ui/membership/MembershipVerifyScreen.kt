package com.bigcart.shopper.ui.membership

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.util.NameMasker
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.device.ReceiptCameraPreview
import com.bigcart.shopper.device.hasPermission
import com.bigcart.shopper.device.rememberReceiptCameraState
import com.bigcart.shopper.membership.BackCheck
import com.bigcart.shopper.membership.FrontCheck
import com.bigcart.shopper.membership.MembershipCardType
import com.bigcart.shopper.membership.MembershipCardVerifier
import com.bigcart.shopper.membership.MembershipValidity
import com.bigcart.shopper.receipt.OcrRow
import com.bigcart.shopper.receipt.PhotoQuality
import com.bigcart.shopper.receipt.ReceiptMatcher
import com.bigcart.shopper.receipt.ReceiptReader
import com.bigcart.shopper.ui.common.ShopperTopBar
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/*
 * 쇼퍼 회원권 인증(2026-12-16 사용자 결정).
 *  - 사진은 앱 안 카메라(CameraX)로만 받는다. 갤러리·파일 선택은 두지 않는다.
 *  - 앞면 확인(코스트코 회원 카드 앞면과 같은지) → 뒷면 순서. 2026-12-16 사용자 결정으로 지금은 앞면을 빼고
 *    뒷면부터 시작한다(MembershipCardVerifier.CHECK_FRONT = false). 앞면 단계 코드는 그대로 둔다.
 *  - 글자가 너무 작거나 흐린 사진이면 바로 다시 찍으라고 알린다(PhotoQuality).
 *  - 뒷면에서 회원번호와 이름을 뽑고, 이름이 가입한 회원 이름과 같아야 통과.
 *  - 사진·회원번호·이름은 저장·전송하지 않는다. 사진 바이트는 OCR 직후 버리고, 화면에는 가린 값만 보인다.
 *    서버에는 카드 종류와 기기 확인 결과만 보낸다(TODO(B-서버) ShopperApi.verifyMembership 참고).
 *  - 인증 유효기간 1년. 만료일은 서버 값을 표시하고, 서버가 아직 안 주면 인증일 + 1년을 안내로만 보여 준다.
 * OCR 엔진은 ReceiptReader 바인딩(지금 ML Kit 한국어)을 같이 쓴다. S23 모델 비교 결과에 따라 di 바인딩만 바꾼다.
 */

sealed interface MembershipStep {
    data object Front : MembershipStep
    /** [type] 은 앞면에서 확인한 카드 종류. 앞면을 건너뛰면 null. */
    data class Back(val type: MembershipCardType?) : MembershipStep
    /** [maskedNumber]·[maskedName] 은 가린 값. [validUntil] 은 서버 값(없으면 인증일 + 1년 안내). */
    data class Done(val type: MembershipCardType?, val maskedNumber: String, val maskedName: String, val validUntil: LocalDate, val fromServer: Boolean) : MembershipStep
}

/** 인증 첫 단계. 앞면 확인을 뺐으면 뒷면부터. */
val firstStep: MembershipStep get() = if (MembershipCardVerifier.CHECK_FRONT) MembershipStep.Front else MembershipStep.Back(null)

@HiltViewModel
class MembershipVerifyViewModel @Inject constructor(
    private val repo: ShopperRepository,
    private val reader: ReceiptReader,
) : ViewModel() {
    private val _step = MutableStateFlow<MembershipStep>(firstStep)
    val step = _step.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    /** 마지막 거절 사유(촬영 화면 안내). */
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** 가입한 회원 이름(비교용, 메모리에만). */
    private var memberName: String? = null

    init {
        viewModelScope.launch { repo.getProfile().onSuccess { memberName = it.name } }
    }

    fun onFrontCaptured(image: ByteArray) = analyze(image) { rows ->
        when (val r = MembershipCardVerifier.checkFront(rows)) {
            is FrontCheck.Ok -> { _error.value = null; _step.value = MembershipStep.Back(r.type) }
            is FrontCheck.Rejected -> _error.value = r.reason
        }
    }

    fun onBackCaptured(image: ByteArray) = analyze(image) { rows ->
        val back = _step.value as? MembershipStep.Back ?: return@analyze
        val name = memberName ?: repo.getProfile().getOrNull()?.name?.also { memberName = it }
        if (name == null) { _error.value = "회원 정보를 불러오지 못했어요. 잠시 후 다시 찍어 주세요."; return@analyze }
        when (val r = MembershipCardVerifier.checkBack(rows, name, back.type)) {
            is BackCheck.Rejected -> _error.value = r.reason
            is BackCheck.Ok -> {
                val type = back.type ?: r.type
                repo.verifyMembership(type?.name ?: UNKNOWN_TYPE)
                .onSuccess { s ->
                    _error.value = null
                    val server = s.validUntil?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
                    _step.value = MembershipStep.Done(
                        type, r.memberNumber.masked, NameMasker.mask(r.name),
                        server ?: MembershipValidity.validUntil(LocalDate.now()), fromServer = server != null,
                    )
                }
                .onFailure { messages.tryEmit(it.message ?: "인증 결과를 보내지 못했어요. 다시 시도해 주세요.") }
            }
        }
    }

    /** 앞면부터 다시. */
    fun restart() {
        _error.value = null
        _step.value = firstStep
    }

    /** 사진은 OCR 에만 쓰고 이 함수가 끝나면 참조를 남기지 않는다. */
    private fun analyze(image: ByteArray, block: suspend (List<OcrRow>) -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            runCatching { reader.read(image) }
                .onSuccess { frags ->
                    // 글자가 너무 작거나 흐리면 판단하지 않고 다시 찍으라고 알린다.
                    val issue = PhotoQuality.check(frags, reader.longSide(image))
                    if (issue != null) {
                        _error.value = issue.message
                        messages.tryEmit(issue.message)
                    } else {
                        block(ReceiptMatcher.groupRows(frags))
                    }
                }
                .onFailure { _error.value = "사진을 읽지 못했어요. 카드가 화면에 꽉 차게 다시 찍어 주세요." }
            _busy.value = false
        }
    }
}

@Composable
fun MembershipVerifyScreen(onBack: () -> Unit, onDone: () -> Unit = onBack, vm: MembershipVerifyViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val step by vm.step.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }

    var cameraGranted by remember { mutableStateOf(context.hasPermission(Manifest.permission.CAMERA)) }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { cameraGranted = it }
    LaunchedEffect(Unit) { if (!cameraGranted) cameraPermission.launch(Manifest.permission.CAMERA) }
    val camera = rememberReceiptCameraState()

    val onCapture: () -> Unit = {
        if (!cameraGranted) cameraPermission.launch(Manifest.permission.CAMERA)
        else camera.capture(
            context,
            onPhoto = { if (step is MembershipStep.Back) vm.onBackCaptured(it) else vm.onFrontCaptured(it) },
            onError = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() },
        )
    }
    MembershipVerifyContent(
        step, busy, error, onBack, onCapture, vm::restart, onDone,
        cameraPreview = if (cameraGranted && step !is MembershipStep.Done) {
            { ReceiptCameraPreview(camera, Modifier.fillMaxSize()) }
        } else null,
    )
}

@Composable
fun MembershipVerifyContent(
    step: MembershipStep,
    busy: Boolean,
    error: String?,
    onBack: () -> Unit,
    onCapture: () -> Unit = {},
    onRestart: () -> Unit = {},
    onDone: () -> Unit = {},
    cameraPreview: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        ShopperTopBar("회원권 인증", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        ) {
            when (step) {
                MembershipStep.Front -> CaptureBody(1, "카드 앞면을 찍어 주세요", "COSTCO 로고와 카드 종류(GOLD STAR · BUSINESS · EXECUTIVE)가 보이게 찍어 주세요.", error, cameraPreview)
                is MembershipStep.Back -> {
                    step.type?.let { NoticeCard("앞면 확인 완료 · ${it.label} 회원 카드", tone = NoticeTone.Success, icon = BcIcons.check) }
                    CaptureBody(if (MembershipCardVerifier.CHECK_FRONT) 2 else 1, if (MembershipCardVerifier.CHECK_FRONT) "이제 카드 뒷면을 찍어 주세요" else "카드 뒷면을 찍어 주세요", "회원번호와 이름이 보이게 찍어 주세요. 가입한 회원 이름과 같아야 해요.", error, cameraPreview)
                }
                is MembershipStep.Done -> DoneBody(step)
            }
        }
        BottomActionBar {
            when (step) {
                MembershipStep.Front -> BcButton(if (busy) "앞면 확인 중…" else "앞면 촬영", onCapture, Modifier.fillMaxWidth(), enabled = !busy, leadingIcon = BcIcons.camera)
                is MembershipStep.Back -> Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
                    if (step.type != null) BcButton("앞면 다시", onRestart, Modifier.weight(1f), type = com.bigcart.core.designsystem.BcButtonType.Secondary, enabled = !busy)
                    BcButton(if (busy) "뒷면 확인 중…" else "뒷면 촬영", onCapture, Modifier.weight(2f), enabled = !busy, leadingIcon = BcIcons.camera)
                }
                is MembershipStep.Done -> BcButton("확인", onDone, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun ColumnScope.CaptureBody(n: Int, title: String, body: String, error: String?, cameraPreview: (@Composable () -> Unit)?) {
    if (MembershipCardVerifier.CHECK_FRONT) Text("$n / 2 단계", style = BcType.label12, color = BcColor.Primary)
    Text(title, style = BcType.title20, color = BcColor.Navy)
    Text(body, style = BcType.body14Regular, color = BcColor.NeutralText)
    CardFrame(cameraPreview)
    error?.let { NoticeCard(it, tone = NoticeTone.Error, icon = BcIcons.warning) }
    NoticeCard("카메라로 직접 찍은 사진만 쓸 수 있어요", "갤러리 사진은 인증에 쓸 수 없어요.", NoticeTone.Neutral, icon = BcIcons.camera)
    NoticeCard("회원권 정보는 저장하지 않아요", "사진·회원번호·이름은 기기 안에서 확인만 하고 바로 지워요.", NoticeTone.Info, icon = BcIcons.shield)
}

/** 남색 카메라 영역 + 카드 비율(ISO ID-1, 85.6 × 54mm) 점선 가이드. */
@Composable
private fun CardFrame(cameraPreview: (@Composable () -> Unit)?) {
    Box(
        Modifier.fillMaxWidth().aspectRatio(1.2f).clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Navy),
        contentAlignment = Alignment.Center,
    ) {
        cameraPreview?.invoke()
        Box(
            Modifier.fillMaxWidth(0.84f).aspectRatio(CARD_RATIO).drawBehind {
                drawRoundRect(
                    color = BcColor.OnPrimary,
                    style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))),
                    cornerRadius = CornerRadius(BcRadius.card.dp.toPx()),
                )
            },
            contentAlignment = Alignment.Center,
        ) { if (cameraPreview == null) Icon(BcIcons.shield, null, tint = BcColor.OnPrimary, modifier = Modifier.size((BcSpace.lg * 3).dp)) }
    }
}

@Composable
private fun ColumnScope.DoneBody(step: MembershipStep.Done) {
    Icon(BcIcons.checkCircle, null, tint = BcColor.Primary, modifier = Modifier.size((BcSpace.lg * 3).dp).align(Alignment.CenterHorizontally))
    Text("회원권 인증을 마쳤어요", style = BcType.title20, color = BcColor.Navy, modifier = Modifier.align(Alignment.CenterHorizontally))
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface).padding(BcSpace.md.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        InfoRow("카드 종류", step.type?.label ?: "코스트코 회원 카드")
        InfoRow("회원번호", step.maskedNumber)
        InfoRow("이름", step.maskedName)
        InfoRow("인증 유효기간", "%d.%02d.%02d 까지".format(step.validUntil.year, step.validUntil.monthValue, step.validUntil.dayOfMonth))
    }
    NoticeCard(
        "인증은 ${MembershipValidity.VALID_YEARS}년 동안 유효해요",
        if (step.fromServer) "만료되면 같은 방법으로 다시 인증해 주세요." else "만료일은 서버 확인 후 확정돼요. 만료되면 다시 인증해 주세요.",
        NoticeTone.Info, icon = BcIcons.clock,
    )
    NoticeCard("회원권 사진과 번호는 저장하지 않았어요", "서버에는 카드 종류와 인증 결과만 보냈어요.", NoticeTone.Neutral, icon = BcIcons.shield)
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = BcType.body14Regular, color = BcColor.Sub, modifier = Modifier.weight(1f))
        Text(value, style = BcType.body15Medium, color = BcColor.Text)
    }
}

private const val CARD_RATIO = 85.6f / 54f

/** 뒷면만으로 카드 종류를 모를 때 서버에 보내는 값. TODO(B-서버): cardType 허용값에 UNKNOWN 추가. */
private const val UNKNOWN_TYPE = "UNKNOWN"

@Preview(showBackground = true)
@Composable
private fun MembershipFrontPreview() = BigCartTheme { MembershipVerifyContent(MembershipStep.Front, busy = false, error = null, onBack = {}) }

@Preview(showBackground = true)
@Composable
private fun MembershipBackErrorPreview() = BigCartTheme {
    MembershipVerifyContent(MembershipStep.Back(null), busy = false, error = MembershipCardVerifier.REASON_NAME_MISMATCH, onBack = {})
}

@Preview(showBackground = true)
@Composable
private fun MembershipDonePreview() = BigCartTheme {
    MembershipVerifyContent(
        MembershipStep.Done(MembershipCardType.EXECUTIVE, "●●●● ●●●● ●●00", "김*퍼", LocalDate.of(2027, 12, 16), fromServer = true),
        busy = false, error = null, onBack = {},
    )
}
