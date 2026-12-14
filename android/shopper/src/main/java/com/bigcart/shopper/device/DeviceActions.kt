package com.bigcart.shopper.device

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.location.LocationManagerCompat
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume

/*
 * 쇼퍼 앱의 기기 기능(전화·위치·사진). 화면은 결과(바이트·좌표)만 받아 ViewModel 로 넘긴다.
 * 위치·사진의 판단(매장 반경, 영수증 인식)은 전부 서버가 한다.
 */

/** 서버로 보낼 사진의 긴 변 최대 픽셀. 영수증 글자가 읽히는 선에서 용량을 줄인다. TODO(B-서버): 서버 업로드 한도와 맞춘다. */
const val UPLOAD_MAX_SIDE = 1600

/** 전화 앱의 다이얼 화면을 연다(통화 권한 불필요, 쇼퍼가 직접 누른다). */
fun dial(context: Context, phone: String?) {
    if (phone.isNullOrBlank()) {
        Toast.makeText(context, "고객 연락처가 없어요.", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${phone.filter { it.isDigit() || it == '+' }}")))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "전화 앱을 열 수 없어요.", Toast.LENGTH_SHORT).show()
    }
}

fun Context.hasPermission(permission: String) =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/**
 * 현재 위치(최대 [timeoutMs] 대기). 권한이 없거나 못 얻으면 null — 그때도 서버에 보내고 판단은 서버가 한다.
 */
@SuppressLint("MissingPermission")
suspend fun currentLocation(context: Context, timeoutMs: Long = 5_000): Location? {
    val granted = context.hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) ||
        context.hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
    if (!granted) return null
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
    val fresh = providers.firstOrNull()?.let { provider ->
        withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<Location?> { cont ->
                val signal = android.os.CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                LocationManagerCompat.getCurrentLocation(lm, provider, signal, ContextCompat.getMainExecutor(context)) { cont.resume(it) }
            }
        }
    }
    return fresh ?: (providers + LocationManager.PASSIVE_PROVIDER)
        .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
        .maxByOrNull { it.time }
}

/** 갤러리·카메라 사진을 서버 전송용 JPEG 로 줄인다(회전 보정 포함). */
suspend fun readJpeg(context: Context, uri: Uri, maxSide: Int = UPLOAD_MAX_SIDE): ByteArray? = withContext(Dispatchers.IO) {
    runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSide) }
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return@runCatching null
        val rotation = resolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
        bitmap.toUploadJpeg(rotation, maxSide)
    }.getOrNull()
}

/** [rotation] 만큼 돌리고 긴 변을 [maxSide] 로 줄여 JPEG 바이트로 만든다. */
fun Bitmap.toUploadJpeg(rotation: Int = 0, maxSide: Int = UPLOAD_MAX_SIDE, quality: Int = 85): ByteArray {
    val scale = minOf(1f, maxSide.toFloat() / maxOf(width, height))
    val m = Matrix().apply {
        if (scale < 1f) postScale(scale, scale)
        if (rotation != 0) postRotate(rotation.toFloat())
    }
    val out = if (scale < 1f || rotation != 0) Bitmap.createBitmap(this, 0, 0, width, height, m, true) else this
    return ByteArrayOutputStream().use { s ->
        out.compress(Bitmap.CompressFormat.JPEG, quality, s)
        s.toByteArray()
    }
}

/** 긴 변이 [maxSide] 의 2배 이하가 될 때까지 2배씩 줄이는 BitmapFactory inSampleSize. */
fun sampleSize(width: Int, height: Int, maxSide: Int): Int {
    var size = 1
    while (maxOf(width, height) / (size * 2) >= maxSide) size *= 2
    return size
}

/** 썸네일 표시용으로 바이트를 작게 디코드한다. */
fun decodeThumb(bytes: ByteArray, maxSide: Int = 320): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSide) }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}.getOrNull()

/**
 * 권한 요청 런처. [request] 를 부르면 이미 허용된 권한은 건너뛰고, 하나라도 허용되면 [onGranted], 모두 거절이면 [onDenied].
 */
class PermissionRequest internal constructor(private val launch: (Array<String>) -> Unit, private val context: Context, private val permissions: Array<String>) {
    internal var pending: (() -> Unit)? = null
    internal var denied: (() -> Unit)? = null

    fun request(onDenied: () -> Unit = {}, onGranted: () -> Unit) {
        if (permissions.any { context.hasPermission(it) }) {
            onGranted()
        } else {
            pending = onGranted
            denied = onDenied
            launch(permissions)
        }
    }
}

@Composable
fun rememberPermissionRequest(vararg permissions: String): PermissionRequest {
    val context = LocalContext.current
    var holder by remember { mutableStateOf<PermissionRequest?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val h = holder ?: return@rememberLauncherForActivityResult
        if (result.values.any { it }) h.pending?.invoke() else h.denied?.invoke()
        h.pending = null
        h.denied = null
    }
    return remember(launcher) { PermissionRequest({ launcher.launch(it) }, context, arrayOf(*permissions)).also { holder = it } }
}

/**
 * 시스템 카메라로 사진 한 장을 찍어 JPEG 바이트로 돌려준다(문 앞 배달 완료 사진).
 * 카메라 권한을 먼저 받는다(매니페스트에 CAMERA 를 선언했으므로 시스템 카메라 호출에도 필요).
 */
class PhotoCapture internal constructor(private val start: (onPhoto: (ByteArray) -> Unit) -> Unit) {
    fun take(onPhoto: (ByteArray) -> Unit) = start(onPhoto)
}

@Composable
fun rememberPhotoCapture(onDenied: () -> Unit): PhotoCapture {
    val context = LocalContext.current
    val permission = rememberPermissionRequest(Manifest.permission.CAMERA)
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    var callback by remember { mutableStateOf<((ByteArray) -> Unit)?>(null) }
    var pendingBytes by remember { mutableStateOf<Uri?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val path = target
        if (ok && path != null) pendingBytes = Uri.fromFile(File(path))
    }
    // 결과 파일을 읽어 콜백으로 넘긴다.
    androidx.compose.runtime.LaunchedEffect(pendingBytes) {
        val uri = pendingBytes ?: return@LaunchedEffect
        val bytes = readJpeg(context, uri)
        pendingBytes = null
        if (bytes != null) callback?.invoke(bytes) else Toast.makeText(context, "사진을 읽지 못했어요. 다시 찍어 주세요.", Toast.LENGTH_SHORT).show()
    }
    return remember(launcher) {
        PhotoCapture { onPhoto ->
            permission.request(onDenied) {
                val dir = File(context.cacheDir, "photos").apply { mkdirs() }
                val file = File(dir, "door_${System.currentTimeMillis()}.jpg")
                target = file.absolutePath
                callback = onPhoto
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.shopper.files", file)
                try {
                    launcher.launch(uri)
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(context, "카메라 앱을 열 수 없어요.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
