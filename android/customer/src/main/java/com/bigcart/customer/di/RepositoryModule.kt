package com.bigcart.customer.di

import com.bigcart.customer.data.fake.FakeAuthRepository
import com.bigcart.customer.data.fake.FakeMemberRepository
import com.bigcart.customer.data.fake.FakeOrderRepository
import com.bigcart.customer.data.fake.FakeProductRepository
import com.bigcart.customer.data.repository.AuthRepository
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.data.repository.OrderRepository
import com.bigcart.customer.data.repository.ProductRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * 가짜 ↔ 실제 교체 지점. 서버 API 가 열리면 Fake* 를 Remote* 로 바꾸기만 하면 된다.
 *   예) fun bindAuth(impl: RemoteAuthRepository): AuthRepository
 * (import 도 com.bigcart.customer.data.remote.* 로 바꾼다.)
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds @Singleton abstract fun bindAuth(impl: FakeAuthRepository): AuthRepository
    @Binds @Singleton abstract fun bindProduct(impl: FakeProductRepository): ProductRepository
    @Binds @Singleton abstract fun bindOrder(impl: FakeOrderRepository): OrderRepository
    @Binds @Singleton abstract fun bindMember(impl: FakeMemberRepository): MemberRepository
}
