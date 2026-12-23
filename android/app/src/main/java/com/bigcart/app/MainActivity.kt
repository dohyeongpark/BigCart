package com.bigcart.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.bigcart.app.navigation.BigCartNavHost
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.PushBannerHost
import com.bigcart.core.fcm.AccountNotifier
import com.bigcart.core.fcm.EXTRA_OPEN_ORDER
import com.bigcart.core.fcm.EXTRA_OPEN_SPLIT_ROOM
import com.bigcart.core.fcm.PushBannerData
import com.bigcart.core.fcm.PushBannerReceiver
import com.bigcart.shopper.device.EXTRA_OPEN_SHOPPER_ORDER
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** 첫 실행 권한 흐름에서 권한 창 사이에 띄우는 앱 안내. */
private enum class PermissionNotice { PreciseLocation, BackgroundLocation }

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private var notice by mutableStateOf<PermissionNotice?>(null)

    /** 주문 푸시나 매장 도착 알림을 눌러 들어왔을 때 열 주문. 화면으로 보낸 뒤 null 로 비운다. */
    private var openOrder by mutableStateOf<Long?>(null)

    /** 소분 구매 알림을 눌러 들어왔을 때 배달 과정을 열 방. */
    private var openSplitRoom by mutableStateOf<Long?>(null)

    /** 앱을 보고 있을 때 온 푸시. 화면 위쪽 배너로 보여 준다. */
    private var pushBanner by mutableStateOf<PushBannerData?>(null)
    private var pushBannerId by mutableIntStateOf(0)

    private val pushReceiver = PushBannerReceiver {
        pushBanner = it
        pushBannerId++ // 같은 내용이 또 와도 새 배너로 띄운다
    }

    @Inject lateinit var notifier: AccountNotifier

    private val prefs by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }

    /** 거부해도 앱은 동작한다. 각 화면이 쓸 때 다시 확인하고 필요하면 그 자리에서 다시 묻는다. */
    private val startupPermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            prefs.edit { putBoolean(KEY_ASKED, true) }
            nextLocationNotice()
        }

    /** 대략적 위치만 받은 뒤 정확한 위치로 올려 달라고 다시 묻는다(Android 12 이상은 "정확한 위치 사용" 창). */
    private val preciseLocation =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { nextLocationNotice() }

    /** Android 11 이상은 이 요청이 앱 위치 설정 화면을 연다("항상 허용"을 고르는 곳). */
    private val backgroundLocation =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen() // super.onCreate 보다 먼저 불러야 한다
        super.onCreate(savedInstanceState)
        splash.runCartOutOnExit()
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            askStartupPermissionsOnce()
            readOpenOrder(intent)
        }
        setContent {
            BigCartTheme {
                Box {
                    BigCartNavHost(
                        openOrder = openOrder, onOrderOpened = { openOrder = null },
                        openSplitRoom = openSplitRoom, onSplitRoomOpened = { openSplitRoom = null },
                    )
                    pushBanner?.let { push ->
                        PushBannerHost(
                            id = pushBannerId, title = push.title, body = push.body,
                            onClick = { openPush(push) }, onDismiss = { pushBanner = null },
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                    }
                }
                notice?.let { PermissionNoticeDialog(it) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        pushReceiver.register(this)
    }

    override fun onStop() {
        unregisterReceiver(pushReceiver)
        pushBanner = null // 나갔다 돌아왔을 때 지난 배너가 다시 보이지 않게. 알림은 상단바에 남아 있다.
        super.onStop()
    }

    /** 배너를 누르면 상단바 알림을 눌렀을 때와 같은 화면을 연다. */
    private fun openPush(push: PushBannerData) {
        pushBanner = null
        notifier.cancel(push.orderId, push.unreadCount, push.roomId)
        if (push.roomId != null) openSplitRoom = push.roomId else openOrder = push.orderId
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readOpenOrder(intent)
    }

    private fun readOpenOrder(intent: Intent?) {
        val roomId = intent?.getLongExtra(EXTRA_OPEN_SPLIT_ROOM, -1L) ?: -1L
        if (roomId > 0) {
            openSplitRoom = roomId
            intent?.removeExtra(EXTRA_OPEN_SPLIT_ROOM)
        }
        for (key in listOf(EXTRA_OPEN_ORDER, EXTRA_OPEN_SHOPPER_ORDER)) {
            val id = intent?.getLongExtra(key, -1L) ?: -1L
            if (id > 0) {
                openOrder = id
                intent?.removeExtra(key) // 화면 회전 등으로 다시 열지 않게
            }
        }
    }

    /**
     * 앱을 처음 켰을 때 한 번만 알림·카메라·위치 권한을 함께 묻는다.
     * - 카메라: 영수증·문 앞 배달 사진·회원권 촬영, 상품평 사진
     * - 위치: 매장 도착 확인(판정은 서버), 배송지 거리
     * - 알림: FCM 주문 상태 알림(Android 13 이상만 런타임 권한)
     * 갤러리는 시스템 사진 선택기(Photo Picker)를 써서 권한이 필요 없다.
     * 위치를 받으면 이어서 정확한 위치(대략만 받은 경우)·항상 허용(앱이 꺼져 있을 때 매장 도착 알림)을 한 번씩 안내한다.
     */
    private fun askStartupPermissionsOnce() {
        if (prefs.getBoolean(KEY_ASKED, false)) {
            nextLocationNotice() // 이미 첫 권한을 물은 앱도 아직 안내하지 않은 위치 단계는 한 번 보여 준다.
            return
        }
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
            add(Manifest.permission.CAMERA)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }.filterNot(::granted)
        if (wanted.isEmpty()) {
            prefs.edit { putBoolean(KEY_ASKED, true) }
            nextLocationNotice()
        } else {
            startupPermissions.launch(wanted.toTypedArray())
        }
    }

    /** 아직 안내하지 않은 위치 단계가 있으면 하나 띄운다. 각 안내는 한 번만 보여 주고 거부해도 다시 조르지 않는다. */
    private fun nextLocationNotice() {
        val fine = granted(Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = granted(Manifest.permission.ACCESS_COARSE_LOCATION)
        notice = when {
            coarse && !fine && !prefs.getBoolean(KEY_PRECISE_ASKED, false) -> PermissionNotice.PreciseLocation
            (fine || coarse) &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                !granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION) &&
                !prefs.getBoolean(KEY_BACKGROUND_ASKED, false) -> PermissionNotice.BackgroundLocation
            else -> null
        }
    }

    private fun onNoticeConfirm(which: PermissionNotice) {
        notice = null
        when (which) {
            PermissionNotice.PreciseLocation -> {
                prefs.edit { putBoolean(KEY_PRECISE_ASKED, true) }
                preciseLocation.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            PermissionNotice.BackgroundLocation -> {
                prefs.edit { putBoolean(KEY_BACKGROUND_ASKED, true) }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    backgroundLocation.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                }
            }
        }
    }

    private fun onNoticeDismiss(which: PermissionNotice) {
        notice = null
        when (which) {
            PermissionNotice.PreciseLocation -> {
                prefs.edit { putBoolean(KEY_PRECISE_ASKED, true) }
                nextLocationNotice()
            }
            PermissionNotice.BackgroundLocation -> prefs.edit { putBoolean(KEY_BACKGROUND_ASKED, true) }
        }
    }

    @androidx.compose.runtime.Composable
    private fun PermissionNoticeDialog(which: PermissionNotice) {
        val (title, body, confirm) = when (which) {
            PermissionNotice.PreciseLocation -> Triple(
                "정확한 위치를 허용해 주세요",
                "대략적인 위치로는 매장 도착과 배송 거리를 정확히 확인하기 어려워요.",
                "정확한 위치 허용",
            )
            PermissionNotice.BackgroundLocation -> Triple(
                "위치를 '항상 허용'으로 바꿔 주세요",
                "앱이 꺼져 있어도 매장 도착을 알려 드리려면 위치를 '항상 허용'으로 바꿔 주세요. " +
                    "설정 화면이 열리면 '항상 허용'을 골라 주세요. 바꾸지 않아도 앱을 켜 둔 동안에는 알려 드려요.",
                "설정에서 바꾸기",
            )
        }
        AlertDialog(
            onDismissRequest = { onNoticeDismiss(which) },
            containerColor = BcColor.Background,
            title = { Text(title, style = BcType.title18, color = BcColor.Text) },
            text = { Text(body, style = BcType.body14Regular, color = BcColor.Text) },
            confirmButton = { BcButton(confirm, { onNoticeConfirm(which) }) },
            dismissButton = { BcButton("나중에", { onNoticeDismiss(which) }, type = BcButtonType.Text) },
        )
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val PREFS = "app_startup"
        const val KEY_ASKED = "startup_permissions_asked"
        const val KEY_PRECISE_ASKED = "precise_location_asked"
        const val KEY_BACKGROUND_ASKED = "background_location_asked"
    }
}
