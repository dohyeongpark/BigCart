package com.bigcart.shopper.membership

import com.bigcart.shopper.receipt.MemberNumber
import com.bigcart.shopper.receipt.OcrPrivacy
import com.bigcart.shopper.receipt.OcrRow
import java.time.LocalDate

/*
 * 쇼퍼 회원권 기기 인증 규칙(순수 Kotlin). 사진은 카메라로만 받고(갤러리 금지), 앞면 → 뒷면 순서로 확인한다.
 *
 * 기준 카드: docs/ocr_test/membership_card 의 코스트코 코리아 회원 카드(개인정보라 저장소에는 없다).
 *  앞면: "COSTCO WHOLESALE" 로고 + 카드 종류 한 가지
 *        GOLD STAR MEMBER(골드스타) / BUSINESS MEMBER(비즈니스) / EXECUTIVE MEMBER(이그제큐티브 골드스타·비즈니스)
 *        + "WWW.COSTCO.COM", "NON-TRANSFERABLE". 이름·회원번호는 없다.
 *  뒷면: 맨 위 "본 카드는 대여가 되지 않습니다" 안내, 회원번호 12자리 + 종류 글자(G·B) + 가족 번호,
 *        그 아래 회원 이름, 바코드, 사진, "KOREA MEMBER SINCE 2017/12".
 *
 * 뒷면에서는 회원번호와 이름을 뽑는다. 회원번호는 뒷면이 맞는지(12자리 형식) 확인하는 데만 쓰고,
 * 가린 표시값만 화면에 남긴다. 이름은 가입한 회원 이름과 같아야 통과한다.
 * 사진·회원번호·이름은 저장하지도 서버로 보내지도 않는다. 서버에는 카드 종류와 "기기 인증 통과" 만 알린다.
 */

/** 카드 앞면 종류. [backLetters] 는 뒷면 회원번호 옆에 찍히는 종류 글자. */
enum class MembershipCardType(val label: String, val backLetters: Set<Char>) {
    GOLD_STAR("골드스타", setOf('G')),
    BUSINESS("비즈니스", setOf('B')),
    EXECUTIVE("이그제큐티브", setOf('G', 'B')),
}

sealed interface FrontCheck {
    data class Ok(val type: MembershipCardType) : FrontCheck
    data class Rejected(val reason: String) : FrontCheck
}

sealed interface BackCheck {
    /** [memberNumber] 는 가린 값만 보여 주는 [MemberNumber], [name] 은 카드에서 읽은 이름(회원 이름과 같음). */
    data class Ok(val memberNumber: MemberNumber, val name: String, val typeLetter: Char? = null) : BackCheck {
        /** 뒷면 종류 글자로 짐작한 카드 종류(G 골드스타, B 비즈니스). 이그제큐티브는 뒷면만으로 구분할 수 없다. */
        val type: MembershipCardType? get() = when (typeLetter) {
            'G' -> MembershipCardType.GOLD_STAR
            'B' -> MembershipCardType.BUSINESS
            else -> null
        }
    }
    data class Rejected(val reason: String) : BackCheck
}

/** 회원권 인증 유효기간. 우선 1년(2026-12-16 사용자 결정). TODO(B-서버): 서버가 만료일을 정해 내려주면 서버 값을 표시한다. */
object MembershipValidity {
    const val VALID_YEARS = 1L
    fun validUntil(verifiedOn: LocalDate): LocalDate = verifiedOn.plusYears(VALID_YEARS)
    fun isValid(validUntil: LocalDate, today: LocalDate): Boolean = !today.isAfter(validUntil)
}

object MembershipCardVerifier {
    /**
     * 앞면 확인을 인증 흐름에 넣을지. 2026-12-16 사용자 결정으로 지금은 앞면을 빼고 뒷면만 확인한다.
     * 앞면 규칙([checkFront])과 테스트는 그대로 두었고, 다시 넣을 때 이 값만 true 로 바꾼다.
     */
    const val CHECK_FRONT = false

    const val REASON_NOT_FRONT = "코스트코 회원 카드 앞면이 보이지 않아요. 로고와 카드 종류가 보이게 다시 찍어 주세요."
    const val REASON_BACK_SHOWN = "뒷면이 찍혔어요. 먼저 카드 앞면(COSTCO 로고 쪽)을 찍어 주세요."
    const val REASON_MANY_CARDS = "카드가 여러 장 보여요. 내 카드 한 장만 화면에 담아 주세요."
    const val REASON_NOT_BACK = "카드 뒷면이 보이지 않아요. 회원번호와 이름이 보이게 다시 찍어 주세요."
    const val REASON_NO_NUMBER = "회원번호를 읽지 못했어요. 빛 반사가 없게 다시 찍어 주세요."
    const val REASON_NO_NAME = "카드의 이름을 읽지 못했어요. 이름이 잘 보이게 다시 찍어 주세요."
    const val REASON_NAME_MISMATCH = "카드의 이름이 가입한 회원 이름과 달라요. 본인 카드만 인증할 수 있어요."
    const val REASON_TYPE_MISMATCH = "앞면과 뒷면이 다른 카드예요. 같은 카드의 뒷면을 찍어 주세요."

    /** 뒷면에서 이름이 아닌 고정 글자(영문은 대문자, 한글은 그대로). */
    private val BACK_WORDS = listOf("KOREA", "MEMBER", "SINCE", "COSTCO", "WHOLESALE", "GOLD", "STAR", "BUSINESS", "EXECUTIVE")
    private val BACK_NOTICE = listOf("대여", "양도", "본카드", "타인")

    // ---------------- 앞면 ----------------

    /** 앞면 확인: 로고(COSTCO·WHOLESALE 중 하나 이상) + 카드 종류 한 가지. 뒷면 특징이 보이면 거절. */
    fun checkFront(rows: List<OcrRow>): FrontCheck {
        val text = rows.joinToString(" ") { it.text }
        if (looksLikeBack(rows)) return FrontCheck.Rejected(REASON_BACK_SHOWN)
        val n = latin(text)
        val brand = fuzzyContains(n, "COSTCO", 1) || fuzzyContains(n, "WHOLESALE", 2)
        val types = buildSet {
            if (fuzzyContains(n, "EXECUTIVE", 2)) add(MembershipCardType.EXECUTIVE)
            if (fuzzyContains(n, "GOLDSTAR", 1)) add(MembershipCardType.GOLD_STAR)
            if (fuzzyContains(n, "BUSINESS", 1)) add(MembershipCardType.BUSINESS)
        }
        val member = fuzzyContains(n, "MEMBER", 1)
        return when {
            !brand || !member || types.isEmpty() -> FrontCheck.Rejected(REASON_NOT_FRONT)
            types.size > 1 -> FrontCheck.Rejected(REASON_MANY_CARDS)
            else -> FrontCheck.Ok(types.single())
        }
    }

    // ---------------- 뒷면 ----------------

    /**
     * 뒷면 확인: 뒷면 표시(대여 안내 또는 KOREA MEMBER SINCE) + 회원번호 12자리 + 이름이 [memberName] 과 같음.
     * [frontType] 이 있으면 회원번호 옆 종류 글자(G·B)가 앞면 종류와 맞는지도 본다(못 읽었으면 넘어간다).
     */
    fun checkBack(rows: List<OcrRow>, memberName: String, frontType: MembershipCardType?): BackCheck {
        if (!looksLikeBack(rows)) return BackCheck.Rejected(REASON_NOT_BACK)
        val numberIdx = rows.indexOfFirst { OcrPrivacy.findMemberNumber(it.text) != null }
        if (numberIdx < 0) return BackCheck.Rejected(REASON_NO_NUMBER)
        val number = OcrPrivacy.findMemberNumber(rows[numberIdx].text)!!

        val letter = typeLetter(rows[numberIdx].text)
        if (frontType != null && letter != null && letter !in frontType.backLetters) return BackCheck.Rejected(REASON_TYPE_MISMATCH)

        val expected = normalizeName(memberName)
        if (expected.isEmpty()) return BackCheck.Rejected(REASON_NO_NAME)
        // 회원번호 아래 줄부터 이름 후보를 찾는다(못 찾으면 위쪽 줄도 본다). 가린 뒤의 글자만 본다.
        val ordered = rows.drop(numberIdx + 1) + rows.take(numberIdx)
        val candidates = ordered.map { OcrPrivacy.maskNumbers(it.text) }.mapNotNull(::nameCandidate)
        if (candidates.isEmpty()) return BackCheck.Rejected(REASON_NO_NAME)
        val name = candidates.firstOrNull { normalizeName(it) == expected } ?: return BackCheck.Rejected(REASON_NAME_MISMATCH)
        return BackCheck.Ok(number, name, letter)
    }

    /** 이름 비교용: 공백·점·기호를 지우고 영문은 대문자로. "홍 길동" == "홍길동", "Hong Gil-dong" == "HONG GILDONG". */
    fun normalizeName(name: String): String = name.filter { it.isLetter() }.uppercase()

    /**
     * 한 줄이 이름처럼 보이면 그 글자를, 아니면 null.
     * 한글 2~5자(공백 무시)만 있는 줄, 또는 영문 단어 2~4개(고정 문구 제외)만 있는 줄.
     */
    fun nameCandidate(text: String): String? {
        val t = text.trim()
        if (t.any { it.isDigit() } || OcrPrivacy.MASK in t) return null
        val hangul = t.filter { it in '가'..'힣' }
        if (hangul.length in 2..5 && t.filterNot { it.isWhitespace() }.all { it in '가'..'힣' }) {
            return if (BACK_NOTICE.any { it in hangul }) null else hangul
        }
        val words = t.uppercase().split(Regex("""[\s.\-]+""")).filter { it.isNotEmpty() }
        if (words.size in 2..4 && words.all { w -> w.all { it in 'A'..'Z' } } && words.none { it in BACK_WORDS }) return t
        return null
    }

    /** 뒷면 특징: 대여 안내 문구, 또는 KOREA MEMBER / MEMBER SINCE, 또는 12자리 회원번호. */
    fun looksLikeBack(rows: List<OcrRow>): Boolean {
        val joined = rows.joinToString(" ") { it.text }
        val hangul = joined.filter { it in '가'..'힣' }
        val n = latin(joined)
        return ("대여" in hangul && "카드" in hangul) || fuzzyContains(n, "MEMBERSINCE", 2) || fuzzyContains(n, "KOREAMEMBER", 2) ||
            rows.any { OcrPrivacy.findMemberNumber(it.text) != null }
    }

    /** 회원번호 뒤 종류 글자. "9xxxxxxxxx00 G 1" → 'G'. */
    private fun typeLetter(text: String): Char? =
        Regex("""\d[\d \-]{10,16}\d\s*([A-Za-z])\b""").find(text)?.groupValues?.get(1)?.uppercase()?.single()?.takeIf { it == 'G' || it == 'B' }

    /** 영문 비교용: 대문자, 영문·숫자만, OCR 이 자주 헷갈리는 0→O. */
    private fun latin(s: String) = s.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.replace('0', 'O')

    /** [haystack] 안에 [word] 와 글자 [maxEdits] 개 이하로 다른 구간이 있으면 true(같은 길이 창의 치환 거리 + 한 글자 누락). */
    fun fuzzyContains(haystack: String, word: String, maxEdits: Int): Boolean {
        if (word in haystack) return true
        for (len in (word.length - 1)..(word.length + 1)) {
            if (len <= 0 || len > haystack.length) continue
            for (i in 0..haystack.length - len) {
                if (editDistance(haystack.substring(i, i + len), word) <= maxEdits) return true
            }
        }
        return false
    }

    private fun editDistance(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val tmp = dp[j]
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return dp[b.length]
    }
}
