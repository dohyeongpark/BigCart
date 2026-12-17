package com.bigcart.shopper

import com.bigcart.core.network.dto.MembershipStatusDto
import com.bigcart.shopper.data.fake.FakeShopperRepository
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.membership.MembershipCardVerifier
import com.bigcart.shopper.membership.MembershipOcrText
import com.bigcart.shopper.receipt.CropBand
import com.bigcart.shopper.receipt.OcrFragment
import com.bigcart.shopper.receipt.OcrPrivacy
import com.bigcart.shopper.receipt.OcrRow
import com.bigcart.shopper.receipt.ReceiptReader
import com.bigcart.shopper.ui.membership.MAX_UPLOAD_BYTES
import com.bigcart.shopper.ui.membership.MembershipStep
import com.bigcart.shopper.ui.membership.PHOTO_TOO_LARGE
import com.bigcart.shopper.ui.membership.MembershipVerifyViewModel
import com.bigcart.shopper.ui.pending.ShopperApproval
import com.bigcart.shopper.ui.pending.ShopperPendingViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 회원권 제출·승인 흐름(2026-12-17 사용자 결정): 앱이 ML Kit 로 먼저 확인한 사진과 추출 글자만 서버에 올리고,
 * 쇼퍼 활동은 서버 status 가 APPROVED(관리자 승인)일 때만 열린다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MembershipSubmitTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    // ---------------- 추출 글자 ----------------

    @Test fun `회원번호와 이름은 남기고 다른 긴 숫자는 가린다`() {
        val text = MembershipOcrText.build(
            listOf(
                OcrRow("본 카드는 대여가 되지 않습니다", 0, 30),
                OcrRow("912345678900 G 1", 40, 70),
                OcrRow("김쇼퍼", 80, 110),
                OcrRow("4111-1111-1111-1111", 120, 150),
                OcrRow("  ", 160, 190),
                OcrRow("SINCE 2017/12", 200, 230),
            ),
        )
        assertEquals("본 카드는 대여가 되지 않습니다\n912345678900 G 1\n김쇼퍼\n${OcrPrivacy.MASK}\nSINCE 2017/12", text)
    }

    @Test fun `추출 글자는 상한까지만 보낸다`() {
        val long = List(200) { OcrRow("ABCDEFGHIJ", it * 40, it * 40 + 30) }
        assertEquals(MembershipOcrText.MAX_LENGTH, MembershipOcrText.build(long).length)
    }

    // ---------------- 제출 ----------------

    @Test fun `이름이 맞는 뒷면 사진만 사진과 글자를 함께 올리고 심사 대기가 된다`() = runTest(dispatcher) {
        val repo = Recording()
        val vm = MembershipVerifyViewModel(repo, CardReader(BACK_OK))
        advanceUntilIdle()
        val photo = byteArrayOf(9, 8, 7)
        vm.onBackCaptured(photo); advanceUntilIdle()

        assertArrayEquals(photo, repo.photo)
        assertTrue(repo.ocrText!!.contains("912345678900"))
        assertTrue(repo.ocrText!!.contains("김쇼퍼"))
        val step = vm.step.value
        assertTrue(step is MembershipStep.Submitted)
        assertFalse((step as MembershipStep.Submitted).maskedNumber.contains("912345678900"))
        assertEquals("PENDING", repo.getMembershipStatus().getOrThrow().status)
    }

    @Test fun `10MB 를 넘는 사진은 올리지 않는다`() = runTest(dispatcher) {
        val repo = Recording()
        val vm = MembershipVerifyViewModel(repo, CardReader(BACK_OK))
        advanceUntilIdle()
        vm.onBackCaptured(ByteArray(MAX_UPLOAD_BYTES + 1)); advanceUntilIdle()

        assertNull(repo.photo)
        assertEquals(PHOTO_TOO_LARGE, vm.error.value)
        assertTrue(vm.step.value is MembershipStep.Back)
    }

    @Test fun `이름이 다르면 사진을 올리지 않는다`() = runTest(dispatcher) {
        val repo = Recording()
        val vm = MembershipVerifyViewModel(repo, CardReader(BACK_OTHER_NAME))
        advanceUntilIdle()
        vm.onBackCaptured(byteArrayOf(1)); advanceUntilIdle()

        assertNull(repo.photo)
        assertEquals(MembershipCardVerifier.REASON_NAME_MISMATCH, vm.error.value)
        assertTrue(vm.step.value is MembershipStep.Back)
    }

    @Test fun `이미 심사 중이면 서버 오류를 보여 주고 제출 화면에 머문다`() = runTest(dispatcher) {
        val repo = Recording()
        repo.submitMembership(byteArrayOf(1), "") // 첫 제출 → PENDING
        val vm = MembershipVerifyViewModel(repo, CardReader(BACK_OK))
        advanceUntilIdle()
        vm.onBackCaptured(byteArrayOf(2)); advanceUntilIdle()

        assertTrue(vm.step.value is MembershipStep.Back)
        assertTrue(vm.error.value != null)
    }

    // ---------------- 승인 상태 ----------------

    @Test fun `서버 status 로만 승인 상태를 나눈다`() {
        assertEquals(ShopperApproval.NotSubmitted, ShopperApproval.from(MembershipStatusDto()))
        assertEquals(ShopperApproval.Pending, ShopperApproval.from(MembershipStatusDto("PENDING")))
        assertEquals(ShopperApproval.Rejected("흐림"), ShopperApproval.from(MembershipStatusDto("REJECTED", "흐림")))
        assertEquals(ShopperApproval.Approved, ShopperApproval.from(MembershipStatusDto("APPROVED")))
        // 모르는 값은 승인·심사 중으로 짐작하지 않는다. 앱이 만료일 같은 값으로 승인을 대신하지도 않는다.
        assertEquals(ShopperApproval.Unknown("SOMETHING"), ShopperApproval.from(MembershipStatusDto("SOMETHING", validUntil = "2099-12-31")))
    }

    @Test fun `승인 1년이 지나면 만료로 보고 만료일을 넘긴다`() {
        assertEquals(ShopperApproval.Expired("2027-12-16"), ShopperApproval.from(MembershipStatusDto("EXPIRED", validUntil = "2027-12-16")))
        assertEquals(ShopperApproval.Expired(null), ShopperApproval.from(MembershipStatusDto("EXPIRED")))
    }

    @Test fun `만료 상태에서는 다시 제출할 수 있고 다시 심사 대기가 된다`() = runTest(dispatcher) {
        val repo = Recording()
        repo.adminDecision = MembershipStatusDto("EXPIRED", validUntil = "2026-12-16")
        val vm = ShopperPendingViewModel(repo)
        vm.refresh(); advanceUntilIdle()
        assertEquals(ShopperApproval.Expired("2026-12-16"), vm.state.value)

        // 다시 제출(가짜 서버는 PENDING·APPROVED 가 아니면 받는다) → 관리자 결정 전이므로 심사 대기
        assertTrue(repo.submitMembership(byteArrayOf(1), "text").isSuccess)
        repo.adminDecision = null
        vm.refresh(); advanceUntilIdle()
        assertEquals(ShopperApproval.Pending, vm.state.value)
    }

    @Test fun `제출 직후에는 승인 대기이고 관리자가 승인해야 승인 상태가 된다`() = runTest(dispatcher) {
        val repo = Recording()
        val vm = ShopperPendingViewModel(repo)
        vm.refresh(); advanceUntilIdle()
        assertEquals(ShopperApproval.NotSubmitted, vm.state.value)

        repo.submitMembership(byteArrayOf(1), "text")
        vm.refresh(); advanceUntilIdle()
        assertEquals(ShopperApproval.Pending, vm.state.value)

        repo.adminDecision = MembershipStatusDto("APPROVED")
        vm.refresh(); advanceUntilIdle()
        assertEquals(ShopperApproval.Approved, vm.state.value)
    }

    @Test fun `상태를 못 불러오면 승인으로 보지 않는다`() = runTest(dispatcher) {
        val repo = Recording(statusFails = true)
        val vm = ShopperPendingViewModel(repo)
        vm.refresh(); advanceUntilIdle()
        assertTrue(vm.state.value is ShopperApproval.Error)
    }

    // ---------------- 대역 ----------------

    /** 가짜 서버에 제출 내용을 기록하고, [adminDecision] 으로 관리자 승인·반려를 흉내 낸다. */
    private class Recording(
        private val delegate: FakeShopperRepository = FakeShopperRepository(),
        private val statusFails: Boolean = false,
    ) : ShopperRepository by delegate {
        var photo: ByteArray? = null
        var ocrText: String? = null
        var adminDecision: MembershipStatusDto? = null

        override suspend fun submitMembership(photo: ByteArray, ocrText: String): Result<MembershipStatusDto> {
            val r = delegate.submitMembership(photo, ocrText)
            if (r.isSuccess && this.photo == null) { this.photo = photo; this.ocrText = ocrText }
            return r
        }

        override suspend fun getMembershipStatus(): Result<MembershipStatusDto> {
            if (statusFails) return Result.failure(IllegalStateException("network"))
            return adminDecision?.let { Result.success(it) } ?: delegate.getMembershipStatus()
        }
    }

    /** 사진과 상관없이 [lines] 를 글자 조각으로 돌려주는 OCR 대역(줄 높이 30px, 신뢰도 없음). */
    private class CardReader(private val lines: List<String>) : ReceiptReader {
        override suspend fun read(image: ByteArray) = lines.mapIndexed { i, t -> OcrFragment(t, 0, i * 60, 400, i * 60 + 30) }
        override suspend fun crop(images: List<ByteArray>, bands: List<CropBand>): ByteArray? = null
    }

    private companion object {
        val BACK_OK = listOf("본 카드는 대여가 되지 않습니다", "912345678900 G 1", "김쇼퍼", "KOREA MEMBER", "SINCE 2017/12")
        val BACK_OTHER_NAME = listOf("본 카드는 대여가 되지 않습니다", "912345678900 G 1", "박다른", "KOREA MEMBER", "SINCE 2017/12")
    }
}
