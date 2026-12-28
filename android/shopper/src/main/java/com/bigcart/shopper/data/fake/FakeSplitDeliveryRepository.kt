package com.bigcart.shopper.data.fake

import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.shopper.data.repository.SplitDelivery
import com.bigcart.shopper.data.repository.SplitDeliveryItem
import com.bigcart.shopper.data.repository.SplitDeliveryRepository
import com.bigcart.shopper.data.repository.SplitDeliveryStop
import com.bigcart.shopper.device.StoreLocations
import com.bigcart.shopper.device.distanceMeters
import com.bigcart.shopper.ui.common.neighborhood
import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/** 소분 구매 배달 가짜 데이터. 방 이름·상품은 고객 앱 가짜 방(FakeGroupBuyData)과 같고, 참여자는 가상이다. */
object FakeSplitDeliveryData {
    /** 서버가 계산해 줄 거리를 흉내 낸다. 좌표는 가상 주소의 동네 근처 값. */
    private fun stop(orderId: Long, store: String, name: String, address: String, lat: Double, lng: Double, vararg items: SplitDeliveryItem, delivered: Boolean = false): SplitDeliveryStop {
        val s = checkNotNull(StoreLocations.find(store))
        val stop = SplitDeliveryStop(orderId, name, address, items.toList(), distanceMeters(s.latitude, s.longitude, lat, lng).roundToInt())
        return if (delivered) delivered(stop) else stop
    }

    /** 서버 흉내: 배달을 마친 배송지는 주소를 동네까지만 남기고 매장 거리도 주지 않는다. */
    fun delivered(stop: SplitDeliveryStop) = stop.copy(address = neighborhood(stop.address), distanceFromStoreM = null, delivered = true)

    /** 서버 흉내: 출발하면 매장에서 가까운 배송지부터 차례를 정한다. */
    fun departed(d: SplitDelivery) = d.copy(status = OrderStatus.DELIVERING, stops = d.stops.sortedBy { it.distanceFromStoreM ?: Int.MAX_VALUE })

    private const val RAMEN = "매운라면 250 × 12"
    private const val YOGURT = "무가당 그릭요거트 400g x 6"
    private fun ramen(n: Int) = SplitDeliveryItem(RAMEN, n)
    private fun yogurt(n: Int) = SplitDeliveryItem(YOGURT, n)

    private const val DAEGU = "코스트코 대구점"
    private const val INNOVATION = "코스트코 대구혁신도시점"

    val deliveries = listOf(
        SplitDelivery(
            roomId = 1, title = "라면 한 봉지도 좋아요", storeName = DAEGU, products = listOf(RAMEN), deliveryDate = "2026-12-26",
            status = OrderStatus.PAID,
            stops = listOf(
                stop(5001, DAEGU, "정○○", "대구 북구 침산동 ○○아파트 101동", 35.8890, 128.5880, ramen(5)),
                stop(5002, DAEGU, "한○○", "대구 북구 ○○로 24, 302호", 35.9000, 128.6100, ramen(4)),
                stop(5003, DAEGU, "오○○", "대구 중구 동인동 ○○오피스텔 805호", 35.8690, 128.6060, ramen(3)),
            ),
        ),
        SplitDelivery(
            roomId = 2, title = "그릭요거트 같이 나눠요", storeName = INNOVATION, products = listOf(YOGURT), deliveryDate = "2026-12-26",
            status = OrderStatus.DELIVERING,
            stops = listOf(
                stop(5005, INNOVATION, "최○○", "대구 동구 신서동 ○○빌라 2층", 35.8720, 128.7250, yogurt(2), delivered = true),
                stop(5004, INNOVATION, "윤○○", "대구 동구 ○○로 5, 3층", 35.8850, 128.6900, yogurt(4)),
            ),
        ),
    )

    /** 상품이 두 개인 방(미리보기·테스트용). */
    val duo = SplitDelivery(
        roomId = 3, title = "라면이랑 요거트 나눠요", storeName = DAEGU, products = listOf(RAMEN, YOGURT), deliveryDate = "2026-12-26",
        status = OrderStatus.PAID,
        stops = listOf(
            stop(5006, DAEGU, "정○○", "대구 북구 침산동 ○○아파트 101동", 35.8890, 128.5880, ramen(12), yogurt(2)),
            stop(5007, DAEGU, "한○○", "대구 북구 ○○로 24, 302호", 35.9000, 128.6100, yogurt(4)),
        ),
    )
}

/** 서버 없이 화면을 볼 때 쓴다(ShopperRepositoryModule 의 @Binds 를 이것으로 바꾼다). */
@Singleton
class FakeSplitDeliveryRepository @Inject constructor() : SplitDeliveryRepository {
    /** 앱을 끄면 처음 상태로 돌아간다. */
    private val rooms = FakeSplitDeliveryData.deliveries.associateBy { it.roomId }.toMutableMap()

    override suspend fun getDeliveries(): Result<List<SplitDelivery>> {
        delay(300)
        return Result.success(rooms.values.filter { it.status != OrderStatus.COMPLETED })
    }

    override suspend fun depart(roomId: Long, orderId: Long) = update(roomId, OrderStatus.PAID, FakeSplitDeliveryData::departed)

    override suspend fun doorDelivered(roomId: Long, orderId: Long, photo: ByteArray) = update(roomId, OrderStatus.DELIVERING) { d ->
        val stops = d.stops.map { if (it.orderId == orderId) FakeSplitDeliveryData.delivered(it) else it }
        d.copy(stops = stops, status = if (stops.all { it.delivered }) OrderStatus.COMPLETED else d.status)
    }

    private suspend fun update(roomId: Long, allowed: OrderStatus, change: (SplitDelivery) -> SplitDelivery): Result<SplitDelivery> {
        delay(300)
        val d = rooms[roomId] ?: return Result.failure(ApiException(ApiErrorCode.NOT_FOUND))
        if (d.status != allowed) return Result.failure(ApiException(ApiErrorCode.INVALID_STATUS))
        return Result.success(change(d).also { rooms[roomId] = it })
    }
}
