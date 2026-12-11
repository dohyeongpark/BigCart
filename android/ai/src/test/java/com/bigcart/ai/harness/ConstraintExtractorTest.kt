package com.bigcart.ai.harness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConstraintExtractorTest {

    // ---- 예산 ----
    @Test fun `만원 단위`() = assertEquals(50_000, ConstraintExtractor.extractBudget("5만원으로 장 봐줘"))
    @Test fun `만 원 띄어쓰기`() = assertEquals(150_000, ConstraintExtractor.extractBudget("예산 15만 원"))
    @Test fun `소수점 만원`() = assertEquals(15_000, ConstraintExtractor.extractBudget("1.5만원 이하"))
    @Test fun `만 천 조합`() = assertEquals(35_000, ConstraintExtractor.extractBudget("3만5천원 안쪽"))
    @Test fun `천원 단위`() = assertEquals(8_000, ConstraintExtractor.extractBudget("8천원짜리 간식"))
    @Test fun `콤마 원`() = assertEquals(120_000, ConstraintExtractor.extractBudget("120,000원 내로"))
    @Test fun `숫자 원`() = assertEquals(30000, ConstraintExtractor.extractBudget("30000원"))
    @Test fun `한자어 만원`() = assertEquals(100_000, ConstraintExtractor.extractBudget("십만원으로"))
    @Test fun `한자어 이십오만원`() = assertEquals(250_000, ConstraintExtractor.extractBudget("이십오만원"))
    @Test fun `예산 없음`() = assertNull(ConstraintExtractor.extractBudget("캠핑 고기 추천"))

    // ---- 기간 ----
    @Test fun `일주일`() = assertEquals(7, ConstraintExtractor.extractDays("일주일 치 장보기"))
    @Test fun `박 일`() = assertEquals(3, ConstraintExtractor.extractDays("2박3일 캠핑"))
    @Test fun `주 단위`() = assertEquals(14, ConstraintExtractor.extractDays("2주 동안 먹을 것"))
    @Test fun `일 단위`() = assertEquals(5, ConstraintExtractor.extractDays("5일치 반찬"))
    @Test fun `한 달`() = assertEquals(30, ConstraintExtractor.extractDays("한 달 생필품"))
    @Test fun `기간 없음`() = assertNull(ConstraintExtractor.extractDays("삼겹살 추천"))

    // ---- 인원 ----
    @Test fun `숫자 명`() = assertEquals(4, ConstraintExtractor.extractPeople("4명이 먹을"))
    @Test fun `숫자 인`() = assertEquals(3, ConstraintExtractor.extractPeople("3인 가족"))
    @Test fun `고유어 명`() = assertEquals(2, ConstraintExtractor.extractPeople("두 명이서"))
    @Test fun `혼자`() = assertEquals(1, ConstraintExtractor.extractPeople("혼자 사는데"))
    @Test fun `부부`() = assertEquals(2, ConstraintExtractor.extractPeople("신혼 부부 장보기"))
    @Test fun `인원 없음`() = assertNull(ConstraintExtractor.extractPeople("과일 추천"))

    @Test fun `한 문장에서 세 가지 모두`() {
        val c = ConstraintExtractor.extract("4인 가족 일주일 장보기 15만원")
        assertEquals(Constraints(budget = 150_000, days = 7, people = 4), c)
    }

    @Test fun `후속 요청은 새로 말한 값만 덮어쓴다`() {
        val first = Constraints(budget = 100_000, days = 7, people = 4)
        val merged = first.mergedWith(Constraints(budget = 50_000))
        assertEquals(Constraints(budget = 50_000, days = 7, people = 4), merged)
    }
}
