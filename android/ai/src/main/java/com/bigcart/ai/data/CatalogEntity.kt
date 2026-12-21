package com.bigcart.ai.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.bigcart.ai.harness.CatalogItem

/** Room catalog_cache. 서버 GET /api/catalog 응답을 그대로 캐시한다. */
@Entity(tableName = "catalog_cache")
data class CatalogEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val category: String,
    val price: Int,
    val popularity: Int,
    /** 쉼표로 이어 붙인 키워드. */
    val keywords: String,
    /** 포장 용량(예: "30구"). 후보표에 넣어 수량 판단에 쓴다. */
    val unitDesc: String = "",
) {
    fun toItem() = CatalogItem(id, name, category, price, popularity, keywords.split(',').filter { it.isNotBlank() }, unitDesc)
}

@Entity(tableName = "catalog_meta")
data class CatalogMetaEntity(
    @PrimaryKey val key: String = "catalog",
    val version: Long,
    val syncedAt: Long,
)
