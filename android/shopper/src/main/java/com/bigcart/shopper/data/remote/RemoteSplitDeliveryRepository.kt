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

/** 소분 배달 실제 서버 구현. 따로 있는 API 가 아니라 쇼퍼 주문 API 의 splitRoom 을 방별로 보여 준다. */
class RemoteSplitDeliveryRepository @Inject constructor(private val orders: ShopperRepository) : SplitDeliveryRepository {
    /** [ShopperRepository.getMyOrders] 는 방 하나에 주문 하나만 준다. */
    override suspend fun getDeliveries(): Result<List<SplitDelivery>> = orders.getMyOrders().map { list ->
        list.filter { it.status == OrderStatus.PAID || it.status == OrderStatus.DELIVERING }
            .mapNotNull { o -> o.splitRoom?.toDelivery(o.storeName) }
    }

    /** 방의 아무 주문으로 출발하면 서버가 방 전체를 출발시킨다. */
    override suspend fun depart(roomId: Long): Result<SplitDelivery> {
        val order = orders.getMyOrders().getOrElse { return Result.failure(it) }.firstOrNull { it.splitRoom?.roomId == roomId }
            ?: return Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
        return orders.depart(order.id).toDelivery()
    }

    override suspend fun doorDelivered(roomId: Long, orderId: Long, photo: ByteArray) = orders.doorDelivered(orderId, photo).toDelivery()

    private fun Result<ShopperOrderDetailDto>.toDelivery(): Result<SplitDelivery> = mapCatching { o ->
        o.splitRoom?.toDelivery(o.storeName) ?: throw ApiException(ApiErrorCode.NOT_FOUND)
    }
}

private fun ShopperSplitRoomDto.toDelivery(storeName: String) = SplitDelivery(
    roomId, title, storeName, products.map { it.productName }, status,
    stops = orders.map {
        SplitDeliveryStop(it.orderId, it.customerName, it.address, it.items.map { i -> SplitDeliveryItem(i.productName, i.quantity) }, it.distanceFromStoreM, delivered = it.status == OrderStatus.COMPLETED)
    },
)
