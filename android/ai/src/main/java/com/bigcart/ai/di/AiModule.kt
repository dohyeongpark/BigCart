package com.bigcart.ai.di

import android.content.Context
import androidx.room.Room
import com.bigcart.ai.data.AiDatabase
import com.bigcart.ai.data.CatalogDao
import com.bigcart.ai.engine.GmsLlmEngine
import com.bigcart.ai.harness.LlmEngine
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AiDatabaseModule {
    @Provides
    @Singleton
    fun provideAiDatabase(@ApplicationContext context: Context): AiDatabase =
        Room.databaseBuilder(context, AiDatabase::class.java, "bigcart_ai.db")
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    fun provideCatalogDao(db: AiDatabase): CatalogDao = db.catalogDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AiEngineModule {
    /**
     * 엔진 교체 지점. 2026-12-14 온디바이스 Gemma(MediaPipeLlmEngine) → SSAFY GMS GPT mini(GmsLlmEngine).
     * 온디바이스로 되돌리려면 impl 타입을 MediaPipeLlmEngine 으로 바꾼다.
     */
    @Binds
    abstract fun bindLlmEngine(impl: GmsLlmEngine): LlmEngine
}
