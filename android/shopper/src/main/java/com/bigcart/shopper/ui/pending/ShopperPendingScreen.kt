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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcCard
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcType
import com.bigcart.shopper.ui.common.ShopperTopBar

/** 쇼퍼 가입 후 관리자 승인 전(LoginResponse.approved == false) 화면. 로그아웃은 app 이 넘겨준다. */
@Composable
fun ShopperPendingScreen(onLogout: () -> Unit, onVerifyMembership: () -> Unit = {}) {
    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        ShopperTopBar("쇼퍼 인증", onBack = null)
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            Icon(BcIcons.shield, null, tint = BcColor.Primary, modifier = Modifier.size(48.dp))
            Text("인증을 확인하고 있어요", style = BcType.title20, color = BcColor.Navy)
            Text(
                "회원권과 신분 확인이 끝나면 알림으로 알려 드릴게요.\n승인된 뒤 다시 로그인하면 주문을 받을 수 있어요.",
                style = BcType.body14Regular, color = BcColor.Sub, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            BcCard(Modifier.fillMaxWidth(), background = BcColor.InfoSurface, bordered = false) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("인증 쇼퍼가 하는 일", style = BcType.label12, color = BcColor.Primary)
                    Text("① 주문 수락 → ② 매장에서 품목별 담음·품절 표시", style = BcType.caption12, color = BcColor.Text)
                    Text("③ 영수증 촬영으로 결제 완료 → ④ 문 앞 배송", style = BcType.caption12, color = BcColor.Text)
                }
            }
        }
        // 회원권은 카메라로 뒷면을 찍어 기기에서 확인한다(사진·회원번호 미저장, 인증 1년 유효).
        BcButton("회원권 인증하기", onVerifyMembership, Modifier.fillMaxWidth().padding(horizontal = 16.dp), leadingIcon = BcIcons.camera)
        BcButton("로그아웃", onLogout, Modifier.fillMaxWidth().padding(16.dp).navigationBarsPadding(), type = BcButtonType.Secondary)
    }
}

private fun Modifier.navigationBarsPadding(): Modifier = this.then(Modifier.padding(bottom = 8.dp))
