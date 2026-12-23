package com.bigcart.shopper.ui.receipt

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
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
import com.bigcart.core.designsystem.BcTextField
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.designsystem.SectionHeader
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.navigation.Route
import com.bigcart.core.network.dto.ReceiptSummaryRequest
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.shopper.ui.common.splitText
import com.bigcart.shopper.data.fake.FakeShopperData
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.device.ReceiptCameraPreview
import com.bigcart.shopper.device.decodeThumb
import com.bigcart.shopper.device.hasPermission
import com.bigcart.shopper.device.readJpeg
import com.bigcart.shopper.device.rememberReceiptCameraState
import com.bigcart.shopper.receipt.OcrFragment
import com.bigcart.shopper.receipt.OrderLineInput
import com.bigcart.shopper.receipt.PhotoQuality
import com.bigcart.shopper.receipt.ReceiptMatch
import com.bigcart.shopper.receipt.ReceiptMatcher
import com.bigcart.shopper.receipt.ReceiptReader
import com.bigcart.shopper.ui.common.ShopperTopBar
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/*
 * 피그마 receipt 흐름(15장). 촬영(CameraX)·갤러리(Photo Picker)·사진 모음과
 * 영수증 읽기·대조(A03, 명세 4장: ML Kit 한국어 OCR + receipt 패키지 ReceiptMatcher)는 기기에서 한다(2026-12-14 확정).
 * 사진은 서버로 보내지 않는다. 서버는 대조하지 않고, 기기가 만든 요약(일치 품목 수·품목별 금액·인식 합계)을 기록만 한다.
 * 결제 완료(PAID) 판단·금액은 서버 값이다. 영수증 요약은 결제 조건이 아니라서 저장이 실패해도 결제는 진행한다.
 */

/** 영수증 사진 한 장. [label] "1 · 윗부분", [caption] "카메라 촬영". [image] 는 기기 OCR 용 JPEG(미리보기에선 null). */
data class ReceiptPhoto(val label: String, val caption: String, val selected: Boolean = false, val image: ByteArray? = null)

/**
 * 품목 대조 한 줄. [matched] 는 기기 대조 결과(이름·수량), [found] 는 영수증에서 그 품목 줄을 찾았는지,
 * [confirmed] 는 불일치 품목을 쇼퍼가 영수증을 보고 직접 확인했는지. 금액은 참고용(매장 가격이 다를 수 있음).
 */
data class ReceiptLine(
    val name: String,
    val recognizedAmount: Int,
    val orderAmount: Int,
    val matched: Boolean,
    val orderItemId: Long = 0,
    val found: Boolean = true,
    val confirmed: Boolean = false,
    /** 영수증 기준 수량(시안 12-21 "수량 N개"). */
    val quantity: Int = 1,
    /** 같은 품목이 두 번 읽혔다(시안 ReceiptDuplicate). 삭제하거나 수정해야 결제 완료를 누를 수 있다. */
    val duplicate: Boolean = false,
    /** 접수한 주문 수량(서버 값). 쇼퍼가 추가한 줄처럼 주문 품목이 아니면 null. */
    val orderQuantity: Int? = null,
) {
    /** 영수증에 찍힌 개수가 주문 수량보다 적다. 못 찾은 품목은 개수를 모르므로 넣지 않는다. */
    val short: Boolean get() = found && !matched && orderQuantity != null && quantity < orderQuantity

    /** 쇼퍼가 [＋ 상품 추가] 로 넣은 줄(주문 품목이 아님). 영수증 요약의 품목별 금액에는 넣지 않는다. */
    val added: Boolean get() = orderItemId <= 0
}

/** 삭제한 줄과 원래 자리(시안 Receipt…Removed… 의 [삭제 취소]). */
data class RemovedLine(val index: Int, val line: ReceiptLine)

/** 영수증 대조 결과. [orderTotal] 은 서버 값(상품 금액 − 품절 환불). [totalFound] 가 false 면 합계 줄을 못 읽어 줄 금액을 더한 값. */
data class ReceiptCheck(
    val lines: List<ReceiptLine>,
    val matchedCount: Int,
    val recognizedTotal: Int,
    val orderTotal: Int,
    val soldOutText: String?,
    val totalFound: Boolean = true,
    /** 영수증에서 읽은 구매 일시(예: "2024.03.24 12:58"). 못 읽었으면 null. */
    val purchasedAt: String? = null,
    /** 영수증에서 읽은 상품·할인 줄(개인정보 제거 후). */
    val readItems: List<ReadReceiptItem> = emptyList(),
) {
    val allMatched: Boolean get() = matchedCount == lines.size

    /** 일치했거나 쇼퍼가 직접 확인해서 결제 완료를 누를 수 있다. */
    val allChecked: Boolean get() = lines.all { (it.matched || it.confirmed) && !it.duplicate }

    /** 아직 확인이 필요한 품목 수. */
    val needCheckCount: Int get() = lines.count { (!it.matched && !it.confirmed) || it.duplicate }

    /** 중복으로 읽힌 품목 이름(없으면 null). */
    val duplicateName: String? get() = lines.firstOrNull { it.duplicate }?.name

    /**
     * 줄을 고치거나 지우거나 더한 뒤의 결과. 일치 수는 다시 세고, 합계 줄을 읽었으면 영수증 합계는 그대로 둔다
     * (못 읽었으면 남은 줄의 영수증 금액을 더해 보여 준다, 참고용). 결제 금액은 서버 값이라 여기서 바꾸지 않는다.
     */
    fun withLines(newLines: List<ReceiptLine>) = copy(
        lines = newLines,
        matchedCount = newLines.count { it.matched },
        recognizedTotal = if (totalFound) recognizedTotal else newLines.sumOf { it.recognizedAmount },
    )
}

/** 영수증에서 읽은 한 줄. [amount] 가 음수면 할인 줄. */
data class ReadReceiptItem(val name: String, val quantity: Int?, val unitPrice: Int?, val amount: Int)

/** 대조 대상: 담은 품목(품절 제외). 금액은 서버가 준 단가 × 수량. 소분 구매는 서버가 참여자 몫이 아니라 살 묶음을 품목으로 준다. */
fun ShopperOrderDetailDto.receiptInputs() = items.filter { it.status == ItemStatus.PICKED }.map {
    OrderLineInput(it.orderItemId, it.name, it.quantity, it.price * it.quantity)
}

/** 기기 대조 결과를 화면 모델로. 합계 줄을 못 읽었으면 읽은 줄 금액을 더해 보여 준다. */
fun ReceiptMatch.toCheck(order: ShopperOrderDetailDto): ReceiptCheck {
    val soldOut = order.items.filter { it.status == ItemStatus.SOLD_OUT }
    return ReceiptCheck(
        lines = lines.map { l ->
            // 영수증에 찍힌 개수를 보여 준다. 못 읽었을 때만 주문 수량.
            ReceiptLine(
                l.name, l.recognizedAmount ?: 0, l.orderAmount, l.matched, l.orderItemId,
                found = l.found, quantity = l.recognizedQuantity ?: l.quantity, orderQuantity = l.quantity,
            )
        },
        // TODO: ReceiptMatcher 가 같은 품목을 두 번 읽었을 때 duplicate 줄을 만들어 주면 시안 ReceiptDuplicate 가 실제로 뜬다(지금은 미리보기 데이터만).
        matchedCount = matchedCount,
        recognizedTotal = recognizedTotal ?: lines.sumOf { it.recognizedAmount ?: 0 },
        orderTotal = order.itemsAmount - order.refundAmount,
        soldOutText = soldOut.takeIf { it.isNotEmpty() }?.let { "${it.joinToString { i -> i.name }} · ${order.refundAmount.toWon()} 자동 환불" },
        totalFound = recognizedTotal != null,
        purchasedAt = receipt?.let { r ->
            listOfNotNull(
                r.date?.let { "%d.%02d.%02d".format(it.year, it.monthValue, it.dayOfMonth) },
                r.time?.let { "%02d:%02d".format(it.hour, it.minute) },
            ).joinToString(" ").ifEmpty { null }
        },
        readItems = receipt?.items.orEmpty().map { ReadReceiptItem(it.name.ifEmpty { "이름을 읽지 못함" }, it.quantity, it.unitPrice, it.amount) },
    )
}

/**
 * 서버에 저장할 영수증 요약. 기기가 읽은 값을 그대로 보내고 앱은 금액을 계산하지 않는다.
 * 합계 줄을 못 읽었으면(줄 금액을 더한 값이라) 합계는 보내지 않는다.
 * 화면 모델은 못 읽은 금액을 0 으로 담고 금액 수정 시트도 0 을 받으므로, 0 이하 금액은 모름으로 보고 품목에서 뺀다.
 */
fun ReceiptCheck.toSummaryRequest() = ReceiptSummaryRequest(
    matchedCount = matchedCount,
    recognizedTotal = recognizedTotal.takeIf { totalFound },
    itemPrices = lines.filter { it.recognizedAmount > 0 && !it.added }.associate { it.orderItemId to it.recognizedAmount },
)

/** n 번째(1부터) 사진 이름. 위에서 아래 순서로 찍는다는 안내에 맞춘다. */
fun receiptPhotoLabel(n: Int) = "$n · " + when (n) {
    1 -> "윗부분"
    2 -> "아랫부분"
    else -> "추가 부분"
}

/** 화면 단계. */
sealed interface ReceiptStep {
    /** 피그마 receiptCaptureScreen(첫 장) / receiptCaptureNextScreen·ThirdScreen(이어 찍기). */
    data class Capture(val continued: Boolean) : ReceiptStep
    /** 피그마 receiptGalleryMultiSelectScreen / receiptGalleryAppend1·2Screen. Photo Picker 로 고른 사진을 한 번 더 확인한다. */
    data class Gallery(val photos: List<ReceiptPhoto>, val appending: Boolean) : ReceiptStep
    /** 피그마 receiptPhotoQueueOne·Two·ThreeScreen. */
    data class Queue(val photos: List<ReceiptPhoto>) : ReceiptStep
    /** 피그마 receiptResultScreen(일치) / receiptMismatchScreen(불일치). [editing] 이면 receiptAmountEditScreen 시트. */
    data class Result(
        val check: ReceiptCheck,
        val editing: ReceiptLine? = null,
        /** 시안 12-21 Receipt…Delete…: 삭제 확인 시트. */
        val deleting: ReceiptLine? = null,
        /** 시안 Receipt…Removed…: 방금 지운 줄([삭제 취소] 용). */
        val removed: RemovedLine? = null,
        /** 시안 ReceiptAddEmpty·AddFilled: 상품 추가 시트. */
        val adding: Boolean = false,
        /** 시안 ReceiptPhotoSource: 카메라 / 갤러리 고르기 시트. */
        val choosingPhoto: Boolean = false,
    ) : ReceiptStep
    /** 피그마 receiptMissingPartScreen. */
    data object MissingPart : ReceiptStep
    /** 피그마 receiptPaidScreen. 서버가 PAID 로 바꾼 주문을 표시한다. */
    data object Paid : ReceiptStep
}

/** 영수증 화면 버튼. ReceiptScreen 이 ViewModel·카메라·Photo Picker 에 연결한다. */
data class ReceiptActions(
    val onCamera: () -> Unit = {},
    val onGallery: () -> Unit = {},
    val onTogglePhoto: (index: Int) -> Unit = {},
    val onCancelSelection: () -> Unit = {},
    val onAddSelected: () -> Unit = {},
    val onRecognize: () -> Unit = {},
    val onEditAmount: (ReceiptLine) -> Unit = {},
    val onApplyAmount: (amount: Int) -> Unit = {},
    val onCancelEdit: () -> Unit = {},
    val onRetake: () -> Unit = {},
    /** 합계 줄을 못 읽었을 때 품목 대조 결과로 넘어간다. */
    val onSkipTotal: () -> Unit = {},
    val onPaid: () -> Unit = {},
    val onStartDelivery: () -> Unit = {},
    /** 시안 12-21 품목 줄 [수정] 의 [변경사항 저장] / [상품 추가] 의 [상품 저장]. */
    val onSaveLine: (name: String, quantity: Int, unitPrice: Int) -> Unit = { _, _, _ -> },
    val onAskDelete: (ReceiptLine) -> Unit = {},
    val onConfirmDelete: () -> Unit = {},
    val onCancelDelete: () -> Unit = {},
    val onUndoDelete: () -> Unit = {},
    val onOpenAdd: () -> Unit = {},
    val onCancelAdd: () -> Unit = {},
    val onOpenPhotoSource: () -> Unit = {},
    val onClosePhotoSource: () -> Unit = {},
    /** 시안 ReceiptPaid [배달 준비 보기]: 주문 화면(배송 출발)으로 돌아간다. */
    val onDeliveryReady: () -> Unit = {},
)

@HiltViewModel
class ReceiptViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: ShopperRepository,
    private val reader: ReceiptReader,
) : ViewModel() {
    val orderId = savedStateHandle.toRoute<Route.ShopperReceipt>().orderId

    /** 합계 줄을 못 읽었을 때 보여 줄 대조 결과(일부 누락 화면에서 "합계 없이 계속"). */
    private var pendingCheck: ReceiptCheck? = null
    private val _order = MutableStateFlow<UiState<ShopperOrderDetailDto>>(UiState.Loading)
    val order = _order.asStateFlow()

    private val _step = MutableStateFlow<ReceiptStep>(ReceiptStep.Capture(continued = false))
    val step = _step.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** 모아 둔 영수증 사진(위→아래 순서). */
    private val photos = mutableListOf<ReceiptPhoto>()
    val photoCount get() = photos.size

    init { load() }

    fun load() = viewModelScope.launch {
        repo.getOrder(orderId)
            .onSuccess {
                _order.value = UiState.Success(it)
                // 이미 결제 완료된 주문으로 다시 들어오면 결제 완료 화면을 보여 준다.
                if (it.status != OrderStatus.SHOPPING && it.paidAt != null) _step.value = ReceiptStep.Paid
            }
            .onFailure { _order.value = UiState.Error(it.message ?: "주문을 불러오지 못했어요.") }
    }

    fun onCaptured(image: ByteArray) {
        photos += ReceiptPhoto(receiptPhotoLabel(photos.size + 1), "카메라 촬영", image = image)
        _step.value = ReceiptStep.Queue(photos.toList())
        checkQuality(listOf(photos.last()))
    }

    /** 사진별 OCR 결과(같은 사진을 두 번 읽지 않게). 키는 사진 바이트 배열 자체(참조 비교). */
    private val ocrCache = mutableMapOf<ByteArray, List<OcrFragment>>()

    private suspend fun ocr(image: ByteArray): List<OcrFragment> = ocrCache[image] ?: reader.read(image).also { ocrCache[image] = it }

    /**
     * 찍거나 갤러리에서 고른 사진을 바로 읽어 보고, 글자가 너무 작거나 흐리면 "다시 찍어 주세요" 알림을 띄운다.
     * 사진은 그대로 모아 두고(쇼퍼가 판단), 읽은 결과는 인식할 때 다시 쓴다.
     */
    private fun checkQuality(added: List<ReceiptPhoto>) = viewModelScope.launch {
        added.forEach { p ->
            val img = p.image ?: return@forEach
            val frags = runCatching { ocr(img) }.getOrNull() ?: return@forEach
            PhotoQuality.check(frags, reader.longSide(img))?.let { messages.tryEmit("${p.label} 사진: ${it.message}") }
        }
    }

    /** Photo Picker 에서 고른 사진. 확인 단계(Gallery)에서 빼거나 추가한다. */
    fun onPicked(images: List<ByteArray>) {
        if (images.isEmpty()) return
        _step.value = ReceiptStep.Gallery(
            images.mapIndexed { i, img -> ReceiptPhoto(receiptPhotoLabel(photos.size + i + 1), "갤러리", selected = true, image = img) },
            appending = photos.isNotEmpty(),
        )
    }

    fun togglePhoto(index: Int) {
        val g = _step.value as? ReceiptStep.Gallery ?: return
        _step.value = g.copy(photos = g.photos.mapIndexed { i, p -> if (i == index) p.copy(selected = !p.selected) else p })
    }

    fun cancelSelection() {
        _step.value = if (photos.isEmpty()) ReceiptStep.Capture(false) else ReceiptStep.Queue(photos.toList())
    }

    fun addSelected() {
        val g = _step.value as? ReceiptStep.Gallery ?: return
        val before = photos.size
        g.photos.filter { it.selected }.forEach { photos += it.copy(label = receiptPhotoLabel(photos.size + 1), selected = false) }
        _step.value = if (photos.isEmpty()) ReceiptStep.Capture(false) else ReceiptStep.Queue(photos.toList())
        checkQuality(photos.drop(before))
    }

    /** 이어서 촬영(카메라 미리보기로). */
    fun continueCapture() {
        _step.value = ReceiptStep.Capture(continued = photos.isNotEmpty())
    }

    /**
     * 모은 사진을 기기에서 읽어 주문과 대조한다. 합계 줄이 없으면 일부 누락 화면으로.
     * OCR 이 실패해도 막지 않고, 모든 품목을 "직접 확인" 대상으로 보여 준다(명세 A03 ③-4).
     */
    fun recognize() = request {
        val order = (_order.value as? UiState.Success)?.data ?: return@request Result.failure<Unit>(IllegalStateException("주문을 불러오는 중이에요."))
        val images = photos.mapNotNull { it.image }
        val match = runCatching { ReceiptMatcher.match(images.map { ocr(it) }, order.receiptInputs()) }
            .getOrElse {
                messages.tryEmit("영수증을 읽지 못했어요. 품목을 영수증과 직접 비교해 주세요.")
                ReceiptMatcher.match(emptyList(), order.receiptInputs()).copy(recognizedTotal = null)
            }
        val check = match.toCheck(order)
        if (match.recognizedTotal == null && match.lines.any { it.found }) {
            pendingCheck = check
            _step.value = ReceiptStep.MissingPart
        } else {
            _step.value = ReceiptStep.Result(check)
        }
        Result.success(Unit)
    }

    /** 일부 누락 화면에서 합계 없이 품목 대조 결과로 넘어간다. */
    fun skipTotal() {
        _step.value = ReceiptStep.Result(pendingCheck ?: return)
    }

    fun editAmount(line: ReceiptLine) {
        val r = _step.value as? ReceiptStep.Result ?: return
        _step.value = r.copy(editing = line)
    }

    fun cancelEdit() {
        val r = _step.value as? ReceiptStep.Result ?: return
        _step.value = r.copy(editing = null)
    }

    /** 쇼퍼가 영수증을 보고 직접 확인한 품목. 적은 금액은 참고로만 기록한다(고객 결제는 주문 금액 기준). */
    fun applyAmount(amount: Int) {
        val r = _step.value as? ReceiptStep.Result ?: return
        val line = r.editing ?: return
        val lines = r.check.lines.map { if (it.orderItemId == line.orderItemId) it.copy(recognizedAmount = amount, confirmed = true) else it }
        val total = if (r.check.totalFound) r.check.recognizedTotal else lines.sumOf { it.recognizedAmount }
        _step.value = ReceiptStep.Result(r.check.copy(lines = lines, recognizedTotal = total))
    }

    /**
     * 시안 12-21 [변경사항 저장] / [상품 저장]. 쇼퍼가 영수증을 보고 적은 이름·수량·개당 가격으로 줄을 고치거나 더한다.
     * 줄 금액은 영수증 확인용 참고값(수량 × 개당 가격)이고, 고객 결제 금액은 서버가 주문 금액 기준으로 정한다.
     */
    fun saveLine(name: String, quantity: Int, unitPrice: Int) {
        val r = _step.value as? ReceiptStep.Result ?: return
        val amount = quantity * unitPrice
        val editing = r.editing
        val lines = if (editing != null) {
            r.check.lines.map {
                if (it == editing) it.copy(name = name, quantity = quantity, recognizedAmount = amount, confirmed = true, duplicate = false) else it
            }
        } else {
            // 추가한 줄은 주문 품목이 아니라 음수 id 를 준다(영수증 요약에서 뺀다).
            val id = (r.check.lines.minOfOrNull { it.orderItemId }?.coerceAtMost(0) ?: 0) - 1
            r.check.lines + ReceiptLine(name, amount, 0, matched = false, orderItemId = id, confirmed = true, quantity = quantity)
        }
        _step.value = ReceiptStep.Result(r.check.withLines(lines))
    }

    fun askDelete(line: ReceiptLine) = updateResult { it.copy(deleting = line, removed = null) }
    fun cancelDelete() = updateResult { it.copy(deleting = null) }

    /** [삭제하기]: 줄을 빼고 "상품을 삭제했어요" 카드에 [삭제 취소] 를 둔다. */
    fun confirmDelete() = updateResult { r ->
        val line = r.deleting ?: return@updateResult r
        val index = r.check.lines.indexOf(line)
        ReceiptStep.Result(r.check.withLines(r.check.lines - line), removed = RemovedLine(index, line))
    }

    fun undoDelete() = updateResult { r ->
        val removed = r.removed ?: return@updateResult r
        val lines = r.check.lines.toMutableList().apply { add(removed.index.coerceIn(0, size), removed.line) }
        ReceiptStep.Result(r.check.withLines(lines))
    }

    fun openAdd() = updateResult { it.copy(adding = true, editing = null, deleting = null) }
    fun cancelAdd() = updateResult { it.copy(adding = false) }
    fun openPhotoSource() = updateResult { it.copy(choosingPhoto = true) }
    fun closePhotoSource() = updateResult { it.copy(choosingPhoto = false) }

    private inline fun updateResult(f: (ReceiptStep.Result) -> ReceiptStep.Result) {
        val r = _step.value as? ReceiptStep.Result ?: return
        _step.value = f(r)
    }

    /** "영수증 사진 다시 추가": 모은 사진을 비우고 처음부터 찍는다. */
    fun retake() {
        photos.clear()
        ocrCache.clear()
        pendingCheck = null
        _step.value = ReceiptStep.Capture(false)
    }

    /** 결제 완료: 영수증 요약을 먼저 저장하고(실패해도 계속) 서버에 결제 완료를 요청한다. 요약은 다시 보내도 덮어쓰기라 결과가 같다. */
    fun pay() = request {
        (_step.value as? ReceiptStep.Result)?.let { r ->
            repo.saveReceiptSummary(orderId, r.check.toSummaryRequest())
                .onFailure { messages.tryEmit("영수증 확인 결과를 저장하지 못했어요. 결제는 그대로 진행해요.") }
        }
        repo.pay(orderId).onSuccess {
            _order.value = UiState.Success(it)
            _step.value = ReceiptStep.Paid
        }
    }

    fun depart(onDone: () -> Unit) = request { repo.depart(orderId).onSuccess { onDone() } }

    /** 시스템 뒤로 가기. 화면 안에서 처리했으면 true. */
    fun back(): Boolean {
        when (val s = _step.value) {
            is ReceiptStep.Gallery -> cancelSelection()
            is ReceiptStep.Result -> when {
                s.editing != null -> cancelEdit()
                s.deleting != null -> cancelDelete()
                s.adding -> cancelAdd()
                s.choosingPhoto -> closePhotoSource()
                else -> return false
            }
            is ReceiptStep.Capture -> if (photos.isNotEmpty()) _step.value = ReceiptStep.Queue(photos.toList()) else return false
            ReceiptStep.MissingPart -> _step.value = ReceiptStep.Queue(photos.toList())
            else -> return false
        }
        return true
    }

    private fun request(block: suspend () -> Result<*>) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            block().onFailure { messages.tryEmit(it.message ?: "처리하지 못했어요. 다시 시도해 주세요.") }
            _busy.value = false
        }
    }
}

@Composable
fun ReceiptScreen(
    onBack: () -> Unit,
    onDeparted: () -> Unit = onBack,
    vm: ReceiptViewModel = hiltViewModel(),
    /** 결제 완료 [배달 준비 보기](시안 12-21 ReceiptPaid → ShopperDelivery): 쇼퍼 홈 배달 탭. */
    onDeliveryReady: () -> Unit = onBack,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val o by vm.order.collectAsStateWithLifecycle()
    val step by vm.step.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
    BackHandler { if (!vm.back()) onBack() }

    // 카메라 권한: 촬영 단계에 들어오면 묻고, 허용되면 CameraX 미리보기를 띄운다.
    var cameraGranted by remember { mutableStateOf(context.hasPermission(Manifest.permission.CAMERA)) }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { cameraGranted = it }
    val isCapture = step is ReceiptStep.Capture
    LaunchedEffect(isCapture) { if (isCapture && !cameraGranted) cameraPermission.launch(Manifest.permission.CAMERA) }
    val camera = rememberReceiptCameraState()

    // 갤러리: 시스템 Photo Picker(권한 불필요)로 여러 장을 고른 뒤 기기 OCR 용으로 줄인다.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_GALLERY_PICK)) { uris ->
        if (uris.isNotEmpty()) scope.launch { vm.onPicked(uris.mapNotNull { readJpeg(context, it) }) }
    }

    val actions = ReceiptActions(
        onCamera = {
            when {
                step !is ReceiptStep.Capture -> vm.continueCapture()
                !cameraGranted -> cameraPermission.launch(Manifest.permission.CAMERA)
                else -> camera.capture(context, vm::onCaptured) { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
            }
        },
        onGallery = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        onTogglePhoto = vm::togglePhoto,
        onCancelSelection = vm::cancelSelection,
        onAddSelected = vm::addSelected,
        onRecognize = { vm.recognize() },
        onEditAmount = vm::editAmount,
        onApplyAmount = vm::applyAmount,
        onCancelEdit = vm::cancelEdit,
        onRetake = vm::retake,
        onSkipTotal = vm::skipTotal,
        onPaid = { vm.pay() },
        onStartDelivery = { vm.depart(onDeparted) },
        onSaveLine = vm::saveLine,
        onAskDelete = vm::askDelete,
        onConfirmDelete = vm::confirmDelete,
        onCancelDelete = vm::cancelDelete,
        onUndoDelete = vm::undoDelete,
        onOpenAdd = vm::openAdd,
        onCancelAdd = vm::cancelAdd,
        onOpenPhotoSource = vm::openPhotoSource,
        onClosePhotoSource = vm::closePhotoSource,
        // 시안 ReceiptPaid → ReceiptDeliveryReady: 주문 화면으로 돌아가 [배송 출발] 을 누른다.
        onDeliveryReady = onDeliveryReady,
    )

    when (val d = o) {
        UiState.Loading -> Column(Modifier.fillMaxSize().background(BcColor.Background)) {
            ShopperTopBar("영수증 촬영", onBack)
            LoadingBox()
        }
        is UiState.Error -> Column(Modifier.fillMaxSize().background(BcColor.Background)) {
            ShopperTopBar("영수증 촬영", onBack)
            ContentState(BcIcons.warning, "주문을 불러오지 못했어요", d.message, "다시 시도", { vm.load() })
        }
        is UiState.Success -> ReceiptContent(
            d.data, step, { if (!vm.back()) onBack() }, actions,
            busy = busy,
            cameraPreview = if (cameraGranted) {
                { ReceiptCameraPreview(camera, Modifier.fillMaxSize()) }
            } else null,
        )
    }
}

/** Photo Picker 한 번에 고를 수 있는 최대 장수. */
private const val MAX_GALLERY_PICK = 6
@Composable
fun ReceiptContent(
    order: ShopperOrderDetailDto,
    step: ReceiptStep,
    onBack: () -> Unit,
    actions: ReceiptActions = ReceiptActions(),
    busy: Boolean = false,
    /** 카메라 권한을 받았을 때의 CameraX 미리보기. null 이면 피그마 모양(영수증 그림)을 그린다. */
    cameraPreview: (@Composable () -> Unit)? = null,
) {
    val title = when (step) {
        is ReceiptStep.Capture -> "영수증 촬영"
        is ReceiptStep.Gallery -> "갤러리에서 추가"
        is ReceiptStep.Queue -> "영수증 사진 확인"
        is ReceiptStep.Result -> "영수증 인식 결과"
        ReceiptStep.MissingPart -> "영수증 확인"
        ReceiptStep.Paid -> "결제 완료 처리"
    }
    Box(Modifier.fillMaxSize().background(BcColor.Background)) {
        Column(Modifier.fillMaxSize()) {
            ShopperTopBar(title, onBack)
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp),
                verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
            ) {
                when (step) {
                    is ReceiptStep.Capture -> CaptureBody(step, cameraPreview)
                    is ReceiptStep.Gallery -> GalleryBody(step, actions)
                    is ReceiptStep.Queue -> QueueBody(step, actions)
                    is ReceiptStep.Result -> ResultBody(order, step.check, actions, step.removed)
                    ReceiptStep.MissingPart -> MissingPartBody(actions)
                    ReceiptStep.Paid -> PaidBody(order)
                }
            }
            BottomActionBar {
                val wide = Modifier.fillMaxWidth()
                when (step) {
                    is ReceiptStep.Capture -> Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
                        BcButton("카메라 촬영", actions.onCamera, Modifier.weight(1f), leadingIcon = BcIcons.camera)
                        BcButton("갤러리에서 추가", actions.onGallery, Modifier.weight(1f), type = BcButtonType.Secondary)
                    }
                    is ReceiptStep.Gallery -> {
                        val n = step.photos.count { it.selected }
                        BcButton("사진 ${n}장 추가", actions.onAddSelected, wide, enabled = n > 0)
                    }
                    is ReceiptStep.Queue -> BcButton(if (busy) "영수증 읽는 중…" else "사진 ${step.photos.size}장 인식하기", actions.onRecognize, wide, enabled = !busy)
                    // 불일치 품목은 쇼퍼가 직접 확인해야 열린다. 결제 완료 판단·금액은 서버가 한다.
                    is ReceiptStep.Result -> BcButton(
                        if (busy) "결제 완료 처리 중…" else "결제 완료 처리", actions.onPaid, wide, enabled = step.check.allChecked && !busy,
                    )
                    ReceiptStep.MissingPart -> BcButton("아랫부분 이어서 촬영", actions.onCamera, wide)
                    ReceiptStep.Paid -> BcButton("배달 준비 보기", actions.onDeliveryReady, wide, leadingIcon = BcIcons.truck)
                }
            }
        }
        if (step is ReceiptStep.Result) ResultSheets(step, actions, busy)
    }
}

// ---------------- 촬영 ----------------

@Composable
private fun ColumnScope.CaptureBody(step: ReceiptStep.Capture, cameraPreview: (@Composable () -> Unit)?) {
    Text("영수증을 찍어 주세요", style = BcType.title20, color = BcColor.Navy)
    Text(
        if (step.continued) "앞 사진의 마지막 줄이 보이게 이어서 찍어 주세요."
        else "영수증이 길면 여러 장으로 나눠 찍어 주세요.\n이어지는 사진은 한 줄 정도 겹치게 찍어 주세요.",
        style = BcType.body14Regular, color = BcColor.NeutralText,
    )
    CameraFrame(cameraPreview)
    // 사진은 기기에 두고, 읽은 숫자(일치 품목 수·품목별 금액·합계)만 서버에 저장한다.
    NoticeCard("영수증은 기기에서 읽어요", "사진은 보내지 않고 읽은 품목·가격·합계 숫자만 저장해요.", NoticeTone.Info, icon = BcIcons.shield)
    if (!step.continued) {
        NoticeCard("갤러리 사진도 한 번에 추가할 수 있어요", "여러 장을 위에서 아래 순서로 모아 보내 주세요.", NoticeTone.Neutral)
    }
}

/** 피그마: 남색 카메라 영역 + 흰 점선 가이드. 권한이 있으면 가이드 아래에 CameraX 미리보기를 깐다. */
@Composable
private fun CameraFrame(cameraPreview: (@Composable () -> Unit)?) {
    Box(
        Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Navy),
        contentAlignment = Alignment.Center,
    ) {
        cameraPreview?.invoke()
        Box(
            Modifier.fillMaxSize(0.74f).drawBehind {
                drawRoundRect(
                    color = BcColor.OnPrimary,
                    style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))),
                    cornerRadius = CornerRadius(BcRadius.card.dp.toPx()),
                )
            },
            contentAlignment = Alignment.Center,
        ) { if (cameraPreview == null) ReceiptMock(Modifier.fillMaxSize(0.84f)) }
    }
}

@Composable
private fun ReceiptMock(modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(BcRadius.thumbnail.dp)).background(BcColor.Background).padding(BcSpace.md.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Icon(BcIcons.receipt, null, tint = BcColor.Primary, modifier = Modifier.size(24.dp))
        Text("영수증", style = BcType.body15Medium, color = BcColor.Navy)
        listOf(1f, 0.7f, 0.85f, 0.6f).forEach { Box(Modifier.fillMaxWidth(it).height(4.dp).clip(CircleShape).background(BcColor.Line).align(Alignment.Start)) }
        HorizontalDivider(color = BcColor.Line)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("합계", style = BcType.caption12, color = BcColor.Sub, modifier = Modifier.weight(1f))
            Text(25_450.toWon(), style = BcType.body15Medium, color = BcColor.Text)
        }
    }
}

// ---------------- 갤러리 선택 ----------------

@Composable
private fun ColumnScope.GalleryBody(step: ReceiptStep.Gallery, actions: ReceiptActions) {
    Text("영수증 사진을 골라 주세요", style = BcType.title20, color = BcColor.Navy)
    Text("여러 장을 한 번에 선택할 수 있어요.", style = BcType.body14Regular, color = BcColor.NeutralText)
    PhotoGrid(step.photos, onClick = actions.onTogglePhoto)
    val n = step.photos.count { it.selected }
    NoticeCard(
        "사진 ${n}장을 선택했어요",
        if (step.appending) "선택한 사진을 기존 영수증에 이어 붙여요." else "위에서 아래 순서로 사진을 모아요.",
        NoticeTone.Info,
    )
    TextAction("사진 선택 취소", actions.onCancelSelection)
}

@Composable
private fun PhotoGrid(photos: List<ReceiptPhoto>, onClick: ((Int) -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
        photos.chunked(2).forEachIndexed { row, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
                pair.forEachIndexed { col, p -> PhotoCard(p, Modifier.weight(1f), onClick?.let { { it(row * 2 + col) } }) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PhotoCard(p: ReceiptPhoto, modifier: Modifier, onClick: (() -> Unit)?) {
    val shape = RoundedCornerShape(BcRadius.card.dp)
    Column(
        modifier.clip(shape).background(if (p.selected) BcColor.InfoSurface else BcColor.Background)
            .border(1.dp, if (p.selected) BcColor.InfoSurface else BcColor.Line, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(BcSpace.sm.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().height(80.dp).clip(RoundedCornerShape(BcRadius.thumbnail.dp)).background(BcColor.Surface),
            contentAlignment = Alignment.Center,
        ) {
            val thumb = remember(p.image) { p.image?.let { decodeThumb(it)?.asImageBitmap() } }
            if (thumb != null) {
                Image(thumb, p.label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Column(
                    Modifier.width(56.dp).height(64.dp).clip(RoundedCornerShape(BcRadius.thumbnail.dp)).background(BcColor.Background).padding(BcSpace.sm.dp),
                    verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
                ) { listOf(1f, 0.8f, 1f, 0.7f).forEach { Box(Modifier.fillMaxWidth(it).height(3.dp).background(BcColor.Line)) } }
            }
        }
        Row(Modifier.padding(horizontal = BcSpace.xs.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(p.label, style = BcType.body14Medium, color = BcColor.Navy, modifier = Modifier.weight(1f))
            if (p.selected) Icon(BcIcons.check, "선택됨", tint = BcColor.Primary, modifier = Modifier.size(16.dp))
        }
        Text(p.caption, style = BcType.caption11, color = BcColor.Sub, modifier = Modifier.padding(horizontal = BcSpace.xs.dp))
    }
}

// ---------------- 사진 모음 ----------------

@Composable
private fun ColumnScope.QueueBody(step: ReceiptStep.Queue, actions: ReceiptActions) {
    SectionHeader("영수증 사진", trailing = "${step.photos.size}장", style = BcType.title20)
    Text("영수증의 모든 품목과 합계가 보이는지 확인해 주세요.", style = BcType.body14Regular, color = BcColor.NeutralText)
    PhotoGrid(step.photos)
    Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
        BcButton("이어서 촬영", actions.onCamera, Modifier.weight(1f), type = BcButtonType.Secondary)
        BcButton("갤러리에서 추가", actions.onGallery, Modifier.weight(1f), type = BcButtonType.Secondary)
    }
    NoticeCard("여러 장을 한 건으로 읽어요", "겹쳐 찍힌 줄은 한 번만 대조해요. 사진은 기기에만 두고 읽은 숫자만 저장해요.", NoticeTone.Info)
}

// ---------------- 대조 결과 ----------------

@Composable
private fun ColumnScope.ResultBody(order: ShopperOrderDetailDto, check: ReceiptCheck, actions: ReceiptActions, removed: RemovedLine? = null) {
    val ok = check.allChecked
    // 시안 12-21: 다 맞으면 초록 "3 / 3 품목 일치", 중복이면 파랑 "확인이 필요한 품목이 있어요".
    val tone = when {
        check.allMatched && ok -> NoticeTone.Success
        check.duplicateName != null -> NoticeTone.Info
        ok -> NoticeTone.Info
        else -> NoticeTone.Error
    }
    removed?.let {
        NoticeCard("상품을 삭제했어요", it.line.name, NoticeTone.Info)
        BcButton("삭제 취소", actions.onUndoDelete, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
    }
    NoticeCard(
        when {
            check.duplicateName != null -> "확인이 필요한 품목이 있어요"
            check.allMatched -> "${check.matchedCount} / ${check.lines.size} 품목 일치"
            ok -> "직접 확인을 마쳤어요"
            else -> "${check.needCheckCount}개 품목 확인이 필요해요"
        },
        when {
            check.duplicateName != null -> "${check.duplicateName}이(가) 중복으로 인식됐어요. 품목을 확인해 주세요."
            check.allMatched -> "품목·수량·가격이 주문과 일치해요."
            else -> null
        },
        tone = tone,
        large = true,
    )
    // 시안 12-21 합계 카드: 영수증에서 읽은 합계와 서버 주문 금액(대조용)을 나란히 보여 준다.
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface).padding(BcSpace.md.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        // 합계도 품목 금액도 못 읽었으면 0원 대신 비워 둔다.
        val nothingRead = !check.totalFound && check.recognizedTotal == 0
        SummaryRow("영수증 합계", if (nothingRead) "—" else check.recognizedTotal.toWon())
        SummaryRow("주문 대조 금액", check.orderTotal.toWon())
    }
    Text(
        when {
            !check.totalFound && check.recognizedTotal == 0 ->
                "영수증에서 금액을 읽지 못했어요. 품목을 영수증과 직접 비교해 주세요. 주문 상품 합계는 ${check.orderTotal.toWon()}이에요."
            !check.totalFound ->"합계 줄을 읽지 못해 품목 금액을 더했어요. 주문 상품 합계는 ${check.orderTotal.toWon()}이에요."
            check.allMatched -> "여러 장의 사진을 한 건으로 대조했어요."
            else -> "인식 합계예요. 주문 상품 합계는 ${check.orderTotal.toWon()}이에요."
        },
        style = BcType.caption12, color = BcColor.NeutralText,
    )
    ReadReceiptCard(check)
    SectionHeader("품목 확인", trailing = "${check.lines.size}개")
    check.lines.forEach { LineCard(it, actions) }
    check.soldOutText?.let { NoticeCard("품절로 제외한 상품 ${order.items.count { i -> i.status == ItemStatus.SOLD_OUT }}개", it, NoticeTone.Neutral) }
    NoticeCard("품목·가격·합계만 전송해요", "대조는 품목명·수량 기준이고 가격은 참고예요. 결제 완료 처리 전 다시 촬영할 수 있어요.", NoticeTone.Neutral)
    TextAction("＋ 상품 추가", actions.onOpenAdd)
    TextAction("영수증 사진 추가", actions.onOpenPhotoSource)
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = BcType.body15Medium, color = BcColor.Text, modifier = Modifier.weight(1f))
        Text(value, style = BcType.body15Regular, color = BcColor.NeutralText)
    }
}

/** 영수증에서 읽은 날짜·시간, 상품 목록(개수·단가·금액), 합계. 회원번호·카드번호는 지운 뒤 읽는다. */
@Composable
private fun ReadReceiptCard(check: ReceiptCheck) {
    if (check.readItems.isEmpty() && check.purchasedAt == null) return
    SectionHeader("영수증에서 읽은 내용", trailing = check.purchasedAt ?: "구매 일시 못 읽음")
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface).padding(BcSpace.md.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
    ) {
        check.readItems.forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.name, style = BcType.body14Regular, color = if (item.amount < 0) BcColor.Sub else BcColor.Text)
                    val detail = listOfNotNull(item.quantity?.let { "${it}개" }, item.unitPrice?.let { "단가 ${it.toWon()}" }).joinToString(" · ")
                    if (detail.isNotEmpty()) Text(detail, style = BcType.caption12, color = BcColor.Sub)
                }
                Text(if (item.amount < 0) "-${(-item.amount).toWon()}" else item.amount.toWon(), style = BcType.body14Regular, color = BcColor.Text)
            }
        }
        HorizontalDivider(color = BcColor.Line)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("합계", style = BcType.body15Medium, color = BcColor.Navy, modifier = Modifier.weight(1f))
            Text(if (check.totalFound) check.recognizedTotal.toWon() else "못 읽음", style = BcType.body15Medium, color = BcColor.Navy)
        }
        Text("회원번호·카드번호는 지운 뒤 분석해요.", style = BcType.caption12, color = BcColor.Sub)
    }
}

/** 시안 12-21 품목 카드: 이름·배지, "수량 N개"·금액, [수정] [삭제]. */
@Composable
private fun LineCard(line: ReceiptLine, actions: ReceiptActions) {
    val shape = RoundedCornerShape(BcRadius.card.dp)
    val ok = (line.matched || line.confirmed) && !line.duplicate
    Column(
        Modifier.fillMaxWidth().clip(shape).background(if (ok) BcColor.Surface else BcColor.ErrorSurface).padding(BcSpace.md.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(line.name, style = BcType.body15Medium, color = BcColor.Navy, modifier = Modifier.weight(1f))
            Text(
                when {
                    line.duplicate -> "중복"
                    line.matched -> "일치"
                    line.added -> "추가한 상품"
                    line.confirmed -> "직접 확인함"
                    line.short -> "수량 부족"
                    line.found && line.orderQuantity != null && line.quantity > line.orderQuantity -> "수량 다름"
                    line.found -> "가격 다름"
                    else -> "영수증에서 못 찾음"
                },
                style = BcType.label12,
                color = if (ok) BcColor.SuccessText else BcColor.ErrorText,
                modifier = Modifier.clip(RoundedCornerShape(BcRadius.card.dp))
                    .background(if (ok) BcColor.SuccessSurface else BcColor.Background)
                    .padding(horizontal = BcSpace.md.dp, vertical = BcSpace.xs.dp),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("수량 ${line.quantity}개", style = BcType.body15Medium, color = BcColor.Text, modifier = Modifier.weight(1f))
            Text(
                if (line.found || line.confirmed) line.recognizedAmount.toWon() else "—",
                style = BcType.body15Regular, color = if (ok) BcColor.NeutralText else BcColor.ErrorText,
            )
        }
        if (!line.matched && !line.added) Text(
            listOfNotNull(line.orderQuantity?.let { "주문 수량 ${it}개" }, "주문 금액 ${line.orderAmount.toWon()}").joinToString(" · "),
            style = BcType.caption12, color = BcColor.Sub,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
            BcButton("수정", { actions.onEditAmount(line) }, Modifier.weight(1f), type = BcButtonType.Secondary)
            BcButton("삭제", { actions.onAskDelete(line) }, Modifier.weight(1f), type = BcButtonType.Secondary)
        }
    }
}

/** 결과 화면 위에 뜨는 시트(수정·추가·삭제 확인·사진 추가 방법). */
@Composable
private fun ResultSheets(step: ReceiptStep.Result, actions: ReceiptActions, busy: Boolean) {
    when {
        step.editing != null -> LineFormSheet(step.editing, actions, busy)
        step.adding -> LineFormSheet(null, actions, busy)
        step.deleting != null -> BcBottomSheet(onDismiss = actions.onCancelDelete) {
            Text("상품 삭제", style = BcType.title20, color = BcColor.Navy)
            NoticeCard("이 상품을 삭제할까요?", "${step.deleting.name} · ${step.deleting.recognizedAmount.toWon()}", NoticeTone.Info)
            BcButton("삭제하기", actions.onConfirmDelete, Modifier.fillMaxWidth())
            BcButton("취소", actions.onCancelDelete, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
        }
        step.choosingPhoto -> BcBottomSheet(onDismiss = actions.onClosePhotoSource) {
            Text("영수증을 어떻게 추가할까요?", style = BcType.title20, color = BcColor.Navy)
            NoticeCard("카메라 촬영", "긴 영수증은 여러 장으로 나눠 찍을 수 있어요.", NoticeTone.Neutral) {
                BcButton("카메라 열기", actions.onCamera, Modifier.fillMaxWidth(), leadingIcon = BcIcons.camera)
            }
            NoticeCard("갤러리에서 추가", "이미 찍어 둔 사진을 여러 장 고를 수 있어요.", NoticeTone.Neutral) {
                BcButton("사진 선택", { actions.onClosePhotoSource(); actions.onGallery() }, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
            }
        }
    }
}

/**
 * 시안 12-21 "상품 정보 수정"(ReceiptCorrectedEdit…·PriceMismatchEdit…) / "상품 추가"(ReceiptAddEmpty·AddFilled).
 * 쇼퍼가 영수증을 보고 이름·수량·개당 가격을 적는다. 상품 금액(수량 × 개당 가격)은 영수증 확인용 참고값이고
 * 결제 요약의 품목별 금액에만 쓰인다. 고객 결제 금액은 서버가 주문 금액 기준으로 정한다.
 * [line] 이 null 이면 상품 추가.
 */
@Composable
private fun LineFormSheet(line: ReceiptLine?, actions: ReceiptActions, busy: Boolean = false) {
    val startUnit = line?.let { l -> (if (l.found || l.confirmed) l.recognizedAmount else l.orderAmount) / l.quantity.coerceAtLeast(1) }
    var name by remember(line) { mutableStateOf(line?.name.orEmpty()) }
    var qty by remember(line) { mutableStateOf(line?.quantity?.toString().orEmpty()) }
    var unit by remember(line) { mutableStateOf(startUnit?.takeIf { it > 0 }?.toString().orEmpty()) }
    val q = qty.toIntOrNull()?.takeIf { it > 0 }
    val u = unit.toIntOrNull()?.takeIf { it > 0 }
    val changed = line == null || name != line.name || q != line.quantity || u != startUnit || !line.found
    val cancel = if (line == null) actions.onCancelAdd else actions.onCancelEdit
    BcBottomSheet(onDismiss = cancel) {
        Text(if (line == null) "상품 추가" else "상품 정보 수정", style = BcType.title20, color = BcColor.Navy)
        BcTextField(name, { name = it.replace("\n", "").take(MAX_NAME_LENGTH) }, label = "상품명", singleLine = false)
        BcTextField(qty, { v -> qty = v.filter { it.isDigit() }.take(MAX_QTY_DIGITS) }, label = "수량", keyboardType = KeyboardType.Number)
        BcTextField(unit, { v -> unit = v.filter { it.isDigit() }.take(MAX_AMOUNT_DIGITS) }, label = "개당 가격", keyboardType = KeyboardType.Number, suffix = "원")
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface).padding(BcSpace.md.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("상품 금액", style = BcType.body15Medium, color = BcColor.Text, modifier = Modifier.weight(1f))
            Text(if (q != null && u != null) (q * u).toWon() else "—", style = BcType.body15Regular, color = BcColor.NeutralText)
        }
        // 가격이 주문과 다르면 주문 금액(서버 값)을 바로 넣을 수 있게 한다(시안 "영수증 예시 금액 적용").
        if (line != null && !line.matched && !line.added && line.orderAmount > 0) {
            val orderUnit = line.orderAmount / (line.orderQuantity ?: line.quantity).coerceAtLeast(1)
            if (u != orderUnit) {
                BcButton("주문 금액 ${orderUnit.toWon()} 적용", { unit = orderUnit.toString() }, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
            }
        }
        BcButton(
            if (line == null) "상품 저장" else "변경사항 저장",
            { if (q != null && u != null) actions.onSaveLine(name.trim(), q, u) },
            Modifier.fillMaxWidth(),
            enabled = name.isNotBlank() && q != null && u != null && changed && !busy,
        )
        BcButton("취소", cancel, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
    }
}

/** 금액 입력 최대 자릿수(1억 원 미만). */
private const val MAX_AMOUNT_DIGITS = 8
private const val MAX_QTY_DIGITS = 3
private const val MAX_NAME_LENGTH = 40
// ---------------- 일부 누락 · 결제 완료 ----------------

@Composable
private fun ColumnScope.MissingPartBody(actions: ReceiptActions) {
    NoticeCard("영수증 일부가 더 필요해요", "합계가 보이지 않아요. 이미 추가한 사진은 그대로 둘게요.", NoticeTone.Error, large = true)
    BcButton("갤러리에서 추가", actions.onGallery, Modifier.fillMaxWidth(), type = BcButtonType.Secondary)
    // 영수증은 결제 조건이 아니므로 합계 없이도 품목 대조로 넘어갈 수 있다(명세 A03 ③-7).
    TextAction("합계 없이 품목 대조 보기", actions.onSkipTotal)
}

/** 시안 12-21 ReceiptPaid. 금액은 서버가 PAID 로 바꾸며 돌려준 값이다. */
@Composable
private fun ColumnScope.PaidBody(o: ShopperOrderDetailDto) {
    NoticeCard("결제 완료로 바꿨어요", "고객에게 장보기가 끝났다고 알려드렸어요.", NoticeTone.Success)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface).padding(BcSpace.md.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        SummaryRow("결제 금액", (o.paidAmount ?: o.itemsAmount).toWon())
        if (o.refundAmount > 0) SummaryRow("품절 환불", o.refundAmount.toWon())
        SummaryRow("영수증 품목", "${o.items.count { it.status == ItemStatus.PICKED }}개")
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface).padding(BcSpace.md.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
    ) {
        Text("문 앞 배송", style = BcType.label12, color = BcColor.Primary)
        val room = o.splitRoom
        Text(room?.let { "배송지 ${it.orders.size}곳" } ?: o.address.orEmpty(), style = BcType.title18, color = BcColor.Navy)
        Text(room?.let { "${it.title} · ${it.splitText}" } ?: "주문 #${o.id} · ${o.customerName} 님", style = BcType.body14Regular, color = BcColor.Sub)
    }
}

@Composable
private fun TextAction(label: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        BcButton(label, onClick, type = BcButtonType.Text)
    }
}

// ---------------- 미리보기용 가짜 결과 ----------------

/** 피그마 화면과 같은 가상 데이터(주문 #1024). 미리보기·스냅샷용. */
object FakeReceiptData {
    val upper = ReceiptPhoto("1 · 윗부분", "구매 품목")
    val lower = ReceiptPhoto("2 · 아랫부분", "이어지는 품목 · 합계")
    val extra = ReceiptPhoto("3 · 추가 부분", "겹친 줄 확인")

    val matched = ReceiptCheck(
        lines = listOf(
            ReceiptLine("무항생제 특란 30구", 9_490, 9_490, true, orderItemId = 1),
            ReceiptLine("그릭요거트 1kg", 7_980, 7_980, true, orderItemId = 2),
            ReceiptLine("우유 2.3L × 2", 7_980, 7_980, true, orderItemId = 3),
        ),
        matchedCount = 3, recognizedTotal = 25_450, orderTotal = 25_450,
        soldOutText = "플레인 베이글 12입 · 8,990원 자동 환불",
    )

    val mismatch = matched.copy(
        lines = matched.lines.dropLast(1) + ReceiptLine("우유 2.3L × 2", 7_380, 7_980, false, orderItemId = 3),
        matchedCount = 2, recognizedTotal = 24_850, soldOutText = null,
    )

    /** 요거트를 2개 주문했는데 영수증에는 1개만 찍힘. */
    val shortage = matched.copy(
        lines = matched.lines.map {
            if (it.orderItemId == 2L) it.copy(orderAmount = 15_960, matched = false, quantity = 1, orderQuantity = 2) else it
        },
        matchedCount = 2, orderTotal = 33_430, soldOutText = null,
    )

    /** 시안 12-21 ReceiptDuplicate: 우유가 두 번 읽힘. */
    val duplicate = matched.copy(
        lines = matched.lines + ReceiptLine("우유 2.3L × 2", 7_980, 7_980, true, orderItemId = -1, duplicate = true),
        recognizedTotal = 33_430, soldOutText = null,
    )
}

private val previewOrder get() = FakeShopperData.myOrders.first { it.id == 1024L }

@Preview(showBackground = true, heightDp = 860, name = "영수증 촬영")
@Composable
private fun CapturePreview() = BigCartTheme { ReceiptContent(previewOrder, ReceiptStep.Capture(false), {}) }

@Preview(showBackground = true, heightDp = 860, name = "사진 2장")
@Composable
private fun QueuePreview() = BigCartTheme {
    ReceiptContent(previewOrder, ReceiptStep.Queue(listOf(FakeReceiptData.upper, FakeReceiptData.lower)), {})
}

@Preview(showBackground = true, heightDp = 860, name = "대조 일치")
@Composable
private fun ResultPreview() = BigCartTheme { ReceiptContent(previewOrder, ReceiptStep.Result(FakeReceiptData.matched), {}) }

@Preview(showBackground = true, heightDp = 860, name = "대조 불일치")
@Composable
private fun MismatchPreview() = BigCartTheme { ReceiptContent(previewOrder, ReceiptStep.Result(FakeReceiptData.mismatch), {}) }

@Preview(showBackground = true, heightDp = 860, name = "수량 부족")
@Composable
private fun ShortagePreview() = BigCartTheme {
    ReceiptContent(previewOrder, ReceiptStep.Result(FakeReceiptData.shortage), {})
}

@Preview(showBackground = true, heightDp = 860, name = "중복 인식")
@Composable
private fun DuplicatePreview() = BigCartTheme { ReceiptContent(previewOrder, ReceiptStep.Result(FakeReceiptData.duplicate), {}) }

@Preview(showBackground = true, heightDp = 860, name = "삭제 확인")
@Composable
private fun DeletePreview() = BigCartTheme {
    ReceiptContent(previewOrder, ReceiptStep.Result(FakeReceiptData.matched, deleting = FakeReceiptData.matched.lines.first()), {})
}

@Preview(showBackground = true, heightDp = 860, name = "상품 추가")
@Composable
private fun AddPreview() = BigCartTheme { ReceiptContent(previewOrder, ReceiptStep.Result(FakeReceiptData.matched, adding = true), {}) }

@Preview(showBackground = true, heightDp = 860, name = "결제 완료")
@Composable
private fun PaidPreview() = BigCartTheme { ReceiptContent(previewOrder, ReceiptStep.Paid, {}) }
