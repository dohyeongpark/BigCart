package com.bigcart.customer.ui.product

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcCheckRow
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcTextField
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.dto.ReviewDto
import com.bigcart.core.network.dto.ReviewReportReason
import com.bigcart.core.network.dto.ReviewReportRule

/**
 * 상품평 신고 창의 상태. 사유를 고르고(기타면 설명까지 적고) 보낸다.
 *
 * @param error 보내다 실패했을 때 창 안에 보일 문구. 창을 닫아야 하는 실패는 [reportClosingMessage] 로 따로 알린다
 */
data class ReviewReportUi(
    val review: ReviewDto,
    val reason: ReviewReportReason? = null,
    val detail: String = "",
    val sending: Boolean = false,
    val error: String? = null,
) {
    /** 사유를 골랐고, 설명이 꼭 필요한 사유면 설명도 적었을 때만 보낼 수 있다. */
    val canSubmit: Boolean
        get() = reason != null && !sending && (!reason.requiresDetail || detail.isNotBlank())

    /** 서버로 보낼 설명. 앞뒤 공백을 떼고, 비어 있으면 보내지 않는다. */
    val detailToSend: String?
        get() = detail.trim().ifEmpty { null }
}

/** 설명 칸에 넣을 수 있는 글자로 바꾼다: 서버가 한 줄만 받으므로 줄바꿈은 빈칸으로, 200자까지. */
fun reportDetailInput(text: String): String =
    text.replace('\n', ' ').replace('\r', ' ').take(ReviewReportRule.MAX_DETAIL)

/**
 * 다시 보내도 결과가 같은 실패(이미 신고함, 내 글, 하루 상한, 지워진 글)면 창을 닫고 보여 줄 문구.
 * 다시 시도할 수 있는 실패(연결 끊김 등)는 null 이고 창 안에 문구를 보인다.
 */
fun reportClosingMessage(code: ApiErrorCode?): String? = when (code) {
    ApiErrorCode.REVIEW_ALREADY_REPORTED, ApiErrorCode.REVIEW_REPORT_OWN, ApiErrorCode.REVIEW_REPORT_LIMIT_EXCEEDED -> code.message
    ApiErrorCode.NOT_FOUND -> "이미 지워진 상품평이에요."
    else -> null
}

const val REPORT_DONE_MESSAGE = "신고를 접수했어요. 관리자가 확인할게요."

/** 상품평 행 오른쪽에 점 세 개 메뉴를 붙인다. 메뉴에는 "신고하기" 하나가 있다. */
@Composable
internal fun ReportableReviewRow(onReport: () -> Unit, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.weight(1f)) { content() }
        Box {
            Icon(
                Icons.Filled.MoreVert, "상품평 메뉴", tint = BcColor.Neutral,
                modifier = Modifier.clip(CircleShape).clickable { open = true }.padding(BcSpace.sm.dp).size(BcSpace.lg.dp),
            )
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = BcColor.Background) {
                DropdownMenuItem(
                    text = { Text("신고하기", style = BcType.body14Regular, color = BcColor.Text) },
                    onClick = { open = false; onReport() },
                )
            }
        }
    }
}

/** 신고 창. [ui] 가 null 이면 아무것도 그리지 않는다. */
@Composable
internal fun ReviewReportDialog(
    ui: ReviewReportUi?,
    onReason: (ReviewReportReason) -> Unit,
    onDetail: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
) {
    if (ui == null) return
    Dialog(onDismissRequest = onDismiss) { ReviewReportCard(ui, onReason, onDetail, onDismiss, onSubmit) }
}

/** 신고 창의 내용: 신고할 글, 사유 고르기, 설명, [취소] / [신고하기]. */
@Composable
internal fun ReviewReportCard(
    ui: ReviewReportUi,
    onReason: (ReviewReportReason) -> Unit,
    onDetail: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
) {
    val shape = RoundedCornerShape(BcRadius.card.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(BcColor.Background)
            .verticalScroll(rememberScrollState()).padding(BcSpace.lg.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Text("상품평 신고", style = BcType.title18, color = BcColor.Navy)
        Text(
            "${ui.review.authorNickname} · ${ui.review.content}",
            style = BcType.caption12, color = BcColor.Sub, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.thumbnail.dp))
                .background(BcColor.Surface).padding(BcSpace.md.dp),
        )
        Text("신고하는 이유를 골라 주세요", style = BcType.body14Medium, color = BcColor.Text)
        Column {
            ReviewReportReason.entries.forEach { reason ->
                // 하나만 고르는 목록이라 이미 고른 사유를 다시 눌러도 그대로 둔다.
                BcCheckRow(ui.reason == reason, { onReason(reason) }, reason.label, Modifier.fillMaxWidth())
            }
        }
        BcTextField(
            ui.detail, onDetail,
            label = if (ui.reason?.requiresDetail == true) "어떤 문제인지 적어 주세요 (필수)" else "설명 (선택)",
            supportingText = "${ui.detail.length}/${ReviewReportRule.MAX_DETAIL}",
        )
        ui.error?.let { Text(it, style = BcType.caption12, color = BcColor.ErrorText) }
        Text(
            "신고해도 상품평은 바로 내려가지 않고 관리자가 확인해요. 누가 신고했는지는 다른 사람에게 보이지 않아요.",
            style = BcType.caption11, color = BcColor.Sub,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
            BcButton("취소", onDismiss, Modifier.weight(1f), type = BcButtonType.Tonal, enabled = !ui.sending)
            BcButton(
                if (ui.sending) "보내는 중…" else "신고하기", onSubmit, Modifier.weight(1f),
                type = BcButtonType.Danger, enabled = ui.canSubmit,
            )
        }
    }
}

internal val previewReportedReview = ReviewDto(8, "정○○", 1, "광고 문의는 아래 번호로 연락 주세요. 싸게 드려요.", "2026-12-04T12:00:00")

@Preview(showBackground = true)
@Composable
private fun ReviewReportEmptyPreview() = BigCartTheme {
    ReviewReportCard(ReviewReportUi(previewReportedReview), {}, {}, {}, {})
}

@Preview(showBackground = true)
@Composable
private fun ReviewReportOtherPreview() = BigCartTheme {
    ReviewReportCard(ReviewReportUi(previewReportedReview, ReviewReportReason.OTHER), {}, {}, {}, {})
}

@Preview(showBackground = true)
@Composable
private fun ReviewReportErrorPreview() = BigCartTheme {
    ReviewReportCard(
        ReviewReportUi(previewReportedReview, ReviewReportReason.SPAM, "같은 글을 여러 상품에 올렸어요", error = "네트워크 연결을 확인해 주세요."),
        {}, {}, {}, {},
    )
}

@Preview(showBackground = true)
@Composable
private fun ReviewReportSendingPreview() = BigCartTheme {
    ReviewReportCard(ReviewReportUi(previewReportedReview, ReviewReportReason.ABUSE, sending = true), {}, {}, {}, {})
}

@Preview(showBackground = true)
@Composable
private fun ReportableReviewRowPreview() = BigCartTheme {
    ReportableReviewRow({}) { Text(previewReportedReview.content, style = BcType.caption12, color = BcColor.Text, modifier = Modifier.padding(BcSpace.sm.dp)) }
}
