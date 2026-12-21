package com.bigcart.shopper.membership

import com.bigcart.core.util.NameMasker
import com.bigcart.shopper.receipt.MemberNumber
import com.bigcart.shopper.receipt.PhotoQuality
import com.bigcart.shopper.receipt.ReceiptMatcher
import com.bigcart.shopper.receipt.ReceiptReader
import com.bigcart.shopper.ui.membership.MAX_UPLOAD_BYTES
import com.bigcart.shopper.ui.membership.PHOTO_TOO_LARGE
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

/*
 * 멤버십 카드 촬영 단계(가입·재인증 공용, 순수 Kotlin).
 * 사진과 읽은 값은 화면 상태(ViewModel 메모리)에만 두고 로그·문자열로 내보내지 않는다.
 */

/** 카메라로 찍은 카드 사진(JPEG). 바이트가 로그에 찍히지 않게 [toString] 은 크기만 보여 준다. */
class CardPhoto(val jpeg: ByteArray) {
    override fun toString(): String = "CardPhoto(${jpeg.size} bytes)"
}

/** 카드에서 읽은 회원 이름과 회원번호(가린 값만 꺼낼 수 있다). */
data class ReadCard(val name: String, val number: MemberNumber) {
    override fun toString(): String = "ReadCard(name=${NameMasker.mask(name)}, number=${number.masked})"
}

/** 사용자가 "인증하기"로 확인한 카드. 가입하기를 누르면 이 사진을 올린다. */
data class VerifiedCard(val photo: CardPhoto, val card: ReadCard)

/** 촬영 화면 단계. 다시 찍으면 [Camera] 로 돌아가 사진과 읽은 값이 함께 사라진다. */
sealed interface CardStep {
    data object Camera : CardStep
    data class Preview(val photo: CardPhoto) : CardStep
    data class Reading(val photo: CardPhoto) : CardStep
    data class Review(val photo: CardPhoto, val card: ReadCard) : CardStep
    data class Unreadable(val photo: CardPhoto, val reason: String) : CardStep
}

sealed interface CardReadResult {
    data class Readable(val card: ReadCard) : CardReadResult
    data class Unreadable(val reason: String) : CardReadResult
}

/**
 * 카드 사진을 기기 안에서 읽고 카드 이름이 [read] 의 memberName 과 같은지 본다(앱의 사전 확인, 승인은 관리자).
 * 순서: 크기(서버 한도 10MB) → OCR → 사진 품질 → 뒷면 규칙([MembershipCardVerifier.checkBack]).
 */
class MembershipCardReader @Inject constructor(private val reader: ReceiptReader) {
    suspend fun read(photo: CardPhoto, memberName: String): CardReadResult {
        if (photo.jpeg.size > MAX_UPLOAD_BYTES) return CardReadResult.Unreadable(PHOTO_TOO_LARGE)
        val (fragments, longSide) = try {
            reader.read(photo.jpeg) to reader.longSide(photo.jpeg)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return CardReadResult.Unreadable(REASON_READ_FAILED)
        }
        PhotoQuality.check(fragments, longSide)?.let { return CardReadResult.Unreadable(it.message) }
        return when (val r = MembershipCardVerifier.checkBack(ReceiptMatcher.groupRows(fragments), memberName, null)) {
            is BackCheck.Ok -> CardReadResult.Readable(ReadCard(r.name, r.memberNumber))
            is BackCheck.Rejected -> CardReadResult.Unreadable(r.reason)
        }
    }

    companion object {
        const val REASON_READ_FAILED = "사진을 읽지 못했어요. 카드가 화면에 꽉 차게 다시 찍어 주세요."
    }
}
