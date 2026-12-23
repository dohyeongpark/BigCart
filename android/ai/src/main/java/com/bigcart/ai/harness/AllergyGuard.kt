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
            "우유", Regex("""우유|유제품|유당|치즈|버터|요거트|요구르트"""),
            Regex("""우유|유청|치즈|버터|요거트|요구르트|크림|라떼|피자|라자냐|산양유|초코|초콜릿"""), setOf("유제품", "베이커리", "디저트", "과자·스낵", "건강식품"),
        ),
        Allergen(
            "계란", Regex("""계란|달걀|난류"""),
            Regex("""계란|달걀|마요|만두|교자|카스테라"""), setOf("계란", "베이커리", "디저트"),
        ),
        Allergen(
            "갑각류·해산물", Regex("""새우|갑각류|꽃게|대게|게살|랍스터|해산물|해물|조개|전복|홍합|생선|오징어|문어|낙지|고등어|연어|참치|갈치|${alone("게")}|${alone("굴")}"""),
            Regex("""새우|게살|크랩|랍스터|굴소스|참치|연어|다시마쯔유|완탕|하가우|딤섬|해물|어묵"""), setOf("수산"),
        ),
        Allergen(
            "밀", Regex("""밀가루|글루텐|${alone("밀")}|${alone("빵")}"""),
            Regex("""라면|스파게티|파스타|피자|라자냐|만두|교자|완탕|딤섬|짜파게티|너구리|왕뚜껑|카레|간장"""), setOf("면·곡물", "베이커리", "시리얼", "과자·스낵"),
        ),
        Allergen("콩", Regex("""대두|(?<!땅)콩"""), Regex("""(?<!땅)콩|두부|된장|간장|고추장|쌈장|두유"""), setOf("두부·반찬")),
        // 고기는 가공식품에 국물이나 분말로 섞이는 일이 많아 넓게 뺀다.
        Allergen(
            "돼지고기", Regex("""돼지|돈육|삼겹|베이컨|${alone("고기")}|육류"""),
            Regex("""돼지|돈육|삼겹|목심|햄|소시지|베이컨|부어스트|후랑크|스팸|페퍼로니|피자|만두|교자|딤섬|완탕|라면|짜파게티|너구리|왕뚜껑"""), setOf("가공육"),
        ),
        Allergen(
            "소고기", Regex("""소고기|쇠고기|한우|우육|${alone("고기")}|육류"""),
            Regex("""소고기|쇠고기|한우|우육|부채살|갈비|등심|초이스|불고기|다시다|사골|만두|교자|라면|짜파게티|너구리|왕뚜껑|카레"""), setOf("가공육"),
        ),
        Allergen(
            "닭고기", Regex("""닭|치킨|${alone("고기")}|육류"""),
            Regex("""닭|치킨|스톡|만두|교자|라면|왕뚜껑"""), setOf("가공육"),
        ),
        Allergen("복숭아", Regex("""복숭아|황도|백도|천도"""), Regex("""복숭아|피치|황도|백도|천도|자두|후르츠|과일""")),
        Allergen("토마토", Regex("""토마토"""), Regex("""토마토|케첩|케찹|피자|라자냐|칠리|살사|파스타소스""")),
        // 종류로 말한 알레르기. 이름에 "과일" 이 없는 딸기, 망고, 주스도 과일이다.
        Allergen(
            "과일", Regex("""과일|후르츠"""),
            Regex("""과일|후르츠|주스|착즙|베리|딸기|망고|바나나|사과|레몬|자몽|오렌지|포도|감귤|유자|매실|복숭아|파인애플|키위|자두|프룬|아보카도|코코넛|ABC|샐러드|젤리|그래놀라|잼"""),
            setOf("과일", "건과일"),
        ),
        Allergen("채소", Regex("""채소|야채"""), Regex("""채소|야채|샐러드|버섯|양파|마늘|토마토|브로콜리|두릅|김치|고추|ABC"""), setOf("채소")),
        Allergen("메밀", Regex("""메밀"""), Regex("""메밀|소바|냉면|막국수""")),
        Allergen("참깨", Regex("""참깨|${alone("깨")}"""), Regex("""참깨|참기름|쌈장|드레싱|비빔""")),
    )

    /** 한 글자 재료("게", "밀"). 다른 낱말의 일부는 아니고 조사는 붙을 수 있다. */
    private fun alone(w: String) = """(?<![가-힣])$w(?=$|[^가-힣]|이랑|이요|이에요|이야|이고|이$|이\s|가\s|랑|하고|은|는|을|를|도|요|와|과|예요)"""

    /** 알레르기, 알러지, 앨러지, 알레지처럼 다르게 쓰는 말과 "두드러기가 나요", "먹으면 간지러워요". */
    private const val WORD = """[알앨]\s?[러레르][르러레]?\s?[지기쥐]|allergy"""
    val CUE = Regex("""$WORD|두드러기|먹으면.{0,8}(가려|간지|부어|붓)""", RegexOption.IGNORE_CASE)
    /** "알레르기는 없어". "알레르기 없는 걸로" 는 알레르기가 있다는 말이다. */
    private val NO_ALLERGY = Regex("""($WORD)[는은가이도]?\s*(이제\s*|지금은?\s*|다\s*)?(없(?!는\s*(걸|거|것|상품|음식|간식|제품))|아니)""", RegexOption.IGNORE_CASE)
    /** 한 문장에 "없고 … 있어" 가 섞이면 나눠 읽는다. */
    private val TURN = Regex("""(?<=없고|없지만|없는데|아니고|아니라)\s*,?\s*|(?<=[.!?\n])\s*""")
    private val CANNOT_EAT = Regex("""못\s*먹|안\s*(먹|돼|되)|조심""")

    /** 고객 말에서 읽은 알레르기. [added] 새로 말한 것, [removed] 없다고 한 것, [none] 재료를 대지 않고 "없어요" 라고 한 것. */
    data class Said(val added: Set<String> = emptySet(), val removed: Set<String> = emptySet(), val none: Boolean = false)

    /** 알레르기가 있다는 말인지. "알레르기는 없어" 는 아니다. */
    fun mentions(text: String): Boolean = text.split(TURN).any { CUE.containsMatchIn(it) && !NO_ALLERGY.containsMatchIn(it) }

    /**
     * 알레르기 말 읽기. [answering] 이면 "어떤 음식에 알레르기가 있으세요?" 에 대한 답이라 알레르기라는 말이 없어도 재료로 읽는다.
     * [isFood] 는 위 목록에 없는 재료("키위")가 먹거리 낱말인지 본다.
     */
    fun read(text: String, answering: Boolean, isFood: (String) -> Boolean): Said {
        var said = Said()
        for (part in text.split(TURN)) {
            val cue = CUE.findAll(part).lastOrNull()
            if (cue == null) {
                if (answering) said = said.copy(added = said.added + namesIn(part, isFood))
                continue
            }
            // "땅콩 알러지 있는데 우유 추천해줘" 의 우유는 찾는 상품이다. 재료는 앞에서 읽고, 앞에 없을 때만 뒤를 본다.
            val before = namesIn(part.substring(0, cue.range.last + 1), isFood)
            val after = part.substring(cue.range.last + 1)
            val names = if (before.isEmpty() || CANNOT_EAT.containsMatchIn(after)) before + namesIn(after, isFood) else before
            said = when {
                !NO_ALLERGY.containsMatchIn(part) -> said.copy(added = said.added + names)
                names.isEmpty() -> said.copy(none = true)
                else -> said.copy(removed = said.removed + names)
            }
        }
        return said
    }

    /** 모델이 적은 재료를 앱이 아는 이름으로 바꾼다. 목록에 없으면 상품 이름으로만 거른다. */
    fun labelsOf(words: List<String>): Set<String> = words.flatMap { w ->
        val known = ALLERGENS.filter { it.asked.containsMatchIn(w) }.map { it.label }
        known.ifEmpty { listOfNotNull(w.trim().takeIf { it.length in 2..8 && it !in NOT_ALLERGEN && !CUE.containsMatchIn(it) && !NOT_FOOD.containsMatchIn(it) }) }
    }.toSet()

    private fun namesIn(text: String, isFood: (String) -> Boolean): Set<String> {
        val known = ALLERGENS.filter { it.asked.containsMatchIn(text) }.map { it.label }
        val others = KoreanText.rawTokens(text).filter { t -> ALLERGENS.none { it.asked.containsMatchIn(t) } && !CUE.containsMatchIn(t) }
            .mapNotNull { t -> KoreanText.stems(t.replace(ENDING, "")).firstOrNull { it.length >= 2 && it !in NOT_ALLERGEN && isFood(it) } }
        return (known + others).toSet()
    }

    private val ENDING = Regex("""(이요|이에요|예요|입니다|이야|요)$""")
    private val NOT_ALLERGEN = setOf("간식", "과자", "음료", "음식", "반찬", "식품", "재료", "안주", "간편식", "밀키트", "디저트", "먹거리", "고기")

    /** 음식이 아닌 알레르기("꽃가루"). */
    val NOT_FOOD = Regex("""꽃가루|먼지|진드기|고양이|강아지|동물|털|금속|햇빛|화장품|약물""")

    /** 재료별 규칙이 없어 상품 이름으로만 거르는 것인지. */
    private fun nameOnly(label: String) = ALLERGENS.none { it.label == label }

    fun isRisky(item: CatalogItem, labels: Set<String>): Boolean = ALLERGENS.any { a ->
        a.label in labels && (item.category in a.categories || a.name.containsMatchIn(item.name) || a.asked.containsMatchIn(item.name))
    } || labels.filter(::nameOnly).any { w ->
        val word = KoreanText.compact(w)
        (listOf(item.name, item.category) + item.keywords).any { word in KoreanText.compact(it) }
    }

    /** 찾을 상품 단어가 알레르기 재료 자체인지("땅콩 없는 걸" 의 땅콩). */
    fun isAllergen(word: String, labels: Set<String>): Boolean = ALLERGENS.any { it.label in labels && it.asked.containsMatchIn(word) } || labels.any { nameOnly(it) && it in word }

    /** 찾는 상품이 매장에 있지만 알레르기 때문에 모두 뺐을 때. */
    fun allRemoved(labels: Set<String>): String =
        "말씀하신 상품은 매장에 있지만 모두 ${labels.joinToString(", ")} 성분이 들어 있을 수 있어서 뺐어요. 다른 종류로 찾아 드릴까요?"

    /** 추천에 붙이는 안내. [again] 이면 앞에서 자세히 말했으므로 짧게 쓴다. */
    fun notice(labels: Set<String>, again: Boolean = false): String {
        val byName = labels.filter(::nameOnly)
        val limit = if (byName.isEmpty()) "" else "${KoreanText.topic(byName.joinToString(", "))} 상품 이름에 적힌 것만 뺄 수 있어요. "
        val names = labels.joinToString(", ")
        return if (again) "$names 성분이 들어 있을 만한 상품은 이번에도 뺐어요. ${limit}드시기 전에 포장의 알레르기 표시를 확인해 주세요"
        else "$names 성분이 들어 있을 만한 상품은 뺐어요. ${limit}그래도 제가 성분표를 볼 수는 없으니, 드시기 전에 포장의 알레르기 표시를 꼭 확인해 주세요"
    }

    /** 재료를 듣고 하는 대답. */
    fun remembered(labels: Set<String>): String {
        val byName = labels.filter(::nameOnly)
        val limit = if (byName.isEmpty()) "" else " ${KoreanText.topic(byName.joinToString(", "))} 상품 이름에 적힌 것만 뺄 수 있으니 포장의 알레르기 표시도 확인해 주세요."
        return "네, ${labels.joinToString(", ")} 알레르기를 기억할게요. 들어 있을 만한 상품은 앞으로 빼고 찾아 드릴게요.$limit 오늘은 어떤 걸 찾으세요?"
    }

    /** 알레르기를 알려 주기만 한 말인지. 찾는 상품이나 다른 부탁이 섞여 있으면 아니다. */
    fun onlyTells(text: String, labels: Set<String>): Boolean =
        KoreanText.rawTokens(text).all { t -> FILLER.matches(t) || CUE.containsMatchIn(t) || isAllergen(t, labels) } && '?' !in text

    private val FILLER = Regex(
        """(제가|저는|저|음식|식품|재료|나는|난|내가|나|우리|저희|(아이|애|애기|아기|딸|아들|남편|아내|친구|가족|엄마|아빠|어머니|아버지|손님|동생|언니|누나|형|오빠)[가이는은도]?|네|응|어|음|아|참|그리고|또|한테|""" +
            """심한|심하게|심해요?|심해서|조금|좀|약간|있.{0,5}|못|안|잘|먹[어는고으].{0,3}|돼요?|되.{0,3}|나요?|나서|올라와요?|에|이랑|랑|하고|도|둘\s?다|다|같아요?|이요|요|건|게|거든요?|[지기])""",
    )
}
