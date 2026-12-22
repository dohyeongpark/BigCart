package com.bigcart.customer.di

import com.bigcart.customer.data.fake.FakeGroupBuyRepository
import com.bigcart.customer.data.groupbuy.GroupBuyRepository
import com.bigcart.customer.data.location.AddressLocator
import com.bigcart.customer.data.location.GeocoderAddressLocator
import com.bigcart.customer.data.remote.RemoteAddressRepository
import com.bigcart.customer.data.remote.RemoteAuthRepository
import com.bigcart.customer.data.remote.RemoteMemberRepository
import com.bigcart.customer.data.remote.RemoteOrderRepository
import com.bigcart.customer.data.remote.RemoteProductRepository
import com.bigcart.customer.data.remote.RemoteReviewRepository
import com.bigcart.customer.data.remote.RemoteServerCartRepository
import com.bigcart.customer.data.repository.AddressRepository
import com.bigcart.customer.data.repository.AuthRepository
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.data.repository.ReviewRepository
import com.bigcart.customer.data.repository.ServerCartRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * 가짜 ↔ 실제 교체 지점. 2026-12-17 부터 실서버(Remote*)에 연결한다. 서버 없이 화면만 볼 때는 Fake* 로 바꾼다.
 *   예) fun bindAuth(impl: FakeAuthRepository): AuthRepository
 * (import 도 com.bigcart.customer.data.fake 아래 클래스로 바꾼다.)
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds @Singleton abstract fun bindAuth(impl: RemoteAuthRepository): AuthRepository
    @Binds @Singleton abstract fun bindProduct(impl: RemoteProductRepository): ProductRepository
    @Binds @Singleton abstract fun bindServerCart(impl: RemoteServerCartRepository): ServerCartRepository
    @Binds @Singleton abstract fun bindAddress(impl: RemoteAddressRepository): AddressRepository
    @Binds @Singleton abstract fun bindOrder(impl: RemoteOrderRepository): OrderRepository
    @Binds @Singleton abstract fun bindReview(impl: RemoteReviewRepository): ReviewRepository
    @Binds @Singleton abstract fun bindMember(impl: RemoteMemberRepository): MemberRepository
    /** 소분 구매: 매장·상품은 상품 API, 방·주문은 서버 API 가 없어 메모리. TODO(B-서버): RemoteGroupBuyRepository 로 교체. */
    @Binds @Singleton abstract fun bindGroupBuy(impl: FakeGroupBuyRepository): GroupBuyRepository
    /** 배송 주소 → 좌표(기기 Geocoder). 가짜·실제 서버 모두 같은 것을 쓴다. */
    @Binds @Singleton abstract fun bindAddressLocator(impl: GeocoderAddressLocator): AddressLocator
}
