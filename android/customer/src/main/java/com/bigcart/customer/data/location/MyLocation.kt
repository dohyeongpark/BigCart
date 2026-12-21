package com.bigcart.customer.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import androidx.lifecycle.compose.LifecycleResumeEffect

/** 기기 안에서 거리 표시에만 쓰는 내 위치. 서버로 보내지 않는다. */
sealed interface MyLocation {
    data object NoPermission : MyLocation
    /** 기기 설정에서 위치가 꺼져 있다. */
    data object TurnedOff : MyLocation
    data object Finding : MyLocation
    data class Found(val at: LatLng) : MyLocation
}

private fun Context.hasLocationPermission(): Boolean =
    listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        .any { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }

/**
 * 화면이 앞에 있는 동안만 위치를 받는다(5초·10m 간격). 설정에서 권한이나 위치를 켜고 돌아오면 다시 확인한다.
 * 권한 창에서 허용한 직후 다시 시작하려면 [restartKey] 를 바꾼다.
 */
@SuppressLint("MissingPermission")
@Composable
fun rememberMyLocation(restartKey: Any? = null): MyLocation {
    val context = LocalContext.current
    var location by remember { mutableStateOf<MyLocation>(MyLocation.Finding) }
    LifecycleResumeEffect(restartKey) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val listener = LocationListenerCompat { location = MyLocation.Found(LatLng(it.latitude, it.longitude)) }
        val providers = if (lm == null) emptyList() else {
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        }
        when {
            !context.hasLocationPermission() -> location = MyLocation.NoPermission
            lm == null || providers.isEmpty() -> location = MyLocation.TurnedOff
            else -> {
                // 새 위치가 오기 전에는 기기가 마지막으로 알던 위치 중 가장 최근 것을 먼저 쓴다.
                val last = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
                if (last != null) {
                    location = MyLocation.Found(LatLng(last.latitude, last.longitude))
                } else if (location !is MyLocation.Found) {
                    location = MyLocation.Finding
                }
                val request = LocationRequestCompat.Builder(5_000L).setMinUpdateDistanceMeters(10f)
                    .setQuality(LocationRequestCompat.QUALITY_BALANCED_POWER_ACCURACY).build()
                providers.forEach {
                    runCatching { LocationManagerCompat.requestLocationUpdates(lm, it, request, ContextCompat.getMainExecutor(context), listener) }
                }
            }
        }
        onPauseOrDispose { if (lm != null) runCatching { LocationManagerCompat.removeUpdates(lm, listener) } }
    }
    return location
}
