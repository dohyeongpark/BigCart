package com.bigcart.ai.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [CatalogEntity::class, CatalogMetaEntity::class], version = 1, exportSchema = false)
abstract class AiDatabase : RoomDatabase() {
    abstract fun catalogDao(): CatalogDao
}
