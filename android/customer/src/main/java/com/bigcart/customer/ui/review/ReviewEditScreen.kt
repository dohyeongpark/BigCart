package com.bigcart.customer.ui.review

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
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
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.ProductThumb
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.navigation.Route
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.ReviewRule
import com.bigcart.customer.data.repository.ReviewRepository
import com.bigcart.customer.ui.auth.userMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ReviewEditUiState(
    val productName: String = "",
    val editing: Boolean = false,
    val loading: Boolean = false,
    val loadError: String? = null,
    /** 0 = 아직 안 고름. */
    val rating: Int = 0,
    val content: String = "",
    val saving: Boolean = false,
    val error: String? = null,
    val done: Boolean = false,
    /** 위 상품 카드의 "주문 #id". 모르면 줄을 줄인다. */
    val orderId: Long? = null,
    /** 상품 사진(서버 이미지). 없거나 실패하면 아이콘. */
    val imageUrl: String? = null,
    /** 수정 화면에서만 바뀐다: 서버가 더는 고칠 수 없다고 했으면(고치기 기한이 지남) false 이고 지우기만 된다. */
    val editable: Boolean = true,
    /** 기한 안내 한 줄. 서버가 준 날짜로 만든 문구이고, 날짜를 받지 못했으면 null(줄을 숨긴다). */
    val deadlineNote: String? = null,
) {
    /** 시안처럼 별점과 내용이 다 있어야 등록 버튼이 켜진다. 고칠 수 없는 글은 켜지지 않는다. */
    val canSave: Boolean get() = !saving && editable && rating > 0 && content.isNotBlank()
}

/** 쓰기 화면의 기한 안내. [until] 은 서버가 준 "쓸 수 있는 마지막 날"이다. */
internal fun writeDeadlineNote(until: String?): String? =
    ReviewRule.dayLabel(until)?.let { "${it}까지 쓸 수 있어요." }

/** 수정 화면의 기한 안내. 고칠 수 있는지([editable])와 마지막 날([until])은 서버가 준 값이다. */
internal fun editDeadlineNote(editable: Boolean, until: String?): String? {
    val day = ReviewRule.dayLabel(until)
    return when {
        !editable && day != null -> "고칠 수 있는 기간(${day}까지)이 지났어요. 지우기만 할 수 있어요."
        !editable -> "고칠 수 있는 기간이 지났어요. 지우기만 할 수 있어요."
        day != null -> "${day}까지 고칠 수 있어요. 지우기는 언제든 할 수 있어요."
        else -> null
    }
}

/** 입력칸에 넣을 글: 서버가 받지 않는 글자를 거르고 1000자에서 자른다(글자 반쪽이 남지 않게). */
internal fun reviewInput(v: String): String {
    val cut = ReviewRule.clean(v).take(ReviewRule.MAX_CONTENT)
    return if (cut.isNotEmpty() && cut.last().isHighSurrogate()) cut.dropLast(1) else cut
}

/** 별점 아래 문구. 0이면 고르라는 안내. */
internal fun ratingLabel(rating: Int): String = when (rating) {
    1 -> "1점 · 별로예요"
    2 -> "2점 · 그저 그래요"
    3 -> "3점 · 보통이에요"
    4 -> "4점 · 좋아요"
    5 -> "5점 · 아주 좋아요"
    else -> "별점을 선택해 주세요."
}

/** 상품평 작성·수정·삭제(F10·F12·F13). 쓸 수 있는지(수령 완료·본인 글)는 서버가 판단한다. */
@HiltViewModel
class ReviewEditViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: ReviewRepository,
) : ViewModel() {
    private val args = savedStateHandle.toRoute<Route.ReviewEdit>()
    private val _state = MutableStateFlow(ReviewEditUiState(
            productName = args.productName, editing = args.reviewId != null, orderId = args.orderId, imageUrl = args.imageUrl,
            deadlineNote = if (args.reviewId == null) writeDeadlineNote(args.writableUntil) else null,
        ),
    )
    val state = _state.asStateFlow()

    init { load() }

    /** 수정이면 쓴 글과 고칠 수 있는지(기한)를 불러와 채운다. */
    fun load() {
        val reviewId = args.reviewId ?: return
        _state.update { it.copy(loading = true, loadError = null) }
        viewModelScope.launch {
            repo.getReview(reviewId)
                .onSuccess { r ->
                    _state.update {
                        it.copy(
                            loading = false, rating = r.rating, content = r.content,
                            editable = r.editable, deadlineNote = editDeadlineNote(r.editable, r.editableUntil),
                        )
                    }
                }
                .onFailure { e -> _state.update { it.copy(loading = false, loadError = e.userMessage()) } }
        }
    }

    fun onRating(v: Int) = _state.update { if (it.editable) it.copy(rating = v.coerceIn(1, ReviewRule.MAX_RATING), error = null) else it }
    fun onContent(v: String) = _state.update { if (it.editable) it.copy(content = reviewInput(v), error = null) else it }

    fun save() {
        val s = _state.value
        if (s.saving || !s.editable) return
        if (s.rating == 0) { _state.update { it.copy(error = "별점을 골라 주세요.") }; return }
        val content = ReviewRule.normalize(s.content)
        if (content.isEmpty()) { _state.update { it.copy(error = "상품평을 입력해 주세요.") }; return }
        if (ReviewRule.lineCount(content) > ReviewRule.MAX_LINES) {
            _state.update { it.copy(error = "상품평은 ${ReviewRule.MAX_LINES}줄까지 쓸 수 있어요. 줄바꿈을 줄여 주세요.") }
            return
        }
        submit {
            val reviewId = args.reviewId
            if (reviewId == null) repo.createReview(args.productId, args.orderItemId, s.rating, content)
            else repo.updateReview(reviewId, s.rating, content)
        }
    }

    fun delete() {
        val reviewId = args.reviewId ?: return
        if (_state.value.saving) return
        submit { repo.deleteReview(reviewId) }
    }

    private fun submit(call: suspend () -> Result<Unit>) {
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            call()
                .onSuccess { _state.update { it.copy(saving = false, done = true) } }
                .onFailure { e ->
                    // 화면을 연 뒤에 고치기 기한이 지난 경우: 서버 답에 맞춰 입력을 잠근다.
                    val expired = (e as? ApiException)?.code == ApiErrorCode.REVIEW_EDIT_EXPIRED
                    _state.update { it.copy(saving = false, error = e.userMessage(), editable = it.editable && !expired) }
                }
        }
    }
}

/** 저장·삭제가 끝나면 주문 상세로 돌아간다(주문 상세는 다시 열릴 때 재조회한다). */
@Composable
fun ReviewEditScreen(onBack: () -> Unit, vm: ReviewEditViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.done) { if (s.done) onBack() }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    ReviewEditContent(
        s, confirmDelete, onBack,
        onRating = vm::onRating, onContent = vm::onContent, onSave = vm::save, onRetry = vm::load,
        onConfirmDelete = { confirmDelete = it },
        onDelete = { confirmDelete = false; vm.delete() },
    )
}

/** 상태 없는 본문(미리보기·스냅샷용). */
@Composable
fun ReviewEditContent(
    s: ReviewEditUiState,
    confirmDelete: Boolean,
    onBack: () -> Unit,
    onRating: (Int) -> Unit = {},
    onContent: (String) -> Unit = {},
    onSave: () -> Unit = {},
    onRetry: () -> Unit = {},
    onConfirmDelete: (Boolean) -> Unit = {},
    onDelete: () -> Unit = {},
) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(BcColor.Background).imePadding()) {
            DetailTopAppBar(if (s.editing) "상품평 수정" else "상품평 쓰기", onBack)
            when {
                s.loading -> LoadingBox()
                s.loadError != null -> ContentState(BcIcons.warning, "상품평을 불러오지 못했어요", s.loadError, "다시 시도", onRetry)
                else -> {
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(BcSpace.lg.dp),
                        verticalArrangement = Arrangement.spacedBy(BcSpace.lg.dp),
                    ) {
                        ProductCard(s.productName, s.orderId, s.imageUrl)
                        Text("상품은 어땠나요?", style = BcType.title20, color = BcColor.Navy)
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            RatingPicker(s.rating, onRating, enabled = s.editable)
                            Text(
                                ratingLabel(s.rating),
                                style = if (s.rating > 0) BcType.body14Medium else BcType.body14Regular,
                                color = if (s.rating > 0) BcColor.Text else BcColor.Sub,
                            )
                        }
                        Text("후기", style = BcType.title18, color = BcColor.Navy, modifier = Modifier.padding(top = BcSpace.sm.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                            ReviewTextField(s.content, onContent, enabled = s.editable)
                            Text(
                                "${s.content.length}/${ReviewRule.MAX_CONTENT}자 · 최대 ${ReviewRule.MAX_LINES}줄",
                                style = BcType.caption12, color = BcColor.Sub, modifier = Modifier.align(Alignment.End),
                            )
                        }
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.button.dp)).background(BcColor.InfoSurface).padding(BcSpace.md.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text("공개되는 글이에요.", style = BcType.label12, color = BcColor.Navy)
                            Text("주소나 전화번호 등 개인정보는 빼 주세요. 작성자는 닉네임으로 보여요.", style = BcType.caption12, color = BcColor.Sub)
                            s.deadlineNote?.let { Text(it, style = BcType.caption12, color = if (s.editable) BcColor.Sub else BcColor.ErrorText) }
                        }
                        s.error?.let { Text(it, style = BcType.caption12, color = BcColor.ErrorText) }
                    }
                    HorizontalDivider(color = BcColor.Line)
                    BottomActionBar {
                        Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                            // 고치기 기한이 지난 글은 지우기만 남긴다.
                            if (s.editing) {
                                BcButton(
                                    "삭제", { onConfirmDelete(true) }, if (s.editable) Modifier else Modifier.weight(1f),
                                    type = BcButtonType.Secondary, enabled = !s.saving,
                                )
                            }
                            if (s.editable) {
                                BcButton(
                                    when { s.saving -> "저장 중..."; s.editing -> "상품평 수정"; else -> "상품평 등록" },
                                    onSave, Modifier.weight(1f), enabled = s.canSave,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (confirmDelete) {
            BcBottomSheet({ onConfirmDelete(false) }) {
                Text("상품평을 삭제할까요?", style = BcType.title20, color = BcColor.Navy)
                Text("삭제한 상품평은 되돌릴 수 없어요.", style = BcType.body14Regular, color = BcColor.Text)
                BcButton("삭제", onDelete, Modifier.fillMaxWidth())
                BcButton("취소", { onConfirmDelete(false) }, Modifier.fillMaxWidth(), type = BcButtonType.Text)
            }
        }
    }
}

@Composable
private fun RatingPicker(rating: Int, onRating: (Int) -> Unit, enabled: Boolean = true) {
    Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
        (1..ReviewRule.MAX_RATING).forEach { n ->
            Box(Modifier.size(52.dp).clickable(enabled = enabled, role = Role.Button) { onRating(n) }, contentAlignment = Alignment.Center) {
                Icon(
                    if (n <= rating) Icons.Filled.Star else Icons.Outlined.StarOutline, "별점 ${n}점",
                    tint = if (n <= rating) BcColor.Star else BcColor.Neutral, modifier = Modifier.size(40.dp),
                )
            }
        }
    }
}

/** 여러 줄 입력칸. 공통 BcTextField 는 한 줄용이라 같은 색으로 여기서 그린다. 글이 있으면 테두리를 파랗게 둔다(시안). */
@Composable
private fun ReviewTextField(value: String, onValueChange: (String) -> Unit, enabled: Boolean = true) {
    OutlinedTextField(
        value = value, onValueChange = onValueChange,
        // 고칠 수 없는 글은 읽기만 한다(꺼진 칸처럼 흐리게 하지 않고 글자를 그대로 보여 준다).
        readOnly = !enabled,
        placeholder = { Text("맛이나 용량은 어땠나요?\n장보기를 고민하는 분께 알려 주세요.", style = BcType.body15Regular) },
        textStyle = BcType.body15Regular,
        shape = RoundedCornerShape(BcRadius.button.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = BcColor.Primary,
            unfocusedBorderColor = if (value.isEmpty()) BcColor.Line else BcColor.Primary,
            cursorColor = BcColor.Primary,
            focusedPlaceholderColor = BcColor.Sub, unfocusedPlaceholderColor = BcColor.Sub,
        ),
        modifier = Modifier.fillMaxWidth().heightIn(min = 156.dp),
    )
}

/** 시안 위쪽 상품 카드: 사진 + 이름 + "주문 #id · 배달 완료". */
@Composable
private fun ProductCard(name: String, orderId: Long?, imageUrl: String?) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface).padding(BcSpace.md.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        ProductThumb(ProductVisual.art(name), Modifier.size(52.dp), iconSize = 22, imageUrl = imageUrl)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, style = BcType.body15Medium, color = BcColor.Text)
            Text(listOfNotNull(orderId?.let { "주문 #$it" }, "배달 완료").joinToString(" · "), style = BcType.caption12, color = BcColor.Sub)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ReviewReadyPreview() = BigCartTheme {
    ReviewEditContent(ReviewEditUiState(productName = "무항생제 특란 30구", orderId = 1024), confirmDelete = false, onBack = {})
}

@Preview(showBackground = true)
@Composable
private fun ReviewFilledPreview() = BigCartTheme {
    ReviewEditContent(
        ReviewEditUiState(productName = "무항생제 특란 30구", orderId = 1024, rating = 5, content = "알이 큼직하고 삶아도 고소해요.\n아침마다 챙겨 먹기 좋아요."),
        confirmDelete = false, onBack = {},
    )
}

@Preview(showBackground = true)
@Composable
private fun ReviewWriteDeadlinePreview() = BigCartTheme {
    ReviewEditContent(
        ReviewEditUiState(productName = "무항생제 특란 30구", orderId = 1024, deadlineNote = writeDeadlineNote("2026-12-28")),
        confirmDelete = false, onBack = {},
    )
}

@Preview(showBackground = true)
@Composable
private fun ReviewEditExpiredPreview() = BigCartTheme {
    ReviewEditContent(
        ReviewEditUiState(
            productName = "무항생제 특란 30구", orderId = 1024, editing = true, rating = 4, content = "알이 큼직하고 삶아도 고소해요.",
            editable = false, deadlineNote = editDeadlineNote(false, "2027-02-26"),
        ),
        confirmDelete = false, onBack = {},
    )
}
