package com.bigcart.ai.harness

/**
 * 알레르기를 말한 고객에게 추천할 때의 안전 규칙(2026-12-23). 모델이 아니라 앱이 지킨다.
 * 카탈로그에는 성분표가 없다. 그래서 이름과 분류로 들어 있을 만한 상품을 넓게 빼고, 그래도 "없다" 고 보장하지 않고 포장 확인을 안내한다.
 */
object AllergyGuard {

    /** [asked] 고객 말에서 찾는 표현, [name] 상품 이름에 있으면 빼는 말, [categories] 통째로 빼는 분류. */
    private class Allergen(val label: String, val asked: Regex, val name: Regex, val categories: Set<String> = emptySet())

    private val ALLERGENS = listOf(
        Allergen(
            "땅콩·견과류",
            Regex("""땅콩|피넛|견과|아몬드|호두|캐슈|피스타치오|헤이즐넛|마카다미아|피칸|너트|잣"""),
            Regex("""땅콩|피넛|견과|넛|너트|아몬드|호두|캐슈|피스타치오|헤이즐|마카다미아|피칸|잣|초코|초콜릿|그래놀라|페스토|nut|almond""", RegexOption.IGNORE_CASE),
            // 견과가 섞이거나 같은 설비에서 만드는 일이 흔한 가공식품.
            setOf("견과류", "과자·스낵", "시리얼", "베이커리", "디저트", "건강식품"),
        ),
        Allergen(
            "우유", Regex("""우유|유제품|유당|치즈|버터"""),
            Regex("""우유|유청|치즈|버터|요거트|요구르트|크림|라떼|피자|라자냐|산양유|초코|초콜릿"""), setOf("유제품", "베이커리", "디저트", "과자·스낵", "건강식품"),
        ),
        Allergen(
            "계란", Regex("""계란|달걀|난류"""),
            Regex("""계란|달걀|마요|만두|교자|카스테라"""), setOf("계란", "베이커리", "디저트"),
        ),
        Allergen(
            "갑각류·해산물", Regex("""새우|갑각류|꽃게|게살|랍스터|해산물|조개|생선"""),
            Regex("""새우|게살|크랩|랍스터|굴소스|참치|연어|다시마쯔유|완탕|하가우|딤섬|해물|어묵"""), setOf("수산"),
        ),
        Allergen(
            "밀", Regex("""밀가루|글루텐|(?<![가-힣])밀(?![가-힣])"""),
            Regex("""라면|스파게티|파스타|피자|라자냐|만두|교자|완탕|딤섬|짜파게티|너구리|왕뚜껑|카레|간장"""), setOf("면·곡물", "베이커리", "시리얼", "과자·스낵"),
        ),
        Allergen("콩", Regex("""대두|(?<!땅)콩"""), Regex("""(?<!땅)콩|두부|된장|간장|고추장|쌈장|두유"""), setOf("두부·반찬")),
    )

    private val CUE = Regex("""알레르기|알러지|알러쥐""")
    private val NO_ALLERGY = Regex("""(알레르기|알러지|알러쥐)[는은가이]?\s*(없|아니)""")

    /** 알레르기가 있다는 말인지. "알레르기는 없어" 는 아니다. */
    fun mentions(text: String): Boolean = CUE.containsMatchIn(text) && !NO_ALLERGY.containsMatchIn(text)

    /** 고객이 말한 알레르기 이름. [mentions] 인데 비어 있으면 무엇인지 모르는 것이다. */
    fun allergensIn(text: String): Set<String> =
        if (!mentions(text)) emptySet() else ALLERGENS.filter { it.asked.containsMatchIn(text) }.map { it.label }.toSet()

    fun isRisky(item: CatalogItem, labels: Set<String>): Boolean = ALLERGENS.any { a ->
        a.label in labels && (item.category in a.categories || a.name.containsMatchIn(item.name) || a.asked.containsMatchIn(item.name))
    }

    /** 찾을 상품 단어가 알레르기 재료 자체인지("땅콩 없는 걸" 의 땅콩). */
    fun isAllergen(word: String, labels: Set<String>): Boolean = ALLERGENS.any { it.label in labels && it.asked.containsMatchIn(word) }

    fun notice(labels: Set<String>): String =
        "${labels.joinToString(", ")} 성분이 들어 있을 만한 상품은 뺐어요. 그래도 제가 성분표를 볼 수는 없으니, 드시기 전에 포장의 알레르기 표시를 꼭 확인해 주세요"
}
