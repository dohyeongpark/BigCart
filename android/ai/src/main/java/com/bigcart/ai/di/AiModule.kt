package com.bigcart.ai.di

import android.content.Context
import androidx.room.Room
import com.bigcart.ai.data.AiDatabase
import com.bigcart.ai.data.CatalogDao
import com.bigcart.ai.BuildConfig
import com.bigcart.ai.engine.GmsLlmEngine
import com.bigcart.ai.engine.LiteRtLmEngine
import com.bigcart.ai.harness.LlmEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Provider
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
object AiEngineModule {
    /**
     * 엔진 교체 지점. local.properties 의 bigcart.aiEngine 으로 고른다.
     * - ondevice(기본): LiteRT-LM 온디바이스 모델(LiteRtLmEngine). 대화가 기기 밖으로 나가지 않는다.
     * - gms: SSAFY GMS(GmsLlmEngine). 비교·대체용으로 남겨 둔다.
     * 어느 쪽이든 모델을 못 쓰면 하네스가 규칙 기반으로 동작한다.
     */
    @Provides
    @Singleton
    fun provideLlmEngine(onDevice: Provider<LiteRtLmEngine>, gms: Provider<GmsLlmEngine>): LlmEngine =
        if (BuildConfig.AI_ENGINE == "gms") gms.get() else onDevice.get()
}