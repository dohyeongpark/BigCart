package com.bigcart.shopper.ui.pickup

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.bigcart.core.designsystem.BcBottomSheet
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcCard
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.designsystem.SheetResultHeader
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.navigation.Route
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.PickupVerifyResponse
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.util.NameMasker
import com.bigcart.shopper.BuildConfig
import com.bigcart.shopper.data.fake.FAKE_LOCKER_TAG
import com.bigcart.shopper.data.fake.FAKE_WRONG_LOCKER_TAG
import com.bigcart.shopper.data.fake.FakeShopperData
import com.bigcart.shopper.device.NfcAvailability
import com.bigcart.shopper.device.NfcReaderEffect
import com.bigcart.shopper.device.nfcAvailability
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.ui.common.ShopperTopBar
import com.bigcart.shopper.ui.common.formatKoreanTime
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PickupNfcViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: ShopperRepository,
) : ViewModel() {
    val orderId = savedStateHandle.toRoute<Route.ShopperPickupNfc>().orderId
    private val _state = MutableStateFlow<UiState<ShopperOrderDetailDto>>(UiState.Loading)
    val state = _state.asStateFlow()

    /** 인증 결과(서버 응답). null 이면 태그 대기 화면, 값이 있으면 완료 시트를 띄운다. */
    private val _result = MutableStateFlow<PickupVerifyResponse?>(null)
    val result = _result.asStateFlow()

    /** 다른 보관함 태그를 읽었다(서버 오류 코드 PICKUP_LOCKER_MISMATCH). 이때는 "다시 태그하기" 전까지 리더 모드를 끈다. */
    private val _mismatch = MutableStateFlow(false)
    val mismatch = _mismatch.asStateFlow()

    private val _verifying = MutableStateFlow(false)
    val verifying = _verifying.asStateFlow()

    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** 태그를 기다리는 중인지(리더 모드를 켤지). */
    val waiting get() = _result.value == null && !_mismatch.value && !_verifying.value

    init { load() }

    fun load() = viewModelScope.launch {
        repo.getOrder(orderId)
            .onSuccess { _state.value = UiState.Success(it) }
            .onFailure { _state.value = UiState.Error(it.message ?: "주문을 불러오지 못했어요.") }
    }

    /** NFC 리더가 읽은 태그 UID 로 서버 인증을 요청한다. 맞는 보관함인지는 서버가 판단한다. */
    fun onTag(tagUid: String) {
        if (_verifying.value || _result.value != null) return
        _verifying.value = true
        viewModelScope.launch {
            repo.verifyPickup(orderId, tagUid)
                .onSuccess { _result.value = it }
                .onFailure { e ->
                    if ((e as? ApiException)?.code == ApiErrorCode.PICKUP_LOCKER_MISMATCH) _mismatch.value = true
                    else messages.tryEmit(e.message ?: "인증하지 못했어요. 다시 태그해 주세요.")
                }
            _verifying.value = false
        }
    }

    /** "다시 태그하기": 리더 모드를 다시 켠다. */
    fun retry() {
        _mismatch.value = false
    }
}

/** 피그마 nfcWaitingScreen · nfcSuccessScreen · nfcMismatchScreen (쇼퍼 · 픽업존 NFC 인증). */
@Composable
fun PickupNfcScreen(onBack: () -> Unit, onDone: () -> Unit, vm: PickupNfcViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val s by vm.state.collectAsStateWithLifecycle()
    val result by vm.result.collectAsStateWithLifecycle()
    val mismatch by vm.mismatch.collectAsStateWithLifecycle()
    val verifying by vm.verifying.collectAsStateWithLifecycle()
    var nfc by remember { mutableStateOf(nfcAvailability(context)) }
    // 설정에서 NFC 를 켜고 돌아오면 다시 확인한다.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { nfc = nfcAvailability(context) }
    LaunchedEffect(Unit) { vm.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }

    NfcReaderEffect(enabled = s is UiState.Success && result == null && !mismatch && !verifying, onTag = vm::onTag)

    when (val d = s) {
        UiState.Loading -> Column(Modifier.fillMaxSize().background(BcColor.Background)) {
            ShopperTopBar("픽업존 배달 인증", onBack)
            LoadingBox()
        }
        is UiState.Error -> Column(Modifier.fillMaxSize().background(BcColor.Background)) {
            ShopperTopBar("픽업존 배달 인증", onBack)
            ContentState(BcIcons.warning, "주문을 불러오지 못했어요", d.message, "다시 시도", { vm.load() })
        }
        is UiState.Success -> PickupNfcContent(
            d.data, result, onBack, onDone,
            mismatch = mismatch,
            onRetry = vm::retry,
            nfc = nfc,
            verifying = verifying,
            onOpenNfcSettings = {
                runCatching { context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }
                    .onFailure { context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
            },
            // NFC 가 없는 기기(에뮬레이터)에서 디버그 빌드일 때만 가짜 태그 버튼을 보여 준다.
            onTestTag = if (BuildConfig.DEBUG && nfc == NfcAvailability.Unsupported) vm::onTag else null,
        )
    }
}
/**
 * @param mismatch 이 주문의 보관함이 아닌 태그를 읽었을 때(피그마 nfcMismatchScreen). 판단은 서버가 한다.
 */
@Composable
fun PickupNfcContent(
    order: ShopperOrderDetailDto,
    result: PickupVerifyResponse?,
    onBack: () -> Unit,
    onDone: () -> Unit,
    mismatch: Boolean = false,
    onRetry: () -> Unit = {},
    nfc: NfcAvailability = NfcAvailability.Ready,
    verifying: Boolean = false,
    onOpenNfcSettings: () -> Unit = {},
    onTestTag: ((String) -> Unit)? = null,
) {
    Box(Modifier.fillMaxSize().background(BcColor.Background)) {
        Column(Modifier.fillMaxSize()) {
            ShopperTopBar("픽업존 배달 인증", onBack)
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp),
                verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
            ) {
                LockerCard(order)
                WaitingCard(verifying)
                if (nfc == NfcAvailability.Disabled) {
                    NoticeCard("NFC가 꺼져 있어요", "설정에서 NFC를 켜면 바로 태그를 기다려요.", NoticeTone.Error, icon = BcIcons.nfc)
                    BcButton("NFC 설정 열기", onOpenNfcSettings, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
                } else if (nfc == NfcAvailability.Unsupported) {
                    NoticeCard("이 기기는 NFC를 지원하지 않아요", "NFC가 있는 휴대폰으로 인증해 주세요.", NoticeTone.Error, icon = BcIcons.nfc)
                }
                if (onTestTag != null) {
                    Text("디버그 · 가짜 태그", style = BcType.label12, color = BcColor.Sub)
                    Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                        BcButton("맞는 보관함", { onTestTag(FAKE_LOCKER_TAG) }, Modifier.weight(1f), type = BcButtonType.Secondary)
                        BcButton("다른 보관함", { onTestTag(FAKE_WRONG_LOCKER_TAG) }, Modifier.weight(1f), type = BcButtonType.Secondary)
                    }
                }
                if (mismatch) {
                    val locker = order.lockerName?.substringAfterLast(' ') ?: "보관함"
                    NoticeCard("이 주문의 픽업존이 아니에요", "$locker 보관함의 태그에 다시 대 주세요.", NoticeTone.Error, icon = BcIcons.warning)
                } else {
                    NoticeCard("태그하기 전에 확인해요", "상품을 넣고 보관함 문을 닫아 주세요.", NoticeTone.Info, icon = BcIcons.location)
                }
            }
            if (mismatch) BottomActionBar { BcButton("다시 태그하기", onRetry, Modifier.fillMaxWidth(), type = BcButtonType.Secondary) }
        }
        if (result != null) DoneSheet(result, onDone)
    }
}

/** 피그마: "수성 픽업존 / A-03 보관함 · 1층 / 주문 #1024 · 민** 님" 테두리 카드. */
@Composable
private fun LockerCard(o: ShopperOrderDetailDto) {
    BcCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                Icon(BcIcons.location, null, tint = BcColor.Primary, modifier = Modifier.size(20.dp))
                Text(o.lockerName ?: "픽업존", style = BcType.title18, color = BcColor.Navy)
            }
            o.lockerAddress?.let { Text(it, style = BcType.body15Regular, color = BcColor.Text) }
            Text("주문 #${o.id} · ${NameMasker.mask(o.customerName)} 님", style = BcType.caption12, color = BcColor.Sub)
        }
    }
}

/** 피그마: 연파랑 카드 안 동심원 3개 + NFC 아이콘 + 안내 두 줄. */
@Composable
private fun WaitingCard(verifying: Boolean = false) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.InfoSurface).padding(vertical = BcSpace.lg.dp + BcSpace.sm.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.size(176.dp).border(1.dp, BcColor.Primary, CircleShape))
            Box(Modifier.size(136.dp).border(1.dp, BcColor.Primary, CircleShape))
            Box(Modifier.size(96.dp).clip(CircleShape).background(BcColor.Background).border(1.dp, BcColor.Primary, CircleShape), contentAlignment = Alignment.Center) {
                Icon(BcIcons.nfc, null, tint = BcColor.Primary, modifier = Modifier.size(40.dp))
            }
        }
        Spacer(Modifier.size(BcSpace.sm.dp))
        Text(if (verifying) "보관함을 확인하는 중이에요" else "NFC 태그를 기다리는 중이에요", style = BcType.title18, color = BcColor.Navy)
        Text(if (verifying) "휴대폰을 떼도 괜찮아요" else "보관함 태그에 휴대폰 뒷면을 대 주세요", style = BcType.caption12, color = BcColor.NeutralText)
    }
}

/** 피그마 nfcSuccessScreen 하단 시트. */
@Composable
private fun DoneSheet(r: PickupVerifyResponse, onDone: () -> Unit) {
    BcBottomSheet(onDismiss = {}) {
        SheetResultHeader(BcIcons.checkCircle, "배달 인증 완료", "${NameMasker.mask(r.customerName)} 님에게 수령 알림을 보냈어요.")
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.thumbnail.dp)).background(BcColor.Surface).padding(BcSpace.md.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(r.lockerName, style = BcType.body15Regular, color = BcColor.Text, modifier = Modifier.weight(1f))
            Text(formatKoreanTime(r.verifiedAt), style = BcType.caption12, color = BcColor.Sub)
        }
        BcButton("확인", onDone, Modifier.fillMaxWidth())
    }
}

// ---------------- 미리보기 ----------------

private val previewOrder get() = FakeShopperData.myOrders.first { it.id == 1019L }

@Preview(showBackground = true, heightDp = 800, name = "NFC 태그 대기")
@Composable
private fun PickupWaitingPreview() = BigCartTheme { PickupNfcContent(previewOrder, null, {}, {}) }

@Preview(showBackground = true, heightDp = 800, name = "NFC 다른 보관함")
@Composable
private fun PickupMismatchPreview() = BigCartTheme { PickupNfcContent(previewOrder, null, {}, {}, mismatch = true) }

@Preview(showBackground = true, heightDp = 800, name = "NFC 인증 완료")
@Composable
private fun PickupDonePreview() = BigCartTheme {
    PickupNfcContent(previewOrder, PickupVerifyResponse(1024, "A-03 보관함", "김민지", "2026-12-12T18:00:00"), {}, {})
}