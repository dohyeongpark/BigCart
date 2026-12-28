package com.bigcart.shopper.data.remote

import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.api.MemberApi
import com.bigcart.core.network.api.ShopperApi
import com.bigcart.core.network.apiCall
import com.bigcart.core.network.dto.ArriveRequest
import com.bigcart.core.network.dto.ReceiptSummaryRequest
import com.bigcart.core.network.dto.SettlementPeriod
import com.bigcart.core.network.dto.ShopperLocationRequest
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.shopper.data.repository.SHOPPER_ORDER_PAGE_SIZE
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.device.DeliveryLocationStarter
import okhttp3.MediaType.Companion.toMediaType
import com.bigcart.core.util.profileImagePart
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject

/**
 * 실제 서버 구현(서버 ShopperOrderController, SCRUM-50·SCRUM-36). 배포 서버 주소가 정해지면
 * local.properties 의 bigcart.baseUrl 을 넣고 ShopperRepositoryModule 바인딩을 여기로 바꾼다.
 *
 * 서버가 준 주문이 배송 중(DELIVERING)이면 위치 보내기를 켠다([locationStarter]). 출발 버튼이 여러 화면에 있고
 * 앱을 다시 켰을 때도 이어서 보내야 해서, 화면마다 넣지 않고 주문을 읽는 이곳 한 군데에 둔다. 끄는 것은 서버 응답으로 한다.
 */
class RemoteShopperRepository @Inject constructor(
    private val api: ShopperApi,
    private val memberApi: MemberApi,
    private val locationStarter: DeliveryLocationStarter,
) : ShopperRepository {
    override suspend fun getAvailableOrders() = apiCall { api.getAvailableOrders(size = SHOPPER_ORDER_PAGE_SIZE) }
    override suspend fun getAvailableOrdersAfter(afterId: Long) =
        apiCall { api.getAvailableOrders(size = SHOPPER_ORDER_PAGE_SIZE, afterId = afterId) }
    override suspend fun getMyOrders() = apiCall { api.getMyOrders(size = SHOPPER_ORDER_PAGE_SIZE) }
        .onSuccess { orders -> if (orders.any { it.status == OrderStatus.DELIVERING }) locationStarter.start() }
    override suspend fun getMyOrdersBefore(beforeId: Long) =
        apiCall { api.getMyOrders(size = SHOPPER_ORDER_PAGE_SIZE, beforeId = beforeId) }
    override suspend fun getOrder(orderId: Long) = apiCall { api.getOrder(orderId) }.alsoSendLocationWhileDelivering()
    override suspend fun getSettlement(period: SettlementPeriod) = apiCall { api.getSettlement(period) }
    override suspend fun getProfile() = apiCall { memberApi.getMe() }
    override suspend fun updateProfileImage(jpeg: ByteArray) = apiCall { memberApi.updateProfileImage(profileImagePart(jpeg)) }
    override suspend fun getNotifications() = apiCall { memberApi.getNotifications() }

    override suspend fun accept(orderId: Long) = apiCall { api.accept(orderId) }
    override suspend fun arrive(orderId: Long, latitude: Double?, longitude: Double?) =
        apiCall { api.arrive(orderId, ArriveRequest(latitude, longitude)) }
    override suspend fun pick(orderId: Long, orderItemId: Long) = apiCall { api.pick(orderId, orderItemId) }
    override suspend fun soldOut(orderId: Long, orderItemId: Long) = apiCall { api.soldOut(orderId, orderItemId) }

    override suspend fun saveReceiptSummary(orderId: Long, summary: ReceiptSummaryRequest) =
        apiCall { api.saveReceiptSummary(orderId, summary) }
    override suspend fun pay(orderId: Long) = apiCall { api.pay(orderId) }

    override suspend fun getMembershipStatus() = apiCall { api.getMembershipStatus() }
    override suspend fun submitMembership(photo: ByteArray) = apiCall {
        api.submitMembership(jpegPart("image", "membership.jpg", photo))
    }

    override suspend fun depart(orderId: Long) = apiCall { api.depart(orderId) }.alsoSendLocationWhileDelivering()
    override suspend fun doorDelivered(orderId: Long, photo: ByteArray) =
        apiCall { api.doorDelivered(orderId, jpegPart("photo", "door.jpg", photo)) }

    override suspend fun reportLocation(latitude: Double?, longitude: Double?) =
        apiCall { api.reportLocation(ShopperLocationRequest(latitude, longitude)).delivering }

    private fun Result<ShopperOrderDetailDto>.alsoSendLocationWhileDelivering() =
        onSuccess { if (it.status == OrderStatus.DELIVERING) locationStarter.start() }

    private fun jpegPart(name: String, fileName: String, bytes: ByteArray) =
        MultipartBody.Part.createFormData(name, fileName, bytes.toRequestBody("image/jpeg".toMediaType()))
}
