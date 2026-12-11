package com.bigcart.ai.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

@Dao
interface CatalogDao {
    @Query("SELECT * FROM catalog_cache")
    suspend fun getAll(): List<CatalogEntity>

    @Query("SELECT version FROM catalog_meta WHERE `key` = 'catalog'")
    suspend fun currentVersion(): Long?

    @Query("DELETE FROM catalog_cache")
    suspend fun clear()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<CatalogEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMeta(meta: CatalogMetaEntity)

    /** 전체 교체. 중간에 실패하면 이전 캐시가 남는다. */
    @Transaction
    suspend fun replaceAll(items: List<CatalogEntity>, meta: CatalogMetaEntity) {
        clear()
        insertAll(items)
        upsertMeta(meta)
    }
}
