package com.bigcart.shopper.data.remote

import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperSplitRoomDto
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.data.repository.SplitDelivery
import com.bigcart.shopper.data.repository.SplitDeliveryItem
import com.bigcart.shopper.data.repository.SplitDeliveryRepository
import com.bigcart.shopper.data.repository.SplitDeliveryStop
import javax.inject.Inject
import javax.inject.Singleton

/** 소분 구매 배달 실제 구현. 따로 있는 API 가 아니라 쇼퍼 주문 API 응답의 splitRoom 을 방 단위로 묶는다. */
@Singleton
class RemoteSplitDeliveryRepository @Inject constructor(private val orders: ShopperRepository) : SplitDeliveryRepository {
    override suspend fun getDeliveries(): Result<List<SplitDelivery>> = orders.getMyOrders().map { list ->
        list.mapNotNull { o -> o.splitRoom?.toDelivery(o.storeName, o.deliveryDate) }
            .distinctBy { it.roomId }
            .filter { it.status == OrderStatus.PAID || it.status == OrderStatus.DELIVERING }
    }

    override suspend fun depart(roomId: Long, orderId: Long) = orders.depart(orderId).toDelivery()

    override suspend fun doorDelivered(roomId: Long, orderId: Long, photo: ByteArray) = orders.doorDelivered(orderId, photo).toDelivery()

    private fun Result<ShopperOrderDetailDto>.toDelivery(): Result<SplitDelivery> = fold(
        onSuccess = { o ->
            o.splitRoom?.let { Result.success(it.toDelivery(o.storeName, o.deliveryDate)) } ?: Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
        },
        onFailure = { Result.failure(it) },
    )

    private fun ShopperSplitRoomDto.toDelivery(storeName: String, deliveryDate: String?) = SplitDelivery(
        roomId, title, storeName, products.map { it.productName }, status,
        stops = orders.map {
            SplitDeliveryStop(
                it.orderId, it.customerName, it.address, it.items.map { i -> SplitDeliveryItem(i.productName, i.quantity) },
                it.distanceFromStoreM, delivered = it.status == OrderStatus.COMPLETED,
            )
        },
        deliveryDate = deliveryDate,
    )
}
