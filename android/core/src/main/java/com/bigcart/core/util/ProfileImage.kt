package com.bigcart.core.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.bigcart.core.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream

/** 서버에 올리는 프로필 사진의 긴 변(px). 화면에는 작은 원으로만 보인다. */
private const val PROFILE_MAX_SIDE = 720

/**
 * 서버가 준 사진 경로(/uploads/profile/파일명)에 서버 주소를 붙인다.
 * 이미 주소 전체(https, file 등)면 그대로 두고, 비었으면 null.
 */
fun resolveImageUrl(path: String?, baseUrl: String = BuildConfig.BASE_URL): String? = when {
    path.isNullOrBlank() -> null
    "://" in path -> path
    else -> baseUrl.trimEnd('/') + "/" + path.trimStart('/')
}

/** PUT /api/members/me/profile-image 의 multipart 파트(이름 image, JPEG). */
fun profileImagePart(jpeg: ByteArray): MultipartBody.Part =
    MultipartBody.Part.createFormData("image", "profile.jpg", jpeg.toRequestBody("image/jpeg".toMediaType()))

/** 고른 사진을 돌려 세우고 줄여서 JPEG 로 만든다. 읽지 못하면 null. */
suspend fun readProfileJpeg(context: Context, uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
    runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= PROFILE_MAX_SIDE) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return@runCatching null
        val rotation = resolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
        val scale = minOf(1f, PROFILE_MAX_SIDE.toFloat() / maxOf(bitmap.width, bitmap.height))
        val matrix = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (rotation != 0) postRotate(rotation.toFloat())
        }
        val out = if (scale < 1f || rotation != 0) Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true) else bitmap
        ByteArrayOutputStream().use { s ->
            out.compress(Bitmap.CompressFormat.JPEG, 85, s)
            s.toByteArray()
        }
    }.getOrNull()
}
