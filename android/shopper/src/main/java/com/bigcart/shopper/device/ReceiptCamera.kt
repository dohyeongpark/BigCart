package com.bigcart.shopper.device

import android.content.Context
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * 영수증 촬영용 CameraX(LifecycleCameraController). 미리보기는 [ReceiptCameraPreview], 촬영은 [capture].
 * 결과는 서버 전송용으로 줄인 JPEG 바이트. 원본은 저장하지 않는다.
 */
class ReceiptCameraState {
    internal var controller: LifecycleCameraController? = null
    private val worker: ExecutorService = Executors.newSingleThreadExecutor()

    val ready: Boolean get() = controller != null

    fun capture(context: Context, onPhoto: (ByteArray) -> Unit, onError: (String) -> Unit) {
        val c = controller ?: return onError("카메라를 준비하는 중이에요. 잠시 후 다시 눌러 주세요.")
        val main = ContextCompat.getMainExecutor(context)
        c.takePicture(worker, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val bytes = runCatching {
                    image.use { it.toBitmap().toUploadJpeg(rotation = it.imageInfo.rotationDegrees) }
                }.getOrNull()
                main.execute { if (bytes != null) onPhoto(bytes) else onError("사진을 처리하지 못했어요. 다시 찍어 주세요.") }
            }

            override fun onError(exception: ImageCaptureException) {
                main.execute { onError("촬영에 실패했어요. 다시 찍어 주세요.") }
            }
        })
    }

    internal fun release() {
        controller?.unbind()
        controller = null
    }
}

@Composable
fun rememberReceiptCameraState(): ReceiptCameraState {
    val state = remember { ReceiptCameraState() }
    DisposableEffect(state) { onDispose { state.release() } }
    return state
}

/** 카메라 권한을 받은 뒤에만 그린다. */
@Composable
fun ReceiptCameraPreview(state: ReceiptCameraState, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    AndroidView(
        factory = {
            PreviewView(it).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
                val c = LifecycleCameraController(context).apply {
                    setEnabledUseCases(CameraController.IMAGE_CAPTURE)
                    imageCaptureMode = ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
                    bindToLifecycle(owner)
                }
                controller = c
                state.controller = c
            }
        },
        modifier = modifier,
        onRelease = { state.release() },
    )
}
