package com.bigcart.customer.ui.auth

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.DetailTopAppBar

/** 우편번호 서비스에서 고른 주소. [address] 는 고객이 누른 쪽(도로명 또는 지번)이다. */
data class PostcodeResult(val zonecode: String, val address: String)

private enum class PostcodeLoad { Loading, Ready, Failed }

/**
 * 카카오(Daum) 우편번호 서비스를 전체 화면 창으로 띄운다. 주소를 고르면 [onSelected] 를 부른다(창은 호출 쪽이 닫는다).
 * 앱 키가 필요 없는 웹 서비스라 WebView 에 끼워 넣기(embed) 방식으로 연다: https://postcode.map.kakao.com/guide
 */
@Composable
fun PostcodeSearchDialog(onSelected: (PostcodeResult) -> Unit, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // 창의 배경이 흰색이라 시계·배터리 아이콘을 어둡게 한다(기본은 흰 아이콘이라 보이지 않는다).
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = true }
        }
        var load by remember { mutableStateOf(PostcodeLoad.Loading) }
        var attempt by remember { mutableIntStateOf(0) }
        PostcodeSearchContent(load, onDismiss, onRetry = { load = PostcodeLoad.Loading; attempt++ }) {
            key(attempt) {
                PostcodeWebView(
                    onSelected = onSelected,
                    // 한 번 실패한 뒤 늦게 온 "준비됨" 이 오류 화면을 덮지 않게 한다.
                    onReady = { if (load == PostcodeLoad.Loading) load = PostcodeLoad.Ready },
                    onFailed = { load = PostcodeLoad.Failed },
                )
            }
        }
    }
}

@Composable
private fun PostcodeSearchContent(load: PostcodeLoad, onBack: () -> Unit, onRetry: () -> Unit, web: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().background(BcColor.Background).navigationBarsPadding().imePadding()) {
        DetailTopAppBar("주소 검색", onBack = onBack)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (load == PostcodeLoad.Failed) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
                    Text("주소 검색을 불러오지 못했어요. 인터넷 연결을 확인해 주세요.", style = BcType.body14Regular, color = BcColor.Sub)
                    BcButton("다시 시도", onRetry)
                }
            } else {
                web()
                if (load == PostcodeLoad.Loading) CircularProgressIndicator(color = BcColor.Primary)
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun PostcodeWebView(onSelected: (PostcodeResult) -> Unit, onReady: () -> Unit, onFailed: () -> Unit) {
    val currentOnSelected by rememberUpdatedState(onSelected)
    val currentOnReady by rememberUpdatedState(onReady)
    val currentOnFailed by rememberUpdatedState(onFailed)
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webViewClient = object : WebViewClient() {
                    /** 창 전체가 다른 사이트로 넘어가지 않게 막는다(검색 화면은 iframe 안에서만 움직인다). */
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.isForMainFrame

                    /** 스크립트는 캐시에 있는데 검색 화면(iframe)만 못 불러온 경우. */
                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                        if (request.url.host == POSTCODE_HOST && request.url.path == "/search") currentOnFailed()
                    }
                }
                addJavascriptInterface(
                    PostcodeBridge(
                        onSelected = { currentOnSelected(it) },
                        onReady = { currentOnReady() },
                        onFailed = { currentOnFailed() },
                    ),
                    "BigCart",
                )
                loadDataWithBaseURL(POSTCODE_PAGE_ORIGIN, POSTCODE_HTML, "text/html", "utf-8", null)
            }
        },
        onRelease = { it.destroy() },
    )
}

/** 웹 화면 → 앱. WebView 의 별도 스레드에서 불리므로 메인 스레드로 넘긴다. */
private class PostcodeBridge(
    private val onSelected: (PostcodeResult) -> Unit,
    private val onReady: () -> Unit,
    private val onFailed: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun selected(zonecode: String, address: String) {
        main.post { onSelected(PostcodeResult(zonecode, address)) }
    }

    @JavascriptInterface
    fun ready() { main.post { onReady() } }

    @JavascriptInterface
    fun failed() { main.post { onFailed() } }
}

private const val POSTCODE_HOST = "postcode.map.kakao.com"

/** 끼워 넣은 페이지의 출처. 실제로 접속하지 않지만, 없으면(null 출처) iframe 과 메시지를 주고받지 못한다. */
private const val POSTCODE_PAGE_ORIGIN = "https://localhost/"

private val POSTCODE_HTML = """
<!DOCTYPE html>
<html lang="ko">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<style>html, body, #wrap { margin: 0; padding: 0; width: 100%; height: 100%; }</style>
</head>
<body>
<div id="wrap"></div>
<script src="https://t1.kakaocdn.net/mapjsapi/bundle/postcode/prod/postcode.v2.js" onerror="BigCart.failed()"></script>
<script>
  if (window.kakao && kakao.Postcode) {
    new kakao.Postcode({
      width: '100%',
      height: '100%',
      oncomplete: function (data) {
        var address = data.userSelectedType === 'J'
          ? (data.jibunAddress || data.autoJibunAddress)
          : (data.roadAddress || data.autoRoadAddress);
        BigCart.selected(data.zonecode, address || data.address);
      }
    }).embed(document.getElementById('wrap'), { autoClose: false });
    BigCart.ready();
  }
</script>
</body>
</html>
""".trimIndent()

@Preview
@Composable
private fun PostcodeLoadingPreview() = PostcodeSearchContent(PostcodeLoad.Loading, {}, {}) {}

@Preview
@Composable
private fun PostcodeFailedPreview() = PostcodeSearchContent(PostcodeLoad.Failed, {}, {}) {}
