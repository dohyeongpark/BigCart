package com.bigcart.shopper.device

import android.graphics.BitmapFactory
import com.bigcart.shopper.receipt.OcrFragment
import com.bigcart.shopper.receipt.ReceiptReader
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * A03 영수증 OCR: ML Kit Text Recognition v2 한국어(번들 모델, 네트워크 없이 동작).
 * 사진은 촬영·갤러리 단계에서 이미 회전 보정된 JPEG 이라 회전 0 으로 넘긴다.
 */
@Singleton
class MlKitReceiptReader @Inject constructor() : ReceiptReader {
    private val recognizer by lazy { TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build()) }

    override suspend fun read(image: ByteArray): List<OcrFragment> {
        val bitmap = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(image, 0, image.size) }
            ?: error("사진을 열 수 없어요.")
        val text = suspendCancellableCoroutine { cont ->
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resumeWithException(it) }
        }
        return text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
            val b = line.boundingBox ?: return@mapNotNull null
            OcrFragment(line.text, b.left, b.top, b.right, b.bottom, confidence = line.confidence.takeIf { it > 0f }, angle = line.angle)
        }
    }

    override fun longSide(image: ByteArray): Int? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(image, 0, image.size, o)
        return maxOf(o.outWidth, o.outHeight).takeIf { it > 0 }
    }
}
