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

/** 카드에서 읽은 회원 이름과 회원번호. [toString] 은 둘 다 가린다. */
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

/** 카드 확인 실패 화면의 제목과 다시 찍는 방법. 실패 이유([CardStep.Unreadable.reason])는 둘 사이에 따로 보여 준다. */
data class UnreadableGuide(val title: String, val tip: String) {
    companion object {
        /** 읽었지만 이름이 다르거나 뒷면이 아닌 경우는 "읽지 못했어요"가 아니므로 제목을 나눈다. */
        fun of(reason: String): UnreadableGuide = when (reason) {
            // 이름을 한 글자만 잘못 읽어도 여기로 오므로 본인 카드인 경우의 방법도 알려 준다.
            MembershipCardVerifier.REASON_NAME_MISMATCH ->
                UnreadableGuide("회원 이름이 일치하지 않아요", "본인 카드가 맞다면 입력한 이름을 확인하고, 카드의 이름이 잘 보이게 다시 촬영해 주세요.")
            MembershipCardVerifier.REASON_NOT_BACK ->
                UnreadableGuide("카드 뒷면을 찍어 주세요", "회원번호와 이름이 적힌 면을 가이드에 맞춰 다시 촬영해 주세요.")
            else -> UnreadableGuide("회원 정보를 읽지 못했어요", "카드를 평평한 곳에 두고 반사를 피해 다시 촬영해 주세요.")
        }
    }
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
