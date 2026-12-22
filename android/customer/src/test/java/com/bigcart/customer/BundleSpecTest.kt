package com.bigcart.customer

import com.bigcart.customer.data.groupbuy.BundleSpec
import com.bigcart.customer.data.groupbuy.parseBundleSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 소분 구매에서 고를 수 있는 상품명("숫자 x 숫자") 판단. 상품명은 2026-12-22 서버 상품에서 가져왔다. */
class BundleSpecTest {
    private fun count(name: String) = parseBundleSpec(name)?.count

    @Test fun findsSpecInRealNames() {
        assertEquals(BundleSpec("120g x 30개", 30), parseBundleSpec("농심 신라면 120g x 30개"))
        assertEquals(BundleSpec("400G X 6", 6), parseBundleSpec("매일 바이오 그릭요거트 무가당 플레인 400G X 6"))
        assertEquals(BundleSpec("205gx8", 8), parseBundleSpec("백설 햄스빌 베이컨 205gx8"))
        assertEquals(BundleSpec("210 g x 18", 18), parseBundleSpec("햇반 서리태 흑미밥 210 g x 18"))
        assertEquals(BundleSpec("908g x 2", 2), parseBundleSpec("커클랜드 시그니춰 생새우 31-40 908g x 2 Tail On"))
        assertEquals(BundleSpec("250 × 12", 12), parseBundleSpec("매운라면 250 × 12"))
    }

    @Test fun countsOnlyTheNumberAfterTheLastX() {
        assertEquals(2, count("커클랜드 시그니춰먹는샘물 500ml x 40 x 2팩"))
        assertEquals(6, count("커클랜드 시그니춰 먹는 샘물2L x 6 x 6팩"))
        assertEquals(2, count("크리넥스 수프림소프트 3겹 화장지37m x 30롤x 2팩"))
        assertEquals(3, count("풀무원 얇은피고기만두400g x 2 x 3"))
        assertEquals(4, count("썬뷰 유기농 건포도 198g(14.14g x 14개입） x 4"))
    }

    @Test fun lengthIsNotCounted() {
        assertEquals(2, count("이지엔 페이퍼호일 30cm x 75m x 2"))
        assertEquals(2, count("커클랜드 시그니춰 주방용 랩 30cmx231Mx2"))
        assertNull(count("종이호일 30cm x 75m"))
    }

    @Test fun ignoresXThatIsNotBetweenNumbers() =
        assertEquals(10, count("덴마크 2X 모짜렐라&체다 슬라이스 192g x 10"))

    @Test fun rejectsNamesWithoutTheFormat() = listOf(
        "커클랜드 시그니춰 호두 1.36kg", "프렌치버터크라상 12개입", "플레인 베이글 (워터보일드) 900g (8개입)", "아보카도 12입(2.8kg)", "",
    ).forEach { assertNull(it, count(it)) }

    @Test fun rejectsSingleItemAndMixedBundles() = listOf(
        "연어 1.2kg x 1pack",
        "커클랜드 시그니춰 먹는 샘물 2L x 24 + 500ml x 40",
        "데 체코 삼색 푸실리 500g x 3 & 파팔레 500g x 3",
        "하인즈 케찹 910g x 2 + 스위트 랠리쉬 769ml (855g) + 머스타드 396g",
    ).forEach { assertNull(it, count(it)) }
}
