package com.bigcart.shopper.di

import com.bigcart.shopper.data.fake.FakeSplitDeliveryRepository
import com.bigcart.shopper.data.remote.RemoteShopperRepository
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.data.repository.SplitDeliveryRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * 가짜 ↔ 실제 교체 지점. 2026-12-17 부터 실서버에 연결한다. 서버 없이 화면만 볼 때는 아래를
 *   fun bindShopper(impl: FakeShopperRepository): ShopperRepository
 * 로 바꾸고 import 를 com.bigcart.shopper.data.fake.FakeShopperRepository 로 바꾼다.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class ShopperRepositoryModule {
    @Binds @Singleton abstract fun bindShopper(impl: RemoteShopperRepository): ShopperRepository

    /** 배달 탭 소분 구매: 서버 API 가 없어 가짜 데이터. TODO(B-서버): RemoteSplitDeliveryRepository 로 교체. */
    @Binds @Singleton abstract fun bindSplitDelivery(impl: FakeSplitDeliveryRepository): SplitDeliveryRepository
}
