package com.bigcart.ai.data

/**
 * 서버가 아직 없을 때 화면을 확인하기 위한 시드 데이터. 캐시가 비어 있을 때만 넣는다.
 * TODO: 서버 /api/catalog 가 준비되면 호출부(AiShoppingViewModel)에서 제거.
 */
object FakeCatalogSeeder {
    val items = listOf(
        CatalogEntity(1, "플레인 베이글 12입", "베이커리", 8_990, 1_204, "베이글,빵,아침"),
        CatalogEntity(2, "무항생제 특란 30구", "유제품", 9_490, 2_310, "계란,달걀,아침"),
        CatalogEntity(3, "그릭요거트 1kg", "유제품", 7_980, 980, "요거트,아침,간식"),
        CatalogEntity(4, "우유 2.3L × 2", "유제품", 7_980, 1_540, "우유"),
        CatalogEntity(5, "노르웨이 생연어 필렛 1kg", "정육·수산", 32_900, 860, "연어,생선"),
        CatalogEntity(6, "아보카도 6입", "채소·과일", 9_990, 740, "아보카도,과일"),
        CatalogEntity(7, "미국산 삼겹살 2kg", "정육·수산", 32_900, 1_120, "고기,돼지고기,캠핑,바베큐"),
        CatalogEntity(8, "버터 크루아상 12입", "베이커리", 11_990, 690, "빵,크루아상"),
        CatalogEntity(9, "바나나 2.5kg", "채소·과일", 5_990, 1_310, "바나나,과일"),
        CatalogEntity(10, "냉동 브로콜리 2.27kg", "채소·과일", 10_490, 420, "브로콜리,채소"),
        CatalogEntity(11, "키친타올 12롤", "생활용품", 18_990, 880, "생필품,휴지"),
        CatalogEntity(12, "3겹 화장지 30롤", "생활용품", 21_990, 1_050, "생필품,휴지"),
    )

    suspend fun seedIfEmpty(dao: CatalogDao) {
        if (dao.getAll().isEmpty()) dao.replaceAll(items, CatalogMetaEntity(version = 0, syncedAt = 0))
    }
}
