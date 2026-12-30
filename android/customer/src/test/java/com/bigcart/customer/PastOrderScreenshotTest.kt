package com.bigcart.customer

import androidx.compose.runtime.Composable
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.customer.ui.mypage.NicknameEditContent
import com.bigcart.customer.ui.mypage.NicknameEditUiState
import com.bigcart.customer.ui.review.ReviewEditContent
import com.bigcart.customer.ui.review.ReviewEditUiState
import com.bigcart.customer.ui.review.editDeadlineNote
import com.bigcart.customer.ui.review.writeDeadlineNote
import org.junit.Rule
import org.junit.Test

/** 상품평 작성·수정(SCRUM-22)과 닉네임 변경(SCRUM-64) 화면 PNG. 피그마에 없는 화면이라 공통 컴포넌트로 만들었다. */
class PastOrderScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    private fun shot(name: String, content: @Composable () -> Unit) = paparazzi.snapshot(name) { BigCartTheme { content() } }

    private fun review(name: String, s: ReviewEditUiState, confirmDelete: Boolean = false) = shot(name) { ReviewEditContent(s, confirmDelete, {}) }
    private val written = ReviewEditUiState("플레인 베이글 12입", editing = true, rating = 4, content = "쫄깃하고 커서 하나로도 든든해요. 냉동해 두고 먹어요.")

    @Test fun review_new() = review("review_new", ReviewEditUiState("플레인 베이글 12입"))
    @Test fun review_edit() = review("review_edit", written)
    @Test fun review_delete() = review("review_delete", written, confirmDelete = true)
    /** 쓰기 화면: 서버가 준 마지막 날 안내. */
    @Test fun review_writeDeadline() = review(
        "review_writeDeadline",
        ReviewEditUiState("플레인 베이글 12입", deadlineNote = writeDeadlineNote("2026-12-28")),
    )
    /** 고치기 기한이 지난 글: 읽기만 되고 삭제 버튼만 남는다. */
    @Test fun review_editExpired() = review(
        "review_editExpired",
        written.copy(editable = false, deadlineNote = editDeadlineNote(false, "2027-02-26")),
    )
    @Test fun review_error() = review("review_error", ReviewEditUiState("플레인 베이글 12입", editing = true, loadError = "네트워크 연결을 확인해 주세요."))

    private fun nickname(name: String, s: NicknameEditUiState) = shot(name) { NicknameEditContent(s, {}, {}, {}, {}, {}) }

    @Test fun nickname_available() = nickname("nickname_available", NicknameEditUiState(loading = false, current = "장보기왕", input = "대구장보기", available = true))
    @Test fun nickname_duplicated() = nickname("nickname_duplicated", NicknameEditUiState(loading = false, input = "빅카트", available = false))
}
