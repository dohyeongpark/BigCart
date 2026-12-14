package com.bigcart.shopper.device

import android.content.Context
import android.nfc.NfcAdapter
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.content.ContextCompat

/** 기기 NFC 상태. */
enum class NfcAvailability { Ready, Disabled, Unsupported }

fun nfcAvailability(context: Context): NfcAvailability {
    val adapter = NfcAdapter.getDefaultAdapter(context) ?: return NfcAvailability.Unsupported
    return if (adapter.isEnabled) NfcAvailability.Ready else NfcAvailability.Disabled
}

/** 태그 UID 바이트 → 서버로 보낼 16진수 대문자 문자열(예: 04A1B2C3). */
fun ByteArray.toTagUid(): String = joinToString("") { "%02X".format(it) }

private const val READER_FLAGS = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
    NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK or
    NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS

/**
 * [enabled] 인 동안 NFC 리더 모드를 켠다. 태그를 읽으면 메인 스레드에서 [onTag] 에 UID 를 넘긴다.
 * 화면을 떠나거나 [enabled] 가 false 가 되면 리더 모드를 끈다.
 */
@Composable
fun NfcReaderEffect(enabled: Boolean, onTag: (String) -> Unit) {
    val activity = LocalActivity.current ?: return
    val latest = rememberUpdatedState(onTag)
    DisposableEffect(activity, enabled) {
        val adapter = NfcAdapter.getDefaultAdapter(activity)
        if (enabled && adapter != null && adapter.isEnabled) {
            val main = ContextCompat.getMainExecutor(activity)
            adapter.enableReaderMode(activity, { tag -> tag.id?.let { id -> main.execute { latest.value(id.toTagUid()) } } }, READER_FLAGS, null)
        }
        onDispose { runCatching { adapter?.disableReaderMode(activity) } }
    }
}
