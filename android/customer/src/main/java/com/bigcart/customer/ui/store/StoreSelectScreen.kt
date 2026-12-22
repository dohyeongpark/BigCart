package com.bigcart.customer.ui.store

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSearchBar
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.data.location.MyLocation
import com.bigcart.customer.data.location.NearbyStore
import com.bigcart.customer.data.location.formatDistance
import com.bigcart.customer.data.location.rememberMyLocation

/** 장을 볼 매장을 고르는 전체 화면 창. [이 매장으로 선택]을 누르면 [onSelected] 를 부른다(창은 호출 쪽이 닫는다). */
@Composable
fun StoreSelectDialog(onSelected: (Long) -> Unit, onDismiss: () -> Unit, vm: StoreSelectViewModel = hiltViewModel()) {
    LaunchedEffect(Unit) { vm.open() }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // 창 배경이 흰색이라 상태 표시줄 아이콘을 어둡게 한다.
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = true }
        }
        val context = LocalContext.current
        var asked by remember { mutableIntStateOf(0) }
        val location = rememberMyLocation(restartKey = asked)
        LaunchedEffect(location) { vm.onMyLocation((location as? MyLocation.Found)?.at) }
        // 이미 여러 번 거부했으면 권한 창이 뜨지 않으므로 앱 설정을 연다.
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            if (granted.values.any { it }) asked++ else openAppSettings(context)
        }
        val s by vm.state.collectAsStateWithLifecycle()
        StoreSelectContent(
            s = s,
            location = location,
            onBack = onDismiss,
            onQuery = vm::onQuery,
            onSelect = vm::onSelect,
            onConfirm = { onSelected(s.selectedId) },
            onRetry = { vm.load() },
            onAllowLocation = { permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) },
            onTurnOnLocation = { runCatching { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) } },
        )
    }
}

private fun openAppSettings(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) }
}

@Composable
fun StoreSelectContent(
    s: StoreSelectUiState,
    location: MyLocation,
    onBack: () -> Unit = {},
    onQuery: (String) -> Unit = {},
    onSelect: (Long) -> Unit = {},
    onConfirm: () -> Unit = {},
    onRetry: () -> Unit = {},
    onAllowLocation: () -> Unit = {},
    onTurnOnLocation: () -> Unit = {},
) {
    val focus = LocalFocusManager.current
    val results = s.results
    Column(Modifier.fillMaxSize().background(BcColor.Background).imePadding()) {
        DetailTopAppBar("매장 선택", onBack = onBack)
        BcSearchBar(
            s.query, onQuery, onSearch = { focus.clearFocus() },
            modifier = Modifier.padding(horizontal = BcSpace.lg.dp),
            placeholder = "매장 이름, 동, 구로 검색",
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (val stores = s.stores) {
                UiState.Loading -> LoadingBox()
                is UiState.Error -> ContentState(BcIcons.warning, "매장을 불러오지 못했어요", stores.message, "다시 시도", onRetry)
                is UiState.Success -> when {
                    s.searching -> LoadingBox()
                    results.isEmpty() && s.query.isNotBlank() ->
                        ContentState(BcIcons.search, "찾는 매장이 없어요", "매장 이름이나 동, 구 이름으로 다시 검색해 주세요.")
                    results.isEmpty() -> ContentState(BcIcons.store, "이용할 수 있는 매장이 없어요")
                    else -> StoreResults(s, results, location, onSelect, onAllowLocation, onTurnOnLocation)
                }
            }
        }
        val canConfirm = !s.searching && results.any { it.store.id == s.selectedId }
        BottomActionBar { BcButton("이 매장으로 선택", onConfirm, Modifier.fillMaxWidth(), enabled = canConfirm) }
    }
}

@Composable
private fun StoreResults(
    s: StoreSelectUiState,
    results: List<NearbyStore>,
    location: MyLocation,
    onSelect: (Long) -> Unit,
    onAllowLocation: () -> Unit,
    onTurnOnLocation: () -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(BcSpace.lg.dp), verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp)) {
        item { StoreMap(results.map { it.store }, s.selectedId, s.me, onSelect, Modifier.fillMaxWidth().height(240.dp)) }
        when (location) {
            MyLocation.NoPermission -> item { LocationNotice("위치를 허용하면 매장까지 거리를 알려 드려요.", "위치 허용", onAllowLocation) }
            MyLocation.TurnedOff -> item { LocationNotice("기기의 위치가 꺼져 있어 거리를 알 수 없어요.", "위치 켜기", onTurnOnLocation) }
            MyLocation.Finding -> item { Text("내 위치를 찾고 있어요.", style = BcType.caption12, color = BcColor.Sub) }
            is MyLocation.Found -> Unit
        }
        item {
            val title = when {
                s.place != null -> "'${s.place.name}'에서 가까운 매장"
                s.query.isNotBlank() -> "검색 결과"
                s.me != null -> "내 위치에서 가까운 매장"
                else -> "매장"
            }
            Text(title, style = BcType.title18, color = BcColor.Text)
        }
        items(results, key = { it.store.id }) { StoreRow(it, it.store.id == s.selectedId, s.place?.name) { onSelect(it.store.id) } }
        item { Text("직선 거리예요. 내 위치는 빅카트 서버로 보내지 않아요. 지도를 그릴 때 지도 가운데 좌표만 카카오에 보내요.", style = BcType.caption12, color = BcColor.Sub) }
    }
}

@Composable
private fun LocationNotice(message: String, action: String, onAction: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.InfoSurface).padding(start = BcSpace.lg.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message, style = BcType.body14Regular, color = BcColor.Text, modifier = Modifier.weight(1f))
        BcButton(action, onAction, type = BcButtonType.Text)
    }
}

@Composable
private fun StoreRow(item: NearbyStore, selected: Boolean, placeName: String?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(BcRadius.card.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (selected) BcColor.InfoSurface else BcColor.Background)
            .border(1.dp, if (selected) BcColor.Primary else BcColor.Line, shape)
            .clickable(onClick = onClick).padding(BcSpace.lg.dp),
        horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
            Text(item.store.name, style = BcType.body15Medium, color = if (selected) BcColor.Primary else BcColor.Text)
            Text(item.store.address, style = BcType.caption12, color = BcColor.Sub)
            if (item.placeDistanceM != null && placeName != null) {
                Text("${placeName}에서 ${formatDistance(item.placeDistanceM)}", style = BcType.caption12, color = BcColor.Sub)
            }
        }
        item.distanceM?.let {
            Column(horizontalAlignment = Alignment.End) {
                Text("내 위치에서", style = BcType.caption11, color = BcColor.Sub)
                Text(formatDistance(it), style = BcType.body15Medium, color = BcColor.Primary)
            }
        }
        if (selected) Icon(BcIcons.check, "선택됨", tint = BcColor.Primary, modifier = Modifier.size(20.dp))
    }
}

// ---------- 미리보기 ----------

private val previewState = StoreSelectUiState(
    stores = UiState.Success(
        listOf(
            StoreDto(1, "코스트코 대구점", "대구광역시 북구 검단로 97 (산격동 1817)", 35.90637, 128.618092),
            StoreDto(2, "코스트코 대구혁신도시점", "대구광역시 동구 첨단로 10 (신서동 1187)", 35.877005, 128.730747),
        ),
    ),
    me = LatLng(35.8714, 128.6014),
)

@Preview
@Composable
private fun StoreSelectPreview() = StoreSelectContent(previewState, MyLocation.Found(LatLng(35.8714, 128.6014)))

@Preview
@Composable
private fun StoreSelectNoPermissionPreview() = StoreSelectContent(previewState.copy(me = null), MyLocation.NoPermission)

@Preview
@Composable
private fun StoreSelectLoadingPreview() = StoreSelectContent(StoreSelectUiState(), MyLocation.Finding)

@Preview
@Composable
private fun StoreSelectEmptyPreview() = StoreSelectContent(previewState.copy(query = "없는매장"), MyLocation.Finding)

@Preview
@Composable
private fun StoreSelectErrorPreview() =
    StoreSelectContent(StoreSelectUiState(stores = UiState.Error("인터넷 연결을 확인해 주세요.")), MyLocation.Finding)
