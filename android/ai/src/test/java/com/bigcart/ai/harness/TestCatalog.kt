package com.bigcart.ai.harness

/** 테스트 고정 카탈로그. */
object TestCatalog {
    val items = listOf(
        CatalogItem(1, "커클랜드 생수 500ml x 40", "음료", 9_990, popularity = 95, keywords = listOf("물", "생수")),
        CatalogItem(2, "한우 등심 1kg", "정육", 89_000, popularity = 70, keywords = listOf("고기", "소고기", "캠핑")),
        CatalogItem(3, "미국산 삼겹살 2kg", "정육", 32_900, popularity = 90, keywords = listOf("고기", "돼지고기", "캠핑", "바베큐")),
        CatalogItem(4, "로티세리 치킨", "델리", 7_990, popularity = 99, keywords = listOf("치킨", "파티")),
        CatalogItem(5, "바나나 2.5kg", "과일", 5_990, popularity = 85, keywords = listOf("과일", "아침")),
        CatalogItem(6, "계란 30구", "신선", 8_490, popularity = 88, keywords = listOf("계란", "아침")),
        CatalogItem(7, "신라면 30봉", "가공", 24_900, popularity = 80, keywords = listOf("라면", "간식", "야식")),
        CatalogItem(8, "키친타올 12롤", "생활", 18_990, popularity = 60, keywords = listOf("생필품", "휴지")),
        CatalogItem(9, "숯 3kg", "캠핑", 12_900, popularity = 40, keywords = listOf("캠핑", "바베큐")),
        CatalogItem(10, "우유 2.3L x 2", "신선", 7_480, popularity = 75, keywords = listOf("우유", "아침")),
    )
    val byId = items.associateBy { it.id }
}
