package com.bigcart.shopper.ui.order

import android.Manifest
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.bigcart.core.designsystem.AmountLine
import com.bigcart.core.designsystem.BadgeState
import com.bigcart.core.designsystem.BcBottomSheet
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcCard
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.BottomActionBar
import com.bigcart.core.designsystem.IconBox
import com.bigcart.core.designsystem.ContentState
import com.bigcart.core.designsystem.ItemRow
import com.bigcart.core.designsystem.LoadingBox
import com.bigcart.core.designsystem.NoticeCard
import com.bigcart.core.designsystem.NoticeTone
import com.bigcart.core.designsystem.ProductVisual
import com.bigcart.core.designsystem.SectionHeader
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.designsystem.toWon
import com.bigcart.core.fcm.FcmEventBus
import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.navigation.Route
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperOrderItemDto
import com.bigcart.core.network.dto.ShopperSplitRoomDto
import com.bigcart.shopper.data.fake.FakeShopperData
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.device.ARRIVAL_RADIUS_M
import com.bigcart.shopper.device.ArrivalInfo
import com.bigcart.shopper.device.arrivalInfo
import com.bigcart.shopper.device.currentLocation
import com.bigcart.shopper.device.hasLocationPermission
import com.bigcart.shopper.device.StoreGeofence
import com.bigcart.shopper.device.notifyArrival
import com.bigcart.shopper.device.openMap
import com.bigcart.shopper.device.rememberLocationUpdates
import com.bigcart.shopper.device.dial
import com.bigcart.shopper.device.rememberPermissionRequest
import com.bigcart.shopper.device.rememberPhotoCapture
import com.bigcart.shopper.ui.common.ShopperTopBar
import com.bigcart.shopper.ui.common.formatHm
import com.bigcart.shopper.ui.common.groupByZone
import com.bigcart.shopper.ui.common.withObjectParticle
import com.bigcart.shopper.ui.common.zoneTitle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 쇼퍼 주문 화면의 버튼 동작. 각 동작은 서버 API 를 부르고, 서버가 돌려준 주문을 다시 표시한다(앱은 다음 상태를 정하지 않음).
 * 화면(ShopperOrderContent)은 이 콜백만 알고, 실제 연결은 ShopperOrderScreen 이 한다.
 */
data class ShopperOrderActions(
    val onAccept: () -> Unit = {},
    val onArrive: () -> Unit = {},
    val onPick: (orderItemId: Long) -> Unit = {},
    val onSoldOut: (orderItemId: Long) -> Unit = {},
    val onReceipt: () -> Unit = {},
    val onStartDelivery: () -> Unit = {},
    val onDoorDelivered: () -> Unit = {},
    val onCallCustomer: () -> Unit = {},
    /** 지도 앱으로 매장 길 찾기(F18). */
    val onDirectionsToStore: () -> Unit = {},
    /** 지도 앱으로 배송지 길 찾기(F18). */
    val onDirectionsToCustomer: () -> Unit = {},
    /** 매장 도착 감지를 위해 위치 권한을 묻는다(S02). */
    val onAllowLocation: () -> Unit = {},
    /** 소분 구매: 배송지마다 사진을 찍는 배달 탭 "소분 구매"를 연다. */
    val onOpenSplitDelivery: () -> Unit = {},
    /** 주문 품목을 누르면 고객 앱과 같은 상품 상세를 연다. */
    val onProduct: (productId: Long) -> Unit = {},
)

@HiltViewModel
class ShopperOrderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: ShopperRepository,
) : ViewModel() {
    val orderId = savedStateHandle.toRoute<Route.ShopperOrder>().orderId
    private val _state = MutableStateFlow<UiState<ShopperOrderDetailDto>>(UiState.Loading)
    val state = _state.asStateFlow()

    /** 서버 요청 중. 이때는 버튼을 막아 같은 동작이 두 번 가지 않게 한다. */
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    /** 실패 안내(토스트). 문구는 서버 오류 코드(ApiErrorCode) 그대로. */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    init {
        // 고객 취소 등 서버 변경은 FCM 으로 받아 재조회한다(폴링 없음).
        viewModelScope.launch { FcmEventBus.events.filter { it.orderId == orderId }.collect { load() } }
    }

    fun load() = viewModelScope.launch {
        repo.getOrder(orderId)
            .onSuccess { _state.value = UiState.Success(it) }
            .onFailure { if (_state.value !is UiState.Success) _state.value = UiState.Error(it.message ?: "주문을 불러오지 못했어요.") }
    }

    fun accept() = act { repo.accept(orderId) }
    fun arrive(latitude: Double?, longitude: Double?) = act { repo.arrive(orderId, latitude, longitude) }
    fun pick(orderItemId: Long) = act { repo.pick(orderId, orderItemId) }
    fun soldOut(orderItemId: Long) = act { repo.soldOut(orderId, orderItemId) }
    fun depart() = act { repo.depart(orderId) }
    fun doorDelivered(photo: ByteArray) = act { repo.doorDelivered(orderId, photo) }


    private fun act(call: suspend () -> Result<ShopperOrderDetailDto>) {
        if (_busy.value && !locating) return
        locating = false
        _busy.value = true
        viewModelScope.launch {
            call()
                .onSuccess { _state.value = UiState.Success(it) }
                .onFailure { e ->
                    messages.tryEmit(e.message ?: "처리하지 못했어요. 다시 시도해 주세요.")
                    // 상태가 바뀌었을 수 있으니(예: 고객 취소, 다른 쇼퍼가 먼저 수락) 다시 불러온다.
                    if ((e as? ApiException)?.code in RELOAD_ON) load()
                }
            _busy.value = false
        }
    }

    private var locating = false

    private companion object {
        /** 실패해도 서버 주문이 바뀌었을 수 있는 오류. 토스트 뒤 다시 조회해 최신 단계를 보여 준다. */
        val RELOAD_ON = setOf(ApiErrorCode.INVALID_STATUS, ApiErrorCode.ORDER_ALREADY_ASSIGNED, ApiErrorCode.ITEMS_PENDING)
    }

    /** 매장 도착: 위치를 찾는 동안 busy 를 켜 두고, 찾은 뒤 [arrive] 를 부른다. */
    fun beginLocating() {
        locating = true
        _busy.value = true
    }

}

/** 주문 한 건의 쇼퍼 화면. 서버 status 에 맞는 단계 화면을 보여 주고, 버튼은 서버 API 로 연결한다. */
@Composable
fun ShopperOrderScreen(
    onBack: () -> Unit,
    onOpenReceipt: (Long) -> Unit = {},
    onOpenSplitDelivery: () -> Unit = {},
    onProduct: (Long) -> Unit = {},
    vm: ShopperOrderViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by vm.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.load() }
    LaunchedEffect(Unit) { vm.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }

    val locationPermission = rememberPermissionRequest(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    val photo = rememberPhotoCapture(onDenied = { Toast.makeText(context, "카메라 권한을 허용해야 배달 사진을 찍을 수 있어요.", Toast.LENGTH_SHORT).show() })

    // S02 매장 도착 감지: 매장 이동(ASSIGNED) 중이고 화면이 열려 있는 동안만 위치를 받는다.
    var locationAllowed by remember { mutableStateOf(context.hasLocationPermission()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { locationAllowed = context.hasLocationPermission() }
    val order = (s as? UiState.Success)?.data
    val heading = order?.status == OrderStatus.ASSIGNED
    val location = rememberLocationUpdates(active = heading && locationAllowed, restartKey = locationAllowed)
    val arrival = arrivalInfo(order?.storeName, location?.latitude, location?.longitude, locationAllowed)
    // 앱이 꺼져 있어도 매장 도착을 알리는 지오펜스: 매장 이동(ASSIGNED) 중이면 걸고, 그 뒤 상태(장보기 시작·취소 등)면 지운다.
    LaunchedEffect(order?.id, order?.status, locationAllowed) {
        if (order == null) return@LaunchedEffect
        if (heading) StoreGeofence.register(context, order.id, order.storeName) else StoreGeofence.remove(context, order.id)
    }
    var arrivalNotified by rememberSaveable(vm.orderId) { mutableStateOf(false) }
    LaunchedEffect(heading, arrival.near) {
        if (heading && arrival.near && !arrivalNotified && order != null) {
            arrivalNotified = true
            notifyArrival(context, order.id, order.storeName)
        }
    }

    when (val d = s) {
        UiState.Loading -> Column(Modifier.fillMaxSize().background(BcColor.Background)) {
            ShopperTopBar("주문 #${vm.orderId}", onBack)
            LoadingBox()
        }
        is UiState.Error -> Column(Modifier.fillMaxSize().background(BcColor.Background)) {
            ShopperTopBar("주문 #${vm.orderId}", onBack)
            ContentState(BcIcons.warning, "주문을 불러오지 못했어요", d.message, "다시 시도", { vm.load() })
        }
        is UiState.Success -> {
            val arriveWithLocation: () -> Unit = {
                vm.beginLocating()
                scope.launch {
                    val loc = currentLocation(context)
                    vm.arrive(loc?.latitude, loc?.longitude)
                }
            }
            val actions = ShopperOrderActions(
                onAccept = vm::accept,
                // 위치 권한을 거절해도 좌표 없이 보내고 판단은 서버에 맡긴다.
                onArrive = { locationPermission.request(onDenied = { vm.arrive(null, null) }) { arriveWithLocation() } },
                onPick = vm::pick,
                onSoldOut = vm::soldOut,
                onReceipt = { onOpenReceipt(d.data.id) },
                onStartDelivery = vm::depart,
                onDoorDelivered = { photo.take(vm::doorDelivered) },
                onCallCustomer = { dial(context, d.data.customerPhone) },
                onDirectionsToStore = { openMap(context, d.data.storeName, arrival.store?.address) },
                onDirectionsToCustomer = { openMap(context, "", d.data.address) },
                onAllowLocation = {
                    locationPermission.request(
                        onDenied = { Toast.makeText(context, "위치를 허용하지 않아도 [매장 도착]을 누르면 서버가 확인해요.", Toast.LENGTH_SHORT).show() },
                    ) { locationAllowed = true }
                },
                onOpenSplitDelivery = onOpenSplitDelivery,
                onProduct = onProduct,
            )
            ShopperOrderContent(
                d.data, onBack, actions,
                onOpenReceipt = { onOpenReceipt(d.data.id) },
                busy = busy,
                arrival = arrival,
            )
        }
    }
}
/**
 * @param initialSoldOutConfirm 품절 확인 시트를 연 채로 그릴 품목 id(미리보기·스냅샷용, 피그마 pickingOutOfStockConfirmScreen).
 */
@Composable
fun ShopperOrderContent(
    o: ShopperOrderDetailDto,
    onBack: () -> Unit,
    actions: ShopperOrderActions = ShopperOrderActions(),
    onOpenReceipt: () -> Unit = {},
    initialSoldOutConfirm: Long? = null,
    busy: Boolean = false,
    arrival: ArrivalInfo? = null,
) {
    var soldOutTarget by remember { mutableStateOf(initialSoldOutConfirm) }
    Box(Modifier.fillMaxSize().background(BcColor.Background)) {
        Column(Modifier.fillMaxSize()) {
            ShopperTopBar("주문 #${o.id}", onBack) {
                // 장보는 중에는 배송지 카드가 없으니 품절·확인 연락용 전화 버튼을 위에 둔다.
                if (o.status == OrderStatus.SHOPPING && o.customerPhone != null) {
                    IconBox(BcIcons.phone, "고객에게 전화", actions.onCallCustomer, tint = BcColor.Navy)
                }
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = BcSpace.lg.dp),
                verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
            ) {
                Spacer(Modifier.height(BcSpace.xs.dp))
                StatusCard(o)
                if (o.status == OrderStatus.ASSIGNED) ArrivalCard(o, arrival, actions)
                when (o.status) {
                    OrderStatus.SHOPPING -> ShoppingChecklist(o, actions, busy, onSoldOut = { soldOutTarget = it })
                    else -> {
                        ItemsReadOnly(o, actions.onProduct)
                        if (o.status.step >= OrderStatus.PAID.step) AmountBox(o)
                    }
                }
                // 소분 구매는 나눌 수량을 장보는 중에도 확인할 수 있게 늘 보여 준다.
                val split = o.splitRoom
                if (split != null) { if (o.status != OrderStatus.CANCELED) SplitShareCard(split) }
                else if (o.status != OrderStatus.SHOPPING) DestinationCard(o, actions.onCallCustomer, actions.onDirectionsToCustomer)
                Spacer(Modifier.height(BcSpace.lg.dp))
            }
            BottomBar(o, actions, onOpenReceipt, onBack, busy)
        }
        val target = o.items.firstOrNull { it.orderItemId == soldOutTarget }
        if (target != null) {
            SoldOutConfirmSheet(
                target, o.splitRoom,
                onConfirm = { actions.onSoldOut(target.orderItemId); soldOutTarget = null }, // 고객 알림·환불액 계산은 서버
                onDismiss = { soldOutTarget = null },
            )
        }
    }
}

// ---------------- 상단 상태 카드 ----------------

@Composable
private fun StatusCard(o: ShopperOrderDetailDto) {
    when (o.status) {
        OrderStatus.PLACED -> NoticeCard("새 주문 요청", "${o.storeName} · 상품 ${o.items.size}개 · " + (o.splitRoom?.let { "소분 구매 배송지 ${it.orders.size}곳" } ?: "문 앞 배송"), NoticeTone.Info)
        OrderStatus.ASSIGNED -> NoticeCard("${o.storeName}(으)로 이동해 주세요", "매장에 도착하면 GPS로 확인 후 장보기가 시작돼요", NoticeTone.Info, icon = BcIcons.location)
        OrderStatus.SHOPPING -> NoticeCard(
            "${o.storeName}에 도착했어요", "매장 도착 확인 · ${formatHm(o.arrivedAt)} 장보기 시작", NoticeTone.Success, icon = BcIcons.check,
        )
        OrderStatus.PAID -> NoticeCard(
            "결제 완료 처리했어요",
            // 결제 금액(서버 값)이 있으면 그 이름으로 보여 준다. 상품 금액(품절 포함)과 헷갈리지 않게.
            (o.paidAmount?.let { "결제 금액 ${it.toWon()}" } ?: "상품 금액 ${o.itemsAmount.toWon()}") + (if (o.refundAmount > 0) " · 품절 환불 ${o.refundAmount.toWon()}" else ""),
            NoticeTone.Success, icon = BcIcons.checkCircle,
        )
        OrderStatus.DELIVERING -> NoticeCard(
            "배송 중",
            if (o.splitRoom != null) "배달 탭에서 가까운 배송지부터 한 곳씩 사진으로 인증해 주세요" else "고객 문 앞에 두고 사진으로 배달을 완료해 주세요",
            NoticeTone.Info, icon = BcIcons.truck,
        )
        OrderStatus.COMPLETED -> NoticeCard("배달 완료", "고객에게 수령 알림을 보냈어요 · ${formatHm(o.completedAt)}", NoticeTone.Success, icon = BcIcons.checkCircle)
        OrderStatus.CANCELED -> NoticeCard("주문이 취소됐어요", if (o.splitRoom != null) "상품이 품절돼 참여자 모두에게 환불해요" else "고객이 주문을 취소했어요. 장보기를 멈춰 주세요", NoticeTone.Error, icon = BcIcons.warning)
    }
}

// ---------------- 매장 이동(ASSIGNED): 도착 안내 + 길 찾기 ----------------

/**
 * S02: 위치로 매장까지 거리를 보여 주고, 반경 안이면 장보기 시작을 권한다(알림은 ShopperOrderScreen 이 띄운다).
 * 표시일 뿐이고 장보기 시작은 [매장 도착] 버튼 → 서버 좌표 검증으로 정해진다.
 */
@Composable
private fun ArrivalCard(o: ShopperOrderDetailDto, arrival: ArrivalInfo?, actions: ShopperOrderActions) {
    BcCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                Icon(BcIcons.store, null, tint = BcColor.Primary, modifier = Modifier.size(20.dp))
                Text(o.storeName, style = BcType.body15Medium, color = BcColor.Navy, modifier = Modifier.weight(1f))
                arrival?.distanceText?.let { Text(it, style = BcType.label12, color = if (arrival.near) BcColor.SuccessText else BcColor.Primary) }
            }
            arrival?.store?.address?.let { Text(it, style = BcType.caption12, color = BcColor.Sub) }
            val guide = when {
                arrival == null -> null
                !arrival.locationAllowed -> "위치를 허용하면 매장 근처에서 알려 드려요"
                arrival.near -> "매장에 도착했어요 · 장보기를 시작할까요?"
                arrival.distanceM == null -> "현재 위치를 확인하고 있어요"
                else -> "매장 ${ARRIVAL_RADIUS_M}m 안에 들어오면 알려 드려요"
            }
            guide?.let { Text(it, style = BcType.caption12, color = if (arrival?.near == true) BcColor.SuccessText else BcColor.Text) }
            Spacer(Modifier.height(BcSpace.xs.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                BcButton("매장 길 찾기", actions.onDirectionsToStore, Modifier.weight(1f), type = BcButtonType.Secondary, leadingIcon = BcIcons.directions)
                if (arrival != null && !arrival.locationAllowed) {
                    BcButton("위치 허용", actions.onAllowLocation, Modifier.weight(1f), type = BcButtonType.Secondary, leadingIcon = BcIcons.location)
                }
            }
        }
    }
}

// ---------------- 피그마 pickingScreen: 품목별 장보기 ----------------

@Composable
private fun ShoppingChecklist(o: ShopperOrderDetailDto, actions: ShopperOrderActions, busy: Boolean, onSoldOut: (Long) -> Unit) {
    val picked = o.items.count { it.status == ItemStatus.PICKED }
    val soldOut = o.items.count { it.status == ItemStatus.SOLD_OUT }
    val pending = o.items.size - picked - soldOut
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.InfoSurface).padding(BcSpace.md.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("품목 처리 현황", style = BcType.body15Medium, color = BcColor.Navy, modifier = Modifier.weight(1f))
                Text("${picked + soldOut} / ${o.items.size}개 처리", style = BcType.label12, color = BcColor.Primary)
            }
            ProgressBar(if (o.items.isEmpty()) 0f else (picked + soldOut).toFloat() / o.items.size)
            Text(
                listOfNotNull("${picked}개 담음", "${soldOut}개 품절".takeIf { soldOut > 0 }, "${pending}개 남음".takeIf { pending > 0 }).joinToString(" · "),
                style = BcType.caption11, color = BcColor.NeutralText,
            )
        }
    }
    o.items.groupByZone { it.zone }.forEach { (zone, items) ->
        SectionHeader(zoneTitle(zone), trailing = "${items.size}개 품목")
        items.forEach { item ->
            ItemRow(
                name = item.name,
                detail = "${item.quantity}개 · ${item.price.toWon()}",
                art = ProductVisual.art(item.name),
                imageUrl = item.imageUrl,
                onClick = { actions.onProduct(item.productId) },
                badge = when (item.status) {
                    ItemStatus.PICKED -> BadgeState.Packed
                    ItemStatus.SOLD_OUT -> BadgeState.OutOfStock
                    ItemStatus.PENDING -> BadgeState.Searching
                },
                actions = if (item.status == ItemStatus.PENDING) {
                    {
                        Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                            BcButton("담음", { actions.onPick(item.orderItemId) }, Modifier.weight(1f), enabled = !busy)
                            BcButton("품절", { onSoldOut(item.orderItemId) }, Modifier.weight(1f), type = BcButtonType.Secondary, enabled = !busy)
                        }
                    }
                } else null,
            )
        }
    }
}

@Composable
private fun ProgressBar(fraction: Float) {
    Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(BcColor.Background)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(8.dp).clip(CircleShape).background(BcColor.Primary))
    }
}

/** 피그마 pickingOutOfStockConfirmScreen. 확인 전까지 서버에 아무것도 보내지 않는다. */
@Composable
private fun SoldOutConfirmSheet(item: ShopperOrderItemDto, split: ShopperSplitRoomDto?, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val shortName = item.name.substringBefore(' ')
    BcBottomSheet(onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
            Icon(BcIcons.warning, null, tint = BcColor.Error, modifier = Modifier.size(24.dp))
            Text("${withObjectParticle(shortName)} 품절 처리할까요?", style = BcType.title20, color = BcColor.Navy)
        }
        Text("${withObjectParticle(item.name)} 주문에서 제외해요.", style = BcType.body14Regular, color = BcColor.Text)
        Text(
            split?.let { room ->
                val buyers = room.orders.count { o -> o.items.any { it.productId == item.productId } }
                if (room.products.size == 1) "참여자 ${room.orders.size}명의 주문을 모두 취소하고 결제 금액을 전부 환불해요."
                else "이 상품을 고른 참여자 ${buyers}명에게 상품 금액을 환불해요. 이 상품만 고른 주문은 취소되고 전부 환불돼요."
            }
                ?: "고객에게 알리고 ${(item.price * item.quantity).toWon()}을 자동 환불해요.",
            style = BcType.caption12, color = BcColor.Sub)
        BcButton("품절 처리", onConfirm, Modifier.fillMaxWidth())
        BcButton("계속 찾기", onDismiss, Modifier.fillMaxWidth(), type = BcButtonType.Text)
    }
}

// ---------------- 수락 전·배송·완료 단계의 품목 / 금액 / 배송지 ----------------

@Composable
private fun ItemsReadOnly(o: ShopperOrderDetailDto, onProduct: (Long) -> Unit) {
    SectionHeader("주문 품목 ${o.items.size}개")
    o.items.groupByZone { it.zone }.forEach { (zone, items) ->
        Text(zoneTitle(zone), style = BcType.label12, color = BcColor.Sub)
        items.forEach { item ->
            ItemRow(
                name = item.name,
                detail = "${item.quantity}개 · ${item.price.toWon()}",
                art = ProductVisual.art(item.name),
                imageUrl = item.imageUrl,
                onClick = { onProduct(item.productId) },
                badge = when {
                    item.status == ItemStatus.PICKED -> BadgeState.Packed
                    item.status == ItemStatus.SOLD_OUT -> BadgeState.OutOfStock
                    o.status == OrderStatus.ASSIGNED || o.status == OrderStatus.PLACED -> BadgeState.Waiting
                    else -> null
                },
            )
        }
    }
    if (o.status.step < OrderStatus.PAID.step && o.status != OrderStatus.CANCELED) {
        AmountLine("상품 금액", o.itemsAmount.toWon(), emphasize = true)
    }
}

/** 결제 이후 금액. 전부 서버 값 표시. */
@Composable
private fun AmountBox(o: ShopperOrderDetailDto) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(BcRadius.card.dp)).background(BcColor.Surface).padding(BcSpace.md.dp)) {
        AmountLine("상품 금액", o.itemsAmount.toWon())
        if (o.refundAmount > 0) AmountLine("품절 환불", "−${o.refundAmount.toWon()}", valueColor = BcColor.ErrorText, labelColor = BcColor.ErrorText)
        o.paidAmount?.let { AmountLine("결제 금액", it.toWon(), emphasize = true) }
    }
}

/** 소분 구매: 묶음을 사서 누구에게 무엇을 몇 개씩 나누는지. */
@Composable
private fun SplitShareCard(room: ShopperSplitRoomDto) {
    BcCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
            Text("소분 구매 · ${room.title}", style = BcType.label12, color = BcColor.Primary)
            val single = room.products.singleOrNull()
            if (single != null) Text("1묶음을 사서 ${single.bundleCount}개를 나눠 담아요", style = BcType.body15Medium, color = BcColor.Navy)
            else {
                Text("상품마다 1묶음을 사서 나눠 담아요", style = BcType.body15Medium, color = BcColor.Navy)
                room.products.forEach { Text("${it.productName} · ${it.bundleCount}개로 나누기", style = BcType.caption12, color = BcColor.Sub) }
            }
            room.orders.forEach {
                Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("${it.customerName} 님", style = BcType.body14Medium, color = BcColor.Text)
                        Text(it.address, style = BcType.caption12, color = BcColor.Sub)
                        if (single == null) it.items.forEach { item ->
                            Text("${item.productName} · ${item.quantity}개", style = BcType.body14Regular, color = BcColor.Primary)
                        }
                    }
                    Text("${it.items.sumOf { item -> item.quantity }}개", style = BcType.body14Medium, color = BcColor.Primary)
                }
            }
        }
    }
}

/** 피그마 receiptPaidScreen 의 배송지 카드 형태(문 앞 배송). */
@Composable
private fun DestinationCard(o: ShopperOrderDetailDto, onCall: () -> Unit, onDirections: () -> Unit) {
    BcCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                Icon(BcIcons.truck, null, tint = BcColor.Primary, modifier = Modifier.size(20.dp))
                Text("문 앞 배송", style = BcType.body15Medium, color = BcColor.Navy, modifier = Modifier.weight(1f))
                Text("고객 ${o.customerName}님", style = BcType.caption12, color = BcColor.Sub)
            }
            o.address?.let { Text(it, style = BcType.body14Regular, color = BcColor.Text) }
            o.requestNote?.let { Text("요청사항 · $it", style = BcType.caption12, color = BcColor.Primary) }
            // 수락 전에는 고객 연락처를 보여 주지 않는다.
            val canCall = o.customerPhone != null && o.status != OrderStatus.PLACED && o.status != OrderStatus.COMPLETED && o.status != OrderStatus.CANCELED
            // 배송지 길 찾기는 결제를 마치고 배송할 때만(F18).
            val canNavigate = o.address != null && (o.status == OrderStatus.PAID || o.status == OrderStatus.DELIVERING)
            if (canCall || canNavigate) {
                Spacer(Modifier.height(BcSpace.xs.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
                    if (canNavigate) BcButton("배송지 길 찾기", onDirections, Modifier.weight(1f), type = BcButtonType.Secondary, leadingIcon = BcIcons.directions)
                    if (canCall) BcButton("고객에게 전화", onCall, Modifier.weight(1f), type = BcButtonType.Secondary, leadingIcon = BcIcons.phone)
                }
            }
        }
    }
}

// ---------------- 하단 버튼 ----------------

@Composable
private fun BottomBar(
    o: ShopperOrderDetailDto,
    actions: ShopperOrderActions,
    onOpenReceipt: () -> Unit,
    onBack: () -> Unit,
    busy: Boolean = false,
) {
    val wide = Modifier.fillMaxWidth()
    when (o.status) {
        OrderStatus.PLACED -> BottomActionBar { BcButton(if (busy) "수락하는 중…" else "주문 수락", actions.onAccept, wide, enabled = !busy) }
        OrderStatus.ASSIGNED -> BottomActionBar {
            BcButton(if (busy) "위치 확인 중…" else "매장 도착 · 장보기 시작", actions.onArrive, wide, enabled = !busy, leadingIcon = BcIcons.location)
        }
        OrderStatus.SHOPPING -> BottomActionBar {
            // 활성화 여부도 서버 값(남은 PENDING 품목)을 그대로 반영한 표시일 뿐, 최종 판단은 서버가 한다.
            val pending = o.items.count { it.status == ItemStatus.PENDING }
            if (pending > 0) {
                BcButton("영수증 찍기", onOpenReceipt, wide, enabled = false)
            } else {
                BcButton("영수증 사진 추가", onOpenReceipt, wide)
            }
        }
        OrderStatus.PAID -> BottomActionBar {
            BcButton(if (busy) "출발 처리 중…" else "배송 출발", actions.onStartDelivery, wide, enabled = !busy, leadingIcon = BcIcons.truck)
        }
        OrderStatus.DELIVERING -> BottomActionBar {
            if (o.splitRoom != null) BcButton("배송지별로 배달하기", actions.onOpenSplitDelivery, wide, leadingIcon = BcIcons.truck)
            else BcButton(if (busy) "사진 올리는 중…" else "문 앞 사진 찍고 배달 완료", actions.onDoorDelivered, wide, enabled = !busy, leadingIcon = BcIcons.camera)
        }
        OrderStatus.COMPLETED, OrderStatus.CANCELED -> BottomActionBar { BcButton("목록으로", onBack, wide, type = BcButtonType.Secondary) }
    }
}
// ---------------- 미리보기 ----------------

private fun previewOrder(id: Long) = (FakeShopperData.myOrders + FakeShopperData.available).first { it.id == id }

@Preview(showBackground = true, heightDp = 860, name = "⑤ 장보기")
@Composable
private fun ShoppingPreview() = BigCartTheme { ShopperOrderContent(previewOrder(1024), onBack = {}) }

@Preview(showBackground = true, heightDp = 860, name = "품절 확인 시트")
@Composable
private fun SoldOutConfirmPreview() = BigCartTheme { ShopperOrderContent(previewOrder(1024), onBack = {}, initialSoldOutConfirm = 3) }

@Preview(showBackground = true, heightDp = 860, name = "수락 전")
@Composable
private fun PlacedPreview() = BigCartTheme { ShopperOrderContent(previewOrder(1025), onBack = {}) }

@Preview(showBackground = true, heightDp = 860, name = "결제 완료")
@Composable
private fun PaidPreview() = BigCartTheme { ShopperOrderContent(previewOrder(1021), onBack = {}) }

@Preview(showBackground = true, heightDp = 860, name = "매장 이동 · 도착")
@Composable
private fun AssignedNearPreview() = BigCartTheme {
    ShopperOrderContent(previewOrder(1027), onBack = {}, arrival = arrivalInfo("코스트코 대구점", 35.9110, 128.6112, locationAllowed = true))
}

@Preview(showBackground = true, heightDp = 860, name = "매장 이동 · 위치 권한 없음")
@Composable
private fun AssignedNoPermissionPreview() = BigCartTheme {
    ShopperOrderContent(previewOrder(1027), onBack = {}, arrival = arrivalInfo("코스트코 대구점", null, null, locationAllowed = false))
}

@Preview(showBackground = true, heightDp = 860, name = "배송 중")
@Composable
private fun DeliveringPreview() = BigCartTheme { ShopperOrderContent(previewOrder(1018), onBack = {}) }
