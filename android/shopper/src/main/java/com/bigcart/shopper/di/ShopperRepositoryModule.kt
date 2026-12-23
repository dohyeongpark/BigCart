package com.bigcart.shopper.di

import com.bigcart.shopper.data.remote.RemoteShopperRepository
import com.bigcart.shopper.data.remote.RemoteSplitDeliveryRepository
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.data.repository.SplitDeliveryRepository
import com.bigcart.shopper.device.DeliveryLocationStarter
import com.bigcart.shopper.device.ServiceDeliveryLocationStarter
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

    @Binds @Singleton abstract fun bindSplitDelivery(impl: RemoteSplitDeliveryRepository): SplitDeliveryRepository

    /** 배송 중 위치 보내기를 켜는 곳. 실제 저장소(RemoteShopperRepository)만 쓴다. */
    @Binds abstract fun bindDeliveryLocationStarter(impl: ServiceDeliveryLocationStarter): DeliveryLocationStarter
}
