package com.bigcart.shopper.data.remote

import com.bigcart.core.network.api.MemberApi
import com.bigcart.core.network.api.ShopperApi
import com.bigcart.core.network.apiCall
import com.bigcart.core.network.dto.ArriveRequest
import com.bigcart.core.network.dto.PickupVerifyRequest
import com.bigcart.core.network.dto.ReceiptAmountRequest
import com.bigcart.shopper.data.repository.ShopperRepository
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject

/**
 * 실제 서버 구현. 서버 쇼퍼 API 가 열리면 ShopperRepositoryModule 바인딩을 여기로 바꾼다.
 * TODO(B-서버): 아래 동작 API 들이 서버에 아직 없다. 경로·필드는 ShopperApi 의 추정값(TODO(명세 9장)).
 */
class RemoteShopperRepository @Inject constructor(
    private val api: ShopperApi,
    private val memberApi: MemberApi,
) : ShopperRepository {
    override suspend fun getAvailableOrders() = apiCall { api.getAvailableOrders() }
    override suspend fun getMyOrders() = apiCall { api.getMyOrders() }
    override suspend fun getOrder(orderId: Long) = apiCall { api.getOrder(orderId) }
    override suspend fun getProfile() = apiCall { memberApi.getMe() }

    override suspend fun accept(orderId: Long) = apiCall { api.accept(orderId) }
    override suspend fun arrive(orderId: Long, latitude: Double?, longitude: Double?) =
        apiCall { api.arrive(orderId, ArriveRequest(latitude, longitude)) }
    override suspend fun pick(orderId: Long, orderItemId: Long) = apiCall { api.pick(orderId, orderItemId) }
    override suspend fun soldOut(orderId: Long, orderItemId: Long) = apiCall { api.soldOut(orderId, orderItemId) }

    override suspend fun recognizeReceipt(orderId: Long, images: List<ByteArray>) = apiCall {
        api.recognizeReceipt(orderId, images.mapIndexed { i, bytes -> jpegPart("images", "receipt_${i + 1}.jpg", bytes) })
    }
    override suspend fun correctReceiptAmount(orderId: Long, orderItemId: Long, amount: Int) =
        apiCall { api.correctReceiptAmount(orderId, ReceiptAmountRequest(orderItemId, amount)) }
    override suspend fun pay(orderId: Long) = apiCall { api.pay(orderId) }

    override suspend fun depart(orderId: Long) = apiCall { api.depart(orderId) }
    override suspend fun doorDelivered(orderId: Long, photo: ByteArray) =
        apiCall { api.doorDelivered(orderId, jpegPart("photo", "door.jpg", photo)) }
    override suspend fun verifyPickup(orderId: Long, tagUid: String) = apiCall { api.verifyPickup(orderId, PickupVerifyRequest(tagUid)) }

    private fun jpegPart(name: String, fileName: String, bytes: ByteArray) =
        MultipartBody.Part.createFormData(name, fileName, bytes.toRequestBody("image/jpeg".toMediaType()))
}
