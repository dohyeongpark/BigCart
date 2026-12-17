package com.bigcart.customer.data.location

import android.content.Context
import android.location.Geocoder
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/** 위도·경도. 서버 주문·견적 요청의 latitude·longitude 로 그대로 보낸다. */
data class LatLng(val latitude: Double, val longitude: Double)

/**
 * 고객이 입력한 배송 주소 → 좌표. 서버(POST /api/orders, /api/orders/quote)는 좌표로 매장 20km 판정을 하므로
 * 주문에는 좌표가 꼭 필요하다(없으면 400 INVALID_INPUT). 찾지 못하면 null.
 */
fun interface AddressLocator {
    suspend fun locate(address: String): LatLng?
}

/**
 * 기기 Geocoder(Google 위치 서비스)로 주소를 좌표로 바꾼다. 네트워크가 필요하다.
 * TODO: 주소 검색 화면(도로명 주소 API)이 생기면 거기서 고른 좌표를 쓴다.
 */
@Singleton
class GeocoderAddressLocator @Inject constructor(
    @ApplicationContext private val context: Context,
) : AddressLocator {
    override suspend fun locate(address: String): LatLng? {
        val query = address.trim()
        if (query.isEmpty() || !Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, Locale.KOREA)
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocationName(query, 1, object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<android.location.Address>) {
                            cont.resume(addresses.firstOrNull()?.let { LatLng(it.latitude, it.longitude) })
                        }

                        override fun onError(errorMessage: String?) = cont.resume(null)
                    })
                }
            } else {
                withContext(Dispatchers.IO) {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocationName(query, 1)?.firstOrNull()?.let { LatLng(it.latitude, it.longitude) }
                }
            }
        }.getOrNull()
    }
}
