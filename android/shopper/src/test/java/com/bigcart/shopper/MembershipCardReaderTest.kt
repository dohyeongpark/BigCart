package com.bigcart.shopper

import com.bigcart.shopper.membership.CardPhoto
import com.bigcart.shopper.membership.CardReadResult
import com.bigcart.shopper.membership.MembershipCardReader
import com.bigcart.shopper.membership.MembershipCardVerifier
import com.bigcart.shopper.membership.UnreadableGuide
import com.bigcart.shopper.receipt.OcrFragment
import com.bigcart.shopper.receipt.PhotoQuality
import com.bigcart.shopper.receipt.ReceiptReader
import com.bigcart.shopper.ui.membership.MAX_UPLOAD_BYTES
import com.bigcart.shopper.ui.membership.PHOTO_TOO_LARGE
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** 가입 화면의 카드 읽기: 크기 → OCR → 사진 품질 → 뒷면 이름 대조. 카드 글자는 가상 값이다. */
class MembershipCardReaderTest {
    private val photo = CardPhoto(byteArrayOf(1, 2, 3))

    @Test fun `이름이 맞는 뒷면이면 카드 이름과 가린 회원번호를 돌려준다`() = runTest {
        val r = MembershipCardReader(Ocr(BACK)).read(photo, "이서진")

        val card = (r as CardReadResult.Readable).card
        assertEquals("이서진", card.name)
        assertEquals("●●●● ●●●● ●●01", card.number.masked)
        assertFalse("912345678901" in r.toString())
        assertFalse("이서진" in r.toString())
    }

    @Test fun `카드 이름이 입력한 이름과 다르면 읽지 못한 것으로 본다`() = runTest {
        val r = MembershipCardReader(Ocr(BACK)).read(photo, "박도형")
        assertEquals(CardReadResult.Unreadable(MembershipCardVerifier.REASON_NAME_MISMATCH), r)
    }

    @Test fun `실패 화면 제목은 이름이 다를 때와 뒷면이 아닐 때만 다르고 나머지는 읽지 못했다고 한다`() = runTest {
        suspend fun title(lines: List<String>, name: String) =
            UnreadableGuide.of((MembershipCardReader(Ocr(lines)).read(photo, name) as CardReadResult.Unreadable).reason).title

        assertEquals("회원 이름이 일치하지 않아요", title(BACK, "박도형"))
        assertEquals("카드 뒷면을 찍어 주세요", title(listOf("COSTCO", "WHOLESALE", "GOLD STAR MEMBER"), "이서진"))
        assertEquals("회원 정보를 읽지 못했어요", title(BACK - "9123 4567 8901 G 1", "이서진"))
        assertEquals("회원 정보를 읽지 못했어요", title(BACK - "이서진", "이서진"))
        assertEquals("회원 정보를 읽지 못했어요", title(emptyList(), "이서진"))
    }

    @Test fun `10MB 를 넘는 사진은 OCR 없이 다시 찍게 한다`() = runTest {
        val ocr = Ocr(BACK)
        val r = MembershipCardReader(ocr).read(CardPhoto(ByteArray(MAX_UPLOAD_BYTES + 1)), "이서진")
        assertEquals(CardReadResult.Unreadable(PHOTO_TOO_LARGE), r)
        assertEquals(0, ocr.calls)
    }

    @Test fun `글자가 작거나 흐리면 사진 품질 안내를 돌려준다`() = runTest {
        val tiny = Ocr(BACK, lineHeight = 8)
        assertEquals(CardReadResult.Unreadable(PhotoQuality.Issue.TOO_SMALL.message), MembershipCardReader(tiny).read(photo, "이서진"))
        val blurry = Ocr(BACK, confidence = 0.3f)
        assertEquals(CardReadResult.Unreadable(PhotoQuality.Issue.BLURRY.message), MembershipCardReader(blurry).read(photo, "이서진"))
    }

    @Test fun `OCR 이 실패하면 다시 찍어 달라고 한다`() = runTest {
        val r = MembershipCardReader(Ocr(BACK, error = IllegalStateException("engine"))).read(photo, "이서진")
        assertEquals(CardReadResult.Unreadable(MembershipCardReader.REASON_READ_FAILED), r)
    }

    @Test fun `읽기를 취소하면 실패 결과로 바꾸지 않고 취소를 그대로 넘긴다`() = runTest {
        try {
            MembershipCardReader(Ocr(BACK, error = CancellationException("back"))).read(photo, "이서진")
            fail("취소가 결과로 바뀌었다")
        } catch (e: CancellationException) {
            assertTrue(e.message == "back")
        }
    }

    /** 사진과 상관없이 [lines] 를 줄마다 글자 조각으로 돌려주는 OCR 대역. */
    private class Ocr(
        private val lines: List<String>,
        private val lineHeight: Int = 30,
        private val confidence: Float? = null,
        private val error: Exception? = null,
    ) : ReceiptReader {
        var calls = 0
        override suspend fun read(image: ByteArray): List<OcrFragment> {
            calls++
            error?.let { throw it }
            return lines.mapIndexed { i, t -> OcrFragment(t, 0, i * 60, 400, i * 60 + lineHeight, confidence) }
        }
    }

    private companion object {
        val BACK = listOf("본 카드는 대여가 되지 않습니다", "9123 4567 8901 G 1", "이서진", "KOREA MEMBER", "SINCE 2020/01")
    }
}
