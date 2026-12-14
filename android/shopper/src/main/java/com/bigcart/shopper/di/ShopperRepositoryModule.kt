package com.bigcart.shopper.di

import com.bigcart.shopper.data.fake.FakeShopperRepository
import com.bigcart.shopper.data.repository.ShopperRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * 가짜 ↔ 실제 교체 지점. 서버 쇼퍼 API 가 열리면 아래를
 *   fun bindShopper(impl: RemoteShopperRepository): ShopperRepository
 * 로 바꾸고 import 를 com.bigcart.shopper.data.remote.RemoteShopperRepository 로 바꾼다.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class ShopperRepositoryModule {
    @Binds @Singleton abstract fun bindShopper(impl: FakeShopperRepository): ShopperRepository
}
