package com.bigcart.ai.di

import android.content.Context
import androidx.room.Room
import com.bigcart.ai.data.AiDatabase
import com.bigcart.ai.data.CatalogDao
import com.bigcart.ai.engine.LiteRtLmEngine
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
    /** 온디바이스 LiteRT-LM 엔진. 대화가 기기 밖으로 나가지 않고, 모델 파일이 없으면 하네스가 규칙 기반으로 동작한다. */
    @Binds
    abstract fun bindLlmEngine(impl: LiteRtLmEngine): LlmEngine
}