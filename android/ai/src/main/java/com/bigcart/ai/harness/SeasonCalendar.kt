package com.bigcart.ai.harness

import java.util.Calendar

/**
 * "제철 음식 추천해줘" 용 제철 달력(2026-12-22). 오늘 날짜의 달로 제철 재료를 찾고, 매장 카탈로그에 있는 것만 추천한다.
 * 네트워크 없이 기기 날짜만 쓴다. 같은 달 안에서는 위에 있는 재료가 먼저다.
 *
 * 근거: 농촌진흥청 이달의 식재료, 해양수산부 이달의 수산물(12월·가을 품목)과 공개된 월별 제철 목록.
 * 자료마다 달이 조금씩 다르고, 딸기 12~2월(하우스 재배)처럼 일반적으로 알려진 출하 시기로 보탠 것도 있다.
 */
object SeasonCalendar {

    enum class Group { FRUIT, VEGETABLE, SEAFOOD }

    data class Food(val name: String, val group: Group, val months: Set<Int>, val queries: List<String> = listOf(name))

    val foods: List<Food> = listOf(
        Food("굴", Group.SEAFOOD, setOf(11, 12, 1, 2)),
        Food("감귤", Group.FRUIT, setOf(11, 12, 1, 2)),
        Food("딸기", Group.FRUIT, setOf(12, 1, 2, 3, 4, 5)),
        Food("브로콜리", Group.VEGETABLE, setOf(11, 12, 1, 2)),
        Food("갈치", Group.SEAFOOD, setOf(9, 10, 11)),
        Food("사과", Group.FRUIT, setOf(9, 10, 11), listOf("햇사과", "사과")),
        Food("배", Group.FRUIT, setOf(9, 10, 11)),
        Food("단감", Group.FRUIT, setOf(10, 11)),
        Food("포도", Group.FRUIT, setOf(8, 9, 10)),
        Food("고구마", Group.VEGETABLE, setOf(9, 10, 11, 12)),
        Food("토마토", Group.VEGETABLE, setOf(6, 7, 8)),
        Food("감자", Group.VEGETABLE, setOf(6, 7, 8, 9)),
        Food("오이", Group.VEGETABLE, setOf(5, 6, 7, 8)),
        Food("양파", Group.VEGETABLE, setOf(5, 6, 7)),
        Food("마늘", Group.VEGETABLE, setOf(5, 6), listOf("깐마늘")),
        Food("파프리카", Group.VEGETABLE, setOf(7)),
        Food("버섯", Group.VEGETABLE, setOf(9, 10, 11)),
        Food("당근", Group.VEGETABLE, setOf(9, 10, 11)),
        // 지금 카탈로그에는 없지만 상품이 들어오면 자동으로 잡힌다.
        Food("방어", Group.SEAFOOD, setOf(12, 1, 2)),
        Food("대구", Group.SEAFOOD, setOf(12, 1)),
        Food("꽃게", Group.SEAFOOD, setOf(9, 10, 11)),
        Food("전복", Group.SEAFOOD, setOf(6, 7, 8)),
        Food("바지락", Group.SEAFOOD, setOf(3, 4)),
        Food("시금치", Group.VEGETABLE, setOf(12, 1, 2)),
        Food("배추", Group.VEGETABLE, setOf(11, 12)),
        Food("참외", Group.FRUIT, setOf(5, 6, 7)),
        Food("수박", Group.FRUIT, setOf(7, 8)),
        Food("복숭아", Group.FRUIT, setOf(7, 8)),
    )

    /** 수입·냉동 상품은 국내 제철과 상관없어서 뺀다("칠레 블루베리", "냉동 딸기", "제스프리"). */
    val NOT_SEASONAL = Regex("칠레|페루|필리핀|노르웨이|제스프리|냉동|커클랜드|KIRKLAND|TROPICAL", RegexOption.IGNORE_CASE)

    private val categoryOf = mapOf(Group.FRUIT to "과일", Group.VEGETABLE to "채소", Group.SEAFOOD to "수산")

    val CUE = Regex("""제철\S*|이맘때\S*|(봄|여름|가을|겨울)(철|에)?\s*(?=(음식|과일|채소|야채|해산물|수산물|생선|먹거리|별미|식재료))""")
    private val MONTH = Regex("""(?<!\d)(1[0-2]|[1-9])\s*월""")
    private val SEASONS = mapOf("봄" to setOf(3, 4, 5), "여름" to setOf(6, 7, 8), "가을" to setOf(9, 10, 11), "겨울" to setOf(12, 1, 2))

    fun currentMonth(): Int = Calendar.getInstance().get(Calendar.MONTH) + 1

    /** 요청에서 말한 달·계절. 없으면 오늘의 달. */
    data class Period(val label: String, val months: Set<Int>)

    fun periodOf(text: String, today: Int): Period {
        MONTH.find(text)?.let { m -> m.groupValues[1].toInt().let { return Period("${it}월 제철", setOf(it)) } }
        // "겨울 제철 해산물". 지금이 그 계절이면 오늘의 달이 더 정확하다.
        SEASONS.entries.firstOrNull { Regex("""(?<![가-힣])${it.key}""").containsMatchIn(text) }
            ?.let { (name, months) -> if (today !in months) return Period("$name 제철", months) }
        return Period("${today}월 제철", setOf(today))
    }

    /** 요청에 "과일·채소·해산물"이 있으면 그 묶음만. 비어 있으면 전체. */
    fun groupsOf(text: String): Set<Group> = buildSet {
        if (text.contains("과일")) add(Group.FRUIT)
        if (Regex("채소|야채").containsMatchIn(text)) add(Group.VEGETABLE)
        if (Regex("해산물|수산물|생선|해물").containsMatchIn(text)) add(Group.SEAFOOD)
    }

    fun slots(period: Period, groups: Set<Group>, excludeIds: Set<Long>): List<Slot> = foods
        .filter { f -> f.months.any { it in period.months } && (groups.isEmpty() || f.group in groups) }
        .map { f ->
            Slot(f.name, SlotOrigin.EXPANDED, setOf(categoryOf.getValue(f.group)), f.queries, weight = 5, excludeIds = excludeIds)
        }
}
