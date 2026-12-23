package com.bigcart.ai.harness

/**
 * "고기는 빼고", "해산물 싫어", "매운 건 못 먹어" 처럼 넓은 종류를 피하는 말(2026-12-23).
 * 이름에 "고기" 가 없는 닭가슴살 샐러드, 스팸마요 덮밥, 고기만두까지 앱이 뺀다. 모델은 "고기" 대신 앞에서 추천한 상품 이름을 적기도 한다.
 * 알레르기([AllergyGuard])와 달리 입맛의 문제라 들어 있을지 모르는 국물(라면)까지는 빼지 않는다.
 */
object AvoidedGoods {

    /** [said] 고객 말, [name] 상품 이름, [categories] 통째로 빼는 분류, [notName] 이름이 맞아도 빼지 않는 상품, [parent] 더 넓은 종류. */
    private class Kind(
        val label: String,
        said: String,
        val name: Regex,
        val categories: Set<String> = emptySet(),
        val notName: Regex? = null,
        val parent: String? = null,
    ) {
        val said = "(?<![가-힣])(?:$said)"
    }

    private const val BEEF = "소고기|쇠고기|한우|부채살|안창살|갈비살|치마살|토시살|안심 스테이크|등심|채끝"
    private const val PORK = "돼지|돈육|목심|스팸|SPAM|베이컨|햄|소시지|부어스트|후랑크|페퍼로니"
    private const val CHICKEN = "닭|치킨"
    private const val FISH = "연어|갈치|고등어|참치|가다랑어"
    /** 고기 맛이 아니라 고기에 뿌리는 것, 식물성 상품. */
    private val NOT_MEAT = Regex("""시즈닝|스테이크\s*소스|플랜테이블""")

    private val KINDS = listOf(
        Kind("고기", "고기|육류", Regex("""$BEEF|$PORK|$CHICKEN|고기|갈비|오리|만두|교자"""), setOf("정육", "가공육"), NOT_MEAT),
        Kind("소고기", "소고기|쇠고기", Regex(BEEF), notName = NOT_MEAT, parent = "고기"),
        Kind("돼지고기", "돼지고기|돼지", Regex(PORK), notName = Regex("""닭"""), parent = "고기"),
        Kind("닭고기", "닭고기|닭|치킨", Regex(CHICKEN), parent = "고기"),
        Kind("해산물", "해산물|수산물|해물", Regex("""$FISH|새우|굴|다시마"""), setOf("수산")),
        Kind("생선", "생선", Regex(FISH), parent = "해산물"),
        Kind("유제품", "유제품", Regex("""우유|요거트|치즈|버터|크림|피자|아이스크림|하겐다즈|HAAGEN"""), setOf("유제품")),
        Kind("매운 음식", "매운|매콤한", Regex("""매운|매콤|고추|칠리|스리라차|할라피뇨|신라면|왕뚜껑|너구리|김치|페퍼콘"""), notName = Regex("""순한|열무김치""")),
    )

    private const val THING = """(?:종류|류)?\s*(?:거|건|것|걸|음식|맛)?\s*(?:은|는|이|가|을|를|도|만)?"""
    private const val LINK = """\s*(?:이랑|랑|하고|과|와|,)\s*"""
    private val ANY = KINDS.joinToString("|") { it.said }
    private val AVOID = Regex(
        """^$THING(?:$LINK(?:$ANY)$THING)*\s*(?:들어간|든)?\s*(?:거|건|것)?[은는]?\s*(?:다|좀|전부|모두|그다지|너무|이제|요즘|절대|진짜|잘|별로)?\s*""" +
            """(?:빼|말고|없이(?!는)|없는|제외|싫|별로|안\s*(?:좋아|먹(?!은\s*지)|땡|당|들어)|못\s*(?:먹|드)|질[리린렸려])""",
    )
    private val NOT_BEFORE = Regex("""안\s*$""")

    /** [avoided] 피한다고 한 종류, [asked] 찾는다고 한 종류. "고기 말고 닭고기" 는 둘 다 있다. */
    data class Said(val avoided: Set<String> = emptySet(), val asked: Set<String> = emptySet())

    fun read(text: String): Said {
        val avoided = mutableSetOf<String>()
        val asked = mutableSetOf<String>()
        for (k in KINDS) for (m in Regex(k.said).findAll(text)) {
            val no = AVOID.containsMatchIn(text.substring(m.range.last + 1)) || NOT_BEFORE.containsMatchIn(text.substring(0, m.range.first))
            (if (no) avoided else asked) += k.label
        }
        return Said(avoided, asked - avoided)
    }

    /** 앞에서 피한다고 한 것([before])에 이번 말을 더한다. 다시 찾으면 그 종류는 푼다. */
    fun merge(before: Said, now: Said): Said = Said(
        avoided = before.avoided - now.asked + now.avoided,
        // "고기 말고 닭고기" 처럼 넓은 종류를 피하면서 찾는 좁은 종류만 남긴다.
        asked = (before.asked - now.avoided + now.asked).filter { a -> KINDS.first { it.label == a }.parent in before.avoided + now.avoided }.toSet(),
    )

    private val WANTED = Regex("""^$THING\s*(?:좀\s*)?(?:어때|어떨까|추천|골라|먹고\s*싶|먹을래|있[어나니]|줘|주세요|보여)""")

    /** "고기는 어때?" 처럼 분명히 찾는 종류의 낱말. 모델이 뺄 것으로 거꾸로 읽을 때가 있다. */
    fun wanted(text: String): Set<String> = KINDS.filter { k ->
        Regex(k.said).findAll(text).any { WANTED.containsMatchIn(text.substring(it.range.last + 1)) }
    }.map { it.label }.toSet()

    /** 모델이 뺄 것으로 적은 종류. 고객이 실제로 말한 종류일 때만 믿는다. */
    fun fromModel(words: List<String>, text: String): Said =
        Said(KINDS.filter { k -> Regex(k.said).containsMatchIn(text) && words.any { Regex(k.said).matches(it) } }.map { it.label }.toSet())

    fun isKind(word: String): Boolean = KINDS.any { Regex(it.said).matches(word) }

    fun isAvoided(item: CatalogItem, said: Said): Boolean =
        said.avoided.any { matches(item, it) } && said.asked.none { matches(item, it) }

    private fun matches(item: CatalogItem, label: String): Boolean {
        val k = KINDS.first { it.label == label }
        return item.category in k.categories || k.name.containsMatchIn(item.name) && k.notName?.containsMatchIn(item.name) != true
    }
}
