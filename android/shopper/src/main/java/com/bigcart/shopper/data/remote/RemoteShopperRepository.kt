package com.bigcart.shopper.data.remote

import com.bigcart.core.network.api.MemberApi
import com.bigcart.core.network.api.ShopperApi
import com.bigcart.core.network.apiCall
import com.bigcart.core.network.dto.ArriveRequest
import com.bigcart.core.network.dto.ReceiptSummaryRequest
import com.bigcart.core.network.dto.SettlementPeriod
import com.bigcart.shopper.data.repository.ShopperRepository
import okhttp3.MediaType.Companion.toMediaType
import com.bigcart.core.util.profileImagePart
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject

/**
 * 실제 서버 구현(서버 ShopperOrderController, SCRUM-50·SCRUM-36). 배포 서버 주소가 정해지면
 * local.properties 의 bigcart.baseUrl 을 넣고 ShopperRepositoryModule 바인딩을 여기로 바꾼다.
 */
class RemoteShopperRepository @Inject constructor(
    private val api: ShopperApi,
    private val memberApi: MemberApi,
) : ShopperRepository {
    override suspend fun getAvailableOrders() = apiCall { api.getAvailableOrders() }
    override suspend fun getMyOrders() = apiCall { api.getMyOrders() }
    override suspend fun getOrder(orderId: Long) = apiCall { api.getOrder(orderId) }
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

    override suspend fun depart(orderId: Long) = apiCall { api.depart(orderId) }
    override suspend fun doorDelivered(orderId: Long, photo: ByteArray) =
        apiCall { api.doorDelivered(orderId, jpegPart("photo", "door.jpg", photo)) }

    private fun jpegPart(name: String, fileName: String, bytes: ByteArray) =
        MultipartBody.Part.createFormData(name, fileName, bytes.toRequestBody("image/jpeg".toMediaType()))
}
