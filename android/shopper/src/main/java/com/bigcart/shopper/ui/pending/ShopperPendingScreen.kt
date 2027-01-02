package com.bigcart.shopper.ui.pending

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcCard
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.fcm.FcmEventBus
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.MembershipStatusDto
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.ui.common.ShopperTopBar
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 쇼퍼 승인 상태. 서버 GET /api/shoppers/membership 의 status 만 보고 나눈다(앱이 승인을 판단하지 않는다).
 * 승인(APPROVED)일 때만 쇼퍼 홈(주문 받기)으로 간다.
 */
sealed interface ShopperApproval {
    data object Loading : ShopperApproval
    /** 아직 회원권 사진을 내지 않았다 → 회원권 인증 화면으로. */
    data object NotSubmitted : ShopperApproval
    /** 관리자 심사 중. */
    data object Pending : ShopperApproval
    data class Rejected(val reason: String?) : ShopperApproval
    /** 승인 뒤 1년이 지났다(서버 EXPIRED). [validUntil] 은 마지막 유효일(yyyy-MM-dd), 없으면 null. 다시 제출해야 한다. */
    data class Expired(val validUntil: String?) : ShopperApproval
    /** 관리자가 승인을 취소했고 효력이 생겼다(서버 REVOKED). 다시 제출해야 한다. */
    data class Revoked(val reason: String?) : ShopperApproval
    /** 앱이 모르는 서버 상태. 심사 중이나 승인으로 짐작하지 않고 새로고침만 둔다. */
    data class Unknown(val status: String) : ShopperApproval
    data object Approved : ShopperApproval
    data class Error(val message: String) : ShopperApproval

    companion object {
        /** 서버 status → 화면 상태. 모르는 값은 승인·심사 중으로 짐작하지 않는다. */
        fun from(dto: MembershipStatusDto): ShopperApproval = when (val status = dto.status) {
            null -> NotSubmitted
            "APPROVED" -> Approved
            "REJECTED" -> Rejected(dto.rejectReason)
            "PENDING" -> Pending
            "EXPIRED" -> Expired(dto.validUntil?.take(10))
            "REVOKED" -> Revoked(dto.revocation?.reason)
            else -> Unknown(status)
        }
    }
}

@HiltViewModel
class ShopperPendingViewModel @Inject constructor(private val repo: ShopperRepository) : ViewModel() {
    private val _state = MutableStateFlow<ShopperApproval>(ShopperApproval.Loading)
    val state = _state.asStateFlow()

    init {
        // 심사 결과 푸시가 오면 바로 반영한다(승인이면 쇼퍼 홈으로 넘어간다).
        viewModelScope.launch { FcmEventBus.events.collect { refresh() } }
    }

    /** 화면에 들어오거나 돌아올 때마다 서버에서 다시 읽는다(관리자 승인은 앱 밖에서 일어난다). */
    fun refresh() = viewModelScope.launch {
        repo.getMembershipStatus()
            .onSuccess { _state.value = ShopperApproval.from(it) }
            .onFailure { e -> _state.value = ShopperApproval.Error((e as? ApiException)?.code?.message ?: "인증 상태를 불러오지 못했어요.") }
    }
}

/** 쇼퍼 로그인 후 승인 전(LoginResponse.approved == false) 화면. 서버 상태가 APPROVED 가 되면 [onApproved] 로 쇼퍼 홈에 간다. */
@Composable
fun ShopperPendingScreen(
    onLogout: () -> Unit,
    onVerifyMembership: () -> Unit = {},
    onApproved: () -> Unit = {},
    vm: ShopperPendingViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    LaunchedEffect(state) { if (state == ShopperApproval.Approved) onApproved() }
    ShopperPendingContent(state, onLogout, onVerifyMembership, onRefresh = { vm.refresh() })
}

@Composable
fun ShopperPendingContent(
    state: ShopperApproval,
    onLogout: () -> Unit,
    onVerifyMembership: () -> Unit = {},
    onRefresh: () -> Unit = {},
) {
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        ShopperTopBar("쇼퍼 인증", onBack = null)
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(BcSpace.xl.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp, Alignment.CenterVertically),
        ) {
            when (state) {
                ShopperApproval.Loading -> Headline(BcIcons.clock, "인증 상태를 확인하고 있어요", "잠시만 기다려 주세요.")
                ShopperApproval.NotSubmitted -> Headline(BcIcons.shield, "회원권 인증이 필요해요", "코스트코 회원 카드 뒷면을 찍어 올리면\n관리자가 확인한 뒤 주문을 받을 수 있어요.")
                ShopperApproval.Pending -> Headline(BcIcons.clock, "관리자가 확인하고 있어요", "회원권 사진을 받았어요.\n승인되면 알림으로 알려 드리고 바로 주문을 받을 수 있어요.")
                is ShopperApproval.Expired -> Headline(BcIcons.warning, "인증이 만료됐어요", (state.validUntil?.let { "${it.replace('-', '.')}까지 유효했어요.\n" } ?: "") + "카드 뒷면을 다시 찍어 올리면 관리자가 확인해요.")
                is ShopperApproval.Unknown -> Headline(BcIcons.warning, "인증 상태를 확인할 수 없어요", "잠시 후 새로고침해 주세요. 계속되면 고객센터로 문의해 주세요.")
                is ShopperApproval.Rejected -> {
                    Headline(BcIcons.warning, "회원권 인증이 반려됐어요", "사유를 확인하고 카드 뒷면을 다시 찍어 주세요.")
                    NoticeCard(state.reason ?: "반려 사유가 없어요.", "반려 사유", NoticeTone.Error, icon = BcIcons.warning)
                }
                is ShopperApproval.Revoked -> {
                    Headline(BcIcons.warning, "회원권 승인이 취소됐어요", "사유를 확인하고 카드 뒷면을 다시 찍어 올리면\n관리자가 다시 확인해요.")
                    NoticeCard(state.reason ?: "취소 사유가 없어요.", "취소 사유", NoticeTone.Error, icon = BcIcons.warning)
                }
                ShopperApproval.Approved -> Headline(BcIcons.checkCircle, "승인됐어요", "주문 받기 화면으로 이동해요.")
                is ShopperApproval.Error -> {
                    Headline(BcIcons.warning, "인증 상태를 불러오지 못했어요", state.message)
                }
            }
            Spacer(Modifier.height(BcSpace.sm.dp))
            BcCard(Modifier.fillMaxWidth(), background = BcColor.InfoSurface, bordered = false) {
                Column(verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                    Text("인증 쇼퍼가 하는 일", style = BcType.label12, color = BcColor.Primary)
                    Text("① 주문 수락 → ② 매장에서 품목별 담음·품절 표시", style = BcType.caption12, color = BcColor.Text)
                    Text("③ 영수증 촬영으로 결제 완료 → ④ 문 앞 배송", style = BcType.caption12, color = BcColor.Text)
                }
            }
        }
        Column(Modifier.navigationBarsPadding().padding(BcSpace.lg.dp), verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
            when (state) {
                // 피그마 12-21 ShopperApprovalUnverified·Rejected: "멤버십 인증하기"·"멤버십 다시 인증하기" → 재인증 촬영.
                ShopperApproval.NotSubmitted -> BcButton("멤버십 인증하기", onVerifyMembership, Modifier.fillMaxWidth(), leadingIcon = BcIcons.camera)
                is ShopperApproval.Rejected, is ShopperApproval.Expired, is ShopperApproval.Revoked -> BcButton("멤버십 다시 인증하기", onVerifyMembership, Modifier.fillMaxWidth(), leadingIcon = BcIcons.camera)
                // 피그마 12-21 ShopperApprovalPending: [확인] → 로그인 화면.
                ShopperApproval.Pending -> BcButton("확인", onLogout, Modifier.fillMaxWidth())
                is ShopperApproval.Error, is ShopperApproval.Unknown -> BcButton("승인 상태 새로고침", onRefresh, Modifier.fillMaxWidth())
                else -> Unit
            }
            if (state != ShopperApproval.Pending) {
                BcButton("로그아웃", onLogout, Modifier.fillMaxWidth().padding(bottom = BcSpace.sm.dp), type = BcButtonType.Secondary)
            }
        }
    }
}

@Composable
private fun Headline(icon: ImageVector, title: String, body: String) {
    Icon(icon, null, tint = BcColor.Primary, modifier = Modifier.size(48.dp))
    Text(title, style = BcType.title20, color = BcColor.Navy)
    Text(body, style = BcType.body14Regular, color = BcColor.Sub, textAlign = TextAlign.Center)
}

@Preview(showBackground = true)
@Composable
private fun PendingPreview() = BigCartTheme { ShopperPendingContent(ShopperApproval.Pending, onLogout = {}) }

@Preview(showBackground = true)
@Composable
private fun RejectedPreview() = BigCartTheme { ShopperPendingContent(ShopperApproval.Rejected("사진이 흐려요"), onLogout = {}) }

@Preview(showBackground = true)
@Composable
private fun NotSubmittedPreview() = BigCartTheme { ShopperPendingContent(ShopperApproval.NotSubmitted, onLogout = {}) }

@Preview(showBackground = true)
@Composable
private fun ExpiredPreview() = BigCartTheme { ShopperPendingContent(ShopperApproval.Expired("2026-12-16"), onLogout = {}) }

@Preview(showBackground = true)
@Composable
private fun RevokedPreview() = BigCartTheme { ShopperPendingContent(ShopperApproval.Revoked("다른 사람의 카드로 확인됐어요"), onLogout = {}) }
