package com.bigcart.shopper.di

import com.bigcart.shopper.device.MlKitReceiptReader
import com.bigcart.shopper.receipt.ReceiptReader
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** A03 기기 OCR. 가짜·실제 서버와 상관없이 항상 ML Kit 을 쓴다(서버는 대조하지 않음). */
@Module
@InstallIn(SingletonComponent::class)
abstract class ReceiptReaderModule {
    @Binds abstract fun bindReceiptReader(impl: MlKitReceiptReader): ReceiptReader
}
