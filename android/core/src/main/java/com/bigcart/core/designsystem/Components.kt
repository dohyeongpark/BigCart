package com.bigcart.core.designsystem

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import coil3.compose.AsyncImage
import com.bigcart.core.util.deliveryLabel
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.zIndex
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Figma 디자인 시스템 컴포넌트를 Compose 로 옮긴 것.
 * 이름 = Figma 컴포넌트 이름 (Button, Chip, StatusBadge, SearchBar, TopAppBar, BottomNavigation,
 * FloatingCartBar, ProductCard, ItemRow, OrderStepper, ContentState).
 */

private val CardShape = RoundedCornerShape(BcRadius.card.dp)
private val ButtonShape = RoundedCornerShape(BcRadius.button.dp)
private val ThumbShape = RoundedCornerShape(BcRadius.thumbnail.dp)

// ---------------- Button (Primary / Secondary / Text) ----------------

/** [Success]·[Error] 는 쇼퍼 멤버십 시안의 "Request Success"(연초록) · "Request Failed"(연빨강) 버튼. */
/** Tonal = 연파랑(확인 창의 취소), Danger = 진한 빨강(확인 창의 삭제하기). */
enum class BcButtonType { Primary, Secondary, Text, Success, Error, Tonal, Danger }

@Composable
fun BcButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    type: BcButtonType = BcButtonType.Primary,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
) {
    val (bg, fg) = if (!enabled) BcColor.Surface to BcColor.NeutralText else when (type) {
        BcButtonType.Primary -> BcColor.Primary to BcColor.OnPrimary
        BcButtonType.Secondary -> BcColor.Background to BcColor.Primary
        BcButtonType.Text -> Color.Transparent to BcColor.Primary
        BcButtonType.Success -> BcColor.SuccessSurface to BcColor.SuccessText
        BcButtonType.Error -> BcColor.ErrorSurface to BcColor.ErrorText
        BcButtonType.Tonal -> BcColor.InfoSurface to BcColor.Primary
        BcButtonType.Danger -> BcColor.ErrorText to BcColor.OnPrimary
    }
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(ButtonShape)
            .background(bg)
            .then(
                if (type == BcButtonType.Secondary && enabled) Modifier.border(1.dp, BcColor.Line, ButtonShape) else Modifier,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = BcSpace.lg.dp),
        horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) Icon(leadingIcon, null, tint = fg, modifier = Modifier.size(20.dp))
        Text(label, style = BcType.body14Medium, color = fg)
    }
}

// ---------------- Chip ----------------

@Composable
fun BcChip(label: String, selected: Boolean = false, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val shape = CircleShape
    Box(modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .height(32.dp)
                .clip(shape)
                .background(if (selected) BcColor.InfoSurface else BcColor.Surface)
                .then(if (!selected && enabled) Modifier.border(1.dp, BcColor.Line, shape) else Modifier)
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = BcSpace.md.dp),
            horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected) Icon(Icons.Default.Check, null, tint = BcColor.Primary, modifier = Modifier.size(16.dp))
            Text(label, style = BcType.body14Medium, color = if (selected) BcColor.Primary else BcColor.NeutralText)
        }
    }
}

// ---------------- StatusBadge ----------------

enum class BadgeState(val label: String) { Packed("담음"), OutOfStock("품절"), Searching("찾는 중"), Waiting("대기") }

@Composable
fun StatusBadge(state: BadgeState, modifier: Modifier = Modifier, label: String = state.label) {
    val (bg, fg, icon) = when (state) {
        BadgeState.Packed -> Triple(BcColor.SuccessSurface, BcColor.SuccessText, Icons.Default.Check)
        BadgeState.OutOfStock -> Triple(BcColor.ErrorSurface, BcColor.ErrorText, Icons.Default.Close)
        BadgeState.Searching -> Triple(BcColor.InfoSurface, BcColor.Primary, Icons.Default.Search)
        BadgeState.Waiting -> Triple(BcColor.Surface, BcColor.NeutralText, Icons.Outlined.Schedule)
    }
    Row(
        modifier.height(28.dp).clip(CircleShape).background(bg).padding(horizontal = BcSpace.sm.dp),
        horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp))
        Text(label, style = BcType.label12, color = fg)
    }
}

// ---------------- SearchBar ----------------

@Composable
fun BcSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "베이글, 계란, 연어 검색",
) {
    Row(
        modifier.fillMaxWidth().height(48.dp).clip(ButtonShape).background(BcColor.Surface)
            .padding(start = BcSpace.md.dp, end = if (query.isNotEmpty()) 0.dp else BcSpace.md.dp),
        horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Search, null, tint = BcColor.Sub, modifier = Modifier.size(24.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text(placeholder, style = BcType.body14Regular, color = BcColor.Sub)
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = BcType.body14Regular.copy(color = BcColor.Text),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "지우기") { onQueryChange(""); onSearch() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Close, "지우기", tint = BcColor.Sub, modifier = Modifier.size(20.dp))
            }
        }
    }
}

// ---------------- TopAppBar ----------------

/** Layout=Store: 위치 핀과 매장명을 한 덩어리로 두고, 오른쪽은 장바구니 · 알림. */
@Composable
fun StoreTopAppBar(
    storeName: String,
    onStoreClick: () -> Unit,
    onNotifications: () -> Unit,
    hasUnread: Boolean = false,
    cartCount: Int = 0,
    onCart: () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().background(BcColor.Background).statusBarsPadding().height(56.dp).padding(horizontal = BcSpace.xs.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).clip(ButtonShape).clickable(onClick = onStoreClick, onClickLabel = "매장 변경")
                .padding(horizontal = BcSpace.sm.dp, vertical = BcSpace.xs.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
        ) {
            Icon(BcIcons.location, "매장 위치", tint = BcColor.Text, modifier = Modifier.size(24.dp))
            // 좁은 화면에서 "코스트코 대구혁신도시점"이 두 줄로 꺾이거나 잘리지 않게 글자를 줄인다.
            BasicText(
                storeName, style = BcType.title18.copy(color = BcColor.Text), maxLines = 1, overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = BcType.body14Medium.fontSize, maxFontSize = BcType.title18.fontSize),
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(BcIcons.down, "매장 변경", tint = BcColor.Sub, modifier = Modifier.size(20.dp))
        }
        CartIconButton(cartCount, onCart)
        IconBox(BcIcons.notifications, "알림함", onNotifications, badge = hasUnread)
    }
}

/**
 * Layout=Detail: ← 뒤로 + 왼쪽 정렬 제목 + 오른쪽 동작(알림·쇼퍼 모드 배지 등).
 * 피그마 TopAppBar 2·3행. [centerTitle] 은 피그마에 없는 예전 배치(로그인 등)용.
 */
@Composable
fun DetailTopAppBar(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable () -> Unit = { Spacer(Modifier.size(48.dp)) },
    containerColor: Color = BcColor.Background,
    centerTitle: Boolean = false,
    titleColor: Color = BcColor.Text,
) {
    Row(
        Modifier.fillMaxWidth().background(containerColor).statusBarsPadding().height(56.dp).padding(horizontal = BcSpace.xs.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconBox(BcIcons.back, "뒤로", onBack) else Spacer(Modifier.size(if (centerTitle) 48.dp else BcSpace.md.dp))
        Text(
            title, style = BcType.title18, color = titleColor, modifier = Modifier.weight(1f).padding(start = if (centerTitle) 0.dp else BcSpace.sm.dp),
            textAlign = if (centerTitle) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        actions()
    }
}

/** 상세 화면 오른쪽 알림 버튼(피그마 고객 상세 화면 공통). */
@Composable
fun NotificationAction(onClick: () -> Unit = {}, hasUnread: Boolean = false) =
    IconBox(BcIcons.notifications, "알림함", onClick, badge = hasUnread)

@Composable
fun IconBox(icon: ImageVector, description: String?, onClick: () -> Unit, tint: Color = BcColor.Text, badge: Boolean = false) {
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(24.dp))
        if (badge) Box(Modifier.padding(start = BcSpace.md.dp, bottom = BcSpace.md.dp).size(BcSpace.sm.dp).clip(CircleShape).background(BcColor.Accent))
    }
}

/**
 * 탭 화면(카테고리·마이) TopAppBar 오른쪽 장바구니 버튼. 카트 아이콘은 FloatingCartBar 와 같은 [BcIcons.cart],
 * 배지 색은 알림 배지와 같은 [BcColor.Accent]. [count] 는 담은 수량 합(0 이면 배지 숨김, 100 이상은 99+).
 */
@Composable
fun CartIconButton(count: Int, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick, onClickLabel = "장바구니 열기"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(BcIcons.cart, if (count > 0) "장바구니 ${count}개" else "장바구니", tint = BcColor.Text, modifier = Modifier.size(24.dp))
        if (count > 0) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = BcSpace.xs.dp, end = BcSpace.xs.dp)
                    .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                    .clip(CircleShape)
                    .background(BcColor.Accent)
                    .padding(horizontal = BcSpace.xs.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (count > 99) "99+" else count.toString(),
                    style = BcType.caption11.copy(fontWeight = FontWeight.Bold),
                    color = BcColor.OnPrimary,
                )
            }
        }
    }
}

// ---------------- BottomNavigation (Role=Customer / Shopper) ----------------

enum class CustomerTab(val label: String, val icon: ImageVector) {
    Home("홈", BcIcons.navHome),
    Category("상품 둘러보기", BcIcons.navCategory),
    AiShopping("AI 장보기", BcIcons.navAi),
    /** 피그마 2026-12-21: "주문내역" 탭 자리를 "소분 구매"가 대신한다. 주문내역은 마이 탭에서 연다. */
    GroupBuy("소분 구매", BcIcons.navGroupBuy),
    My("마이", BcIcons.navMy),
}

/** 피그마 BottomNavigation Role=Shopper. shopper 모듈 ShopperMainScreen 이 붙인다. */
enum class ShopperTab(val label: String, val icon: ImageVector) {
    Today("오늘 주문", BcIcons.store),
    /** 아직 아무도 수락하지 않은 새 주문. 수락한 뒤의 장보기·배달은 모두 "배달" 탭에서 본다. */
    NewDelivery("새 배송", BcIcons.box),
    Delivery("배달", BcIcons.truck),
    My("마이", BcIcons.person),
}

@Composable
private fun BottomNavItem(label: String, icon: ImageVector, active: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Column(
        // 하단 탭은 눌러도 리플(물결) 효과를 보이지 않는다. 선택 표시는 아이콘 배경과 색으로만 한다.
        modifier.height(NAV_PILL_HEIGHT.dp).clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick,
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp, Alignment.CenterVertically),
    ) {
        Box(
            Modifier.width(48.dp).height(28.dp).clip(CircleShape)
                .background(if (active) BcColor.InfoSurface else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, modifier = Modifier.size(24.dp), tint = if (active) BcColor.Primary else BcColor.NeutralText)
        }
        Text(label, style = BcType.caption11, color = if (active) BcColor.Primary else BcColor.Text)
    }
}

/** 떠 있는 하단 탭 바가 화면 아래를 가리는 높이. 탭 바 밑으로 지나가는 목록은 끝 여백에 이만큼 더한다. */
val LocalBottomNavInset = androidx.compose.runtime.compositionLocalOf { 0.dp }

/**
 * 화면 위에 하단 탭 바를 겹쳐 놓는 틀.
 * [contentUnderBar] 가 true 면 화면이 탭 바 밑까지 차고 [LocalBottomNavInset] 으로 가려지는 높이를 알려 준다.
 * false 면 화면을 탭 바 위에서 끝낸다(아래에 고정 버튼·입력창이 있는 화면).
 */
@Composable
fun BottomNavScaffold(
    bottomBar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    contentUnderBar: Boolean = true,
    content: @Composable () -> Unit,
) {
    // 탭 바가 유리처럼 비출 뒤 화면. 화면 배경색까지 함께 담아야 탭 바 뒤가 비어 보이지 않는다.
    val backdrop = com.kyant.backdrop.backdrops.rememberLayerBackdrop()
    androidx.compose.ui.layout.SubcomposeLayout(modifier) { constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val bars = subcompose("bar") {
            androidx.compose.runtime.CompositionLocalProvider(LocalNavBackdrop provides backdrop, content = bottomBar)
        }.map { it.measure(loose) }
        val barHeight = bars.maxOfOrNull { it.height } ?: 0
        val inset = if (contentUnderBar) barHeight.toDp() else 0.dp
        val bodies = subcompose("content") {
            Box(
                Modifier.fillMaxSize().background(BcColor.Background).layerBackdrop(backdrop)
                    .padding(bottom = if (contentUnderBar) 0.dp else barHeight.toDp()),
            ) { androidx.compose.runtime.CompositionLocalProvider(LocalBottomNavInset provides inset, content = content) }
        }.map { it.measure(constraints) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            bodies.forEach { it.place(0, 0) }
            bars.forEach { it.place(0, constraints.maxHeight - barHeight) }
        }
    }
}

/** 하단 탭 바가 비출 뒤 화면. [BottomNavScaffold] 안에서만 있고, 없으면 탭 바를 불투명하게 그린다(미리보기 등). */
private val LocalNavBackdrop = androidx.compose.runtime.staticCompositionLocalOf<com.kyant.backdrop.backdrops.LayerBackdrop?> { null }

/**
 * 리퀴드 글래스 표면: 뒤 화면을 흐리게 비추고, 가장자리에서 빛이 굴절하며, 테두리에 빛이 맺힌다.
 * [tint] 는 유리 위에 얹는 색. 굴절은 모서리가 둥근 사각형 모양([lens] = true)에서만 쓸 수 있다.
 * 흐림은 안드로이드 12, 굴절은 13 부터 된다. 그보다 낮으면 뒤 화면이 그대로 비치니 [tint] 를 거의 불투명하게 올린다.
 * 뒤 화면이 없으면(null) [fallback] 으로 그린다.
 */
@Composable
private fun Modifier.navGlass(
    shape: androidx.compose.ui.graphics.Shape,
    tint: Color,
    lens: Boolean,
    fallback: Modifier,
): Modifier = glassSurface(LocalNavBackdrop.current, shape, tint, lens, fallback)

/** 화면 안에서 떠 있는 것(장바구니 바 등)이 유리처럼 비출 뒤 화면. [rememberBcBackdrop] 로 만들고 [bcGlassSource] 로 담는다. */
class BcBackdrop internal constructor(internal val layer: com.kyant.backdrop.backdrops.LayerBackdrop)

@Composable
fun rememberBcBackdrop(): BcBackdrop {
    val layer = com.kyant.backdrop.backdrops.rememberLayerBackdrop()
    return remember(layer) { BcBackdrop(layer) }
}

/** 이 영역에 그려지는 화면을 [backdrop] 에 담는다. 유리로 그릴 것은 이 영역 밖(형제)에 둬야 한다. */
fun Modifier.bcGlassSource(backdrop: BcBackdrop): Modifier = layerBackdrop(backdrop.layer)

/** [backdrop] 을 비추는 리퀴드 글래스 표면. [backdrop] 이 없으면 [fallback] 으로 그린다. 나머지는 탭 바와 같다. */
@Composable
fun Modifier.bcGlass(
    backdrop: BcBackdrop?,
    shape: androidx.compose.ui.graphics.Shape,
    tint: Color,
    lens: Boolean = false,
    fallback: Modifier,
): Modifier = glassSurface(backdrop?.layer, shape, tint, lens, fallback)

@Composable
private fun Modifier.glassSurface(
    backdrop: com.kyant.backdrop.backdrops.LayerBackdrop?,
    shape: androidx.compose.ui.graphics.Shape,
    tint: Color,
    lens: Boolean,
    fallback: Modifier,
): Modifier {
    if (backdrop == null) return this.then(fallback)
    val canBlur = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
    val surface = if (canBlur) tint else tint.copy(alpha = 0.94f)
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            blur(BcSpace.sm.dp.toPx())
            if (lens) lens(BcSpace.md.dp.toPx(), (BcSpace.lg + BcSpace.sm).dp.toPx())
        },
        onDrawSurface = { drawRect(surface) },
    )
}

/** 떠 있는 하단 탭 바의 둘레 여백. 둘레는 비워서 밑으로 지나가는 화면이 보인다. 시스템 내비게이션 영역은 그 밖에 둔다. */
private fun Modifier.bottomNavStrip() = fillMaxWidth().navigationBarsPadding()
    .padding(start = BcSpace.lg.dp, end = BcSpace.lg.dp, top = BcSpace.xs.dp, bottom = BcSpace.md.dp)

/** 고객 탭 바만 아래 틈을 12dp 에서 4dp 로 줄여 화면 아래쪽에 더 가깝게 둔다. 제스처·내비게이션 영역은 그대로 비운다. */
private fun Modifier.customerBottomNavStrip() = fillMaxWidth().navigationBarsPadding()
    .padding(start = BcSpace.lg.dp, end = BcSpace.lg.dp, top = BcSpace.xs.dp, bottom = BcSpace.xs.dp)

/** 하단 탭 묶음 하나: [shape] 모양에 그림자를 넣어 떠 있는 것처럼 보인다. */
@Composable
private fun BottomNavPill(
    modifier: Modifier,
    shape: androidx.compose.ui.graphics.Shape = CircleShape,
    padding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(horizontal = BcSpace.sm.dp),
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Row(
        modifier
            .navGlass(
                shape, BcColor.Background.copy(alpha = 0.55f), lens = shape is androidx.compose.foundation.shape.CornerBasedShape,
                fallback = Modifier
                    .shadow(BcSpace.md.dp, shape, ambientColor = BcColor.Navy.copy(alpha = 0.15f), spotColor = BcColor.Navy.copy(alpha = 0.15f))
                    .background(BcColor.Background, shape).border(1.dp, BcColor.Line, shape),
            )
            // 둥근 바 안쪽을 누른 것이 뒤 화면으로 넘어가지 않게 받는다.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
            .height(NAV_PILL_HEIGHT.dp).padding(padding),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** 쇼퍼 탭 바 틀: 묶음 하나. */
@Composable
private fun BottomNavContainer(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Box(Modifier.bottomNavStrip()) { BottomNavPill(Modifier.fillMaxWidth(), content = content) }
}

private const val NAV_PILL_HEIGHT = 64
/** 가운데 AI 원형 버튼의 지름. */
private const val NAV_AI_SIZE = 76
/** AI 원과 그것을 감싸는 양옆 묶음 사이의 틈. */
private const val NAV_AI_GAP = 6
/** 양옆 묶음을 오목하게 파내는 원의 반지름. AI 원과 중심이 같다. */
private const val NAV_AI_CUT = NAV_AI_SIZE / 2f + NAV_AI_GAP
/** 묶음의 안쪽 끝(위·아래 모서리)에서 AI 원 중심까지의 거리. 파내는 원이 묶음 모서리를 정확히 지나게 하는 값. */
private val NAV_AI_REACH = kotlin.math.sqrt(NAV_AI_CUT * NAV_AI_CUT - (NAV_PILL_HEIGHT / 2f) * (NAV_PILL_HEIGHT / 2f))

/**
 * AI 원을 감싸는 묶음 모양: 바깥쪽 끝은 둥글고, 안쪽 끝은 AI 원을 따라 오목하게 파였다.
 * [cutOnEnd] 가 true 면 오른쪽 끝이 파이고(왼쪽 묶음), false 면 왼쪽 끝이 파인다(오른쪽 묶음).
 */
private class NavWrapShape(private val cutOnEnd: Boolean) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ): androidx.compose.ui.graphics.Outline {
        val round = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
        val square = androidx.compose.ui.geometry.CornerRadius.Zero
        val body = androidx.compose.ui.graphics.Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    0f, 0f, size.width, size.height,
                    topLeftCornerRadius = if (cutOnEnd) round else square, bottomLeftCornerRadius = if (cutOnEnd) round else square,
                    topRightCornerRadius = if (cutOnEnd) square else round, bottomRightCornerRadius = if (cutOnEnd) square else round,
                ),
            )
        }
        val reach = with(density) { NAV_AI_REACH.dp.toPx() }
        val cut = androidx.compose.ui.graphics.Path().apply {
            addOval(
                androidx.compose.ui.geometry.Rect(
                    center = androidx.compose.ui.geometry.Offset(if (cutOnEnd) size.width + reach else -reach, size.height / 2),
                    radius = with(density) { NAV_AI_CUT.dp.toPx() },
                ),
            )
        }
        return androidx.compose.ui.graphics.Outline.Generic(
            androidx.compose.ui.graphics.Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, body, cut),
        )
    }
}

/**
 * 고객 탭 바: 왼쪽 묶음(홈·상품 둘러보기) · 가운데 AI 장보기 원형 버튼 · 오른쪽 묶음(소분 구매·마이), 세 덩어리가 따로 떠 있다.
 * 양옆 묶음은 안쪽 끝이 오목해서 가운데 원을 감싼다.
 */
@Composable
fun CustomerBottomNavigation(selected: CustomerTab, onSelect: (CustomerTab) -> Unit) {
    val ai = CustomerTab.entries.indexOf(CustomerTab.AiShopping)
    // 오목하게 파인 쪽은 가운데 높이에서 가장 깊으니, 그만큼 안쪽 여백을 더 준다.
    val inner = (NAV_AI_CUT - NAV_AI_REACH).dp + BcSpace.xs.dp
    @Composable
    fun Pill(tabs: List<CustomerTab>, cutOnEnd: Boolean, modifier: Modifier) = BottomNavPill(
        modifier, remember(cutOnEnd) { NavWrapShape(cutOnEnd) },
        androidx.compose.foundation.layout.PaddingValues(start = if (cutOnEnd) BcSpace.sm.dp else inner, end = if (cutOnEnd) inner else BcSpace.sm.dp),
    ) {
        tabs.forEach { tab -> CustomerNavItem(tab, tab == selected, { onSelect(tab) }, Modifier.weight(1f)) }
    }
    // 묶음의 안쪽 모서리가 AI 원의 위·아래를 감싸도록, 원이 차지한 네모 안으로 조금 겹쳐 놓는다.
    val overlap = (NAV_AI_REACH - NAV_AI_SIZE / 2f).dp
    Row(Modifier.customerBottomNavStrip(), horizontalArrangement = Arrangement.spacedBy(overlap), verticalAlignment = Alignment.CenterVertically) {
        Pill(CustomerTab.entries.take(ai), cutOnEnd = true, Modifier.weight(1f))
        // 겹친 자리에서도 원이 먼저 눌리게 위에 둔다.
        Box(Modifier.zIndex(1f)) { CustomerAiNavButton(selected == CustomerTab.AiShopping) { onSelect(CustomerTab.AiShopping) } }
        Pill(CustomerTab.entries.drop(ai + 1), cutOnEnd = false, Modifier.weight(1f))
    }
}

/** 가운데 AI 장보기 버튼: 양옆 묶음보다 큰 파란 원 안에 아이콘과 이름을 넣는다. 선택하면 남색으로 바뀐다. */
@Composable
private fun CustomerAiNavButton(active: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.size(NAV_AI_SIZE.dp)
            .navGlass(
                CircleShape, (if (active) BcColor.Navy else BcColor.Primary).copy(alpha = 0.78f), lens = true,
                fallback = Modifier
                    .shadow(BcSpace.md.dp, CircleShape, ambientColor = BcColor.Primary, spotColor = BcColor.Primary)
                    .background(if (active) BcColor.Navy else BcColor.Primary, CircleShape),
            )
            .clip(CircleShape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = BcSpace.sm.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp, Alignment.CenterVertically),
    ) {
        Icon(CustomerTab.AiShopping.icon, null, modifier = Modifier.size(24.dp), tint = BcColor.OnPrimary)
        // 기기 글자 크기를 키워도 원 밖으로 넘치지 않게, 넘칠 때만 글자를 줄인다.
        Text(
            CustomerTab.AiShopping.label,
            style = BcType.caption11.copy(fontWeight = FontWeight.Bold),
            color = BcColor.OnPrimary,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = BcType.caption11.fontSize, stepSize = 0.5.sp),
        )
    }
}

/** 고객 탭 하나. 선택하면 배경 없이 아이콘과 굵은 글자만 파란색이 된다. 눌러도 리플은 없다. */
@Composable
private fun CustomerNavItem(tab: CustomerTab, active: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val color = if (active) BcColor.Primary else BcColor.NeutralText
    Column(
        modifier.fillMaxHeight().clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick,
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp, Alignment.CenterVertically),
    ) {
        Icon(tab.icon, null, modifier = Modifier.size(24.dp), tint = color)
        // 기기 글자 크기를 키우면 "상품 둘러보기" 가 탭 폭을 넘는다. 넘칠 때만 글자를 줄여 한 줄로 다 보이게 한다.
        Text(
            tab.label,
            style = if (active) BcType.caption11.copy(fontWeight = FontWeight.Bold) else BcType.caption11,
            color = color,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = BcType.caption11.fontSize, stepSize = 0.5.sp),
        )
    }
}

@Composable
fun ShopperBottomNavigation(selected: ShopperTab, onSelect: (ShopperTab) -> Unit) = BottomNavContainer {
    ShopperTab.entries.forEach { tab -> BottomNavItem(tab.label, tab.icon, tab == selected, { onSelect(tab) }, Modifier.weight(1f)) }
}

// ---------------- FloatingCartBar ----------------

/**
 * 피그마 FloatingCartBar: 카트 아이콘 · "장바구니 4개" · 금액 · →.
 * [amountText] 는 서버 견적(quote) 값만 넣는다(AI 장보기는 카탈로그 가격 합계). null 이면 금액 칸을 비운다.
 * [title]·[countText] 로 AI 장보기의 "장바구니 확인 0개" 를, [trailingIcon] 으로 ∧/∨ 를 바꾼다.
 */
@Composable
fun FloatingCartBar(
    count: Int,
    amountText: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    updating: Boolean = false,
    title: String = "장바구니 ${count}개",
    countText: String? = null,
    trailingIcon: ImageVector = BcIcons.arrow,
    onTrailingClick: (() -> Unit)? = null,
    // 뒤 화면을 넘기면 반투명 유리로, 없으면 불투명하게 그린다.
    backdrop: BcBackdrop? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .bcGlass(
                backdrop, CardShape, BcColor.Navy.copy(alpha = 0.72f), lens = true,
                fallback = Modifier
                    .shadow(20.dp, CardShape, ambientColor = BcColor.Navy.copy(alpha = 0.15f), spotColor = BcColor.Navy.copy(alpha = 0.15f))
                    .background(BcColor.Navy, CardShape),
            )
            .clip(CardShape)
            .clickable(onClick = onClick)
            .padding(start = BcSpace.lg.dp, end = BcSpace.xs.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Icon(BcIcons.cart, null, tint = BcColor.OnPrimary, modifier = Modifier.size(24.dp))
        Text(title, style = BcType.body14Medium, color = BcColor.OnPrimary)
        if (countText != null) Text(countText, style = BcType.label12, color = BcColor.OnPrimary)
        Spacer(Modifier.weight(1f))
        if (updating) CircularProgressIndicator(Modifier.size(16.dp), color = BcColor.OnPrimary, strokeWidth = 2.dp)
        if (amountText != null) Text(amountText, style = BcType.body15Medium, color = BcColor.OnPrimary)
        Box(
            Modifier.size(48.dp).clip(CircleShape).then(if (onTrailingClick != null) Modifier.clickable(onClick = onTrailingClick) else Modifier),
            contentAlignment = Alignment.Center,
        ) { Icon(trailingIcon, null, tint = BcColor.OnPrimary, modifier = Modifier.size(24.dp)) }
    }
}

// ---------------- 상품 썸네일 (피그마: 파스텔 배경 + 흰 원 + 선 아이콘) ----------------

/**
 * [inCircle] 이 true 면 피그마 ProductCard·ItemRow 처럼 흰 원 안에 아이콘을 둔다.
 * false 면 AI 장보기 후보 행처럼 파스텔 사각에 아이콘만 둔다.
 */
@Composable
fun ProductThumb(
    art: ProductArt,
    modifier: Modifier = Modifier,
    iconSize: Int = 24,
    inCircle: Boolean = true,
    imageUrl: String? = null,
) {
    // 서버 imageUrl(외부 쇼핑몰 주소)이 있으면 사진을 띄우고, 불러오는 중·실패·주소 없음이면 아이콘 그림을 그대로 둔다.
    // 미리보기·스냅샷(LocalInspectionMode)에서는 네트워크를 쓰지 않고 아이콘만 그린다.
    val url = imageUrl?.takeIf { it.isNotBlank() && !LocalInspectionMode.current }
    var loaded by remember(url) { mutableStateOf(false) }
    Box(modifier.clip(ThumbShape).background(if (loaded) BcColor.Background else art.background), contentAlignment = Alignment.Center) {
        if (!loaded) ProductThumbIcon(art, iconSize, inCircle)
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                // 상품 사진은 흰 배경 누끼가 많아 잘리지 않게 Fit 으로 둔다.
                contentScale = ContentScale.Fit,
                modifier = Modifier.matchParentSize(),
                onSuccess = { loaded = true },
                onError = { loaded = false },
            )
        }
    }
}

@Composable
private fun ProductThumbIcon(art: ProductArt, iconSize: Int, inCircle: Boolean) {
    run {
        if (inCircle) {
            // 가로로 긴 썸네일에서도 원이 찌그러지지 않게 높이 기준 정사각형으로 둔다.
            Box(Modifier.fillMaxHeight(0.66f).aspectRatio(1f).clip(CircleShape).background(BcColor.Background), contentAlignment = Alignment.Center) {
                Icon(art.icon, null, tint = BcColor.Navy, modifier = Modifier.size(iconSize.dp))
            }
        } else {
            Icon(art.icon, null, tint = BcColor.Navy, modifier = Modifier.size(iconSize.dp))
        }
    }
}

// ---------------- ProductCard (Grid / List) ----------------

/**
 * 피그마 ProductCard Grid: 테두리 카드 + 썸네일 + 이름 · 가격 · 누적 주문.
 * [onAdd] 가 없으면(홈) 담기 버튼 없이, 있으면(카테고리 카드 보기) 썸네일 오른쪽 아래에 떠 있는 담기 버튼을 둔다.
 * [thumbRatio] 는 썸네일의 가로÷세로. 카테고리 카드 보기는 1(정사각형)로 사진을 크게 보여 준다.
 */
@Composable
fun ProductCardGrid(
    name: String,
    priceText: String,
    orderCountText: String?,
    art: ProductArt,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    imageUrl: String? = null,
    onAdd: (() -> Unit)? = null,
    added: Boolean = false,
    thumbRatio: Float = 1.4f,
) {
    Column(
        modifier.clip(CardShape).background(BcColor.Background).border(1.dp, BcColor.Line, CardShape)
            .clickable(onClick = onClick).padding(BcSpace.sm.dp),
    ) {
        Box {
            ProductThumb(art, Modifier.fillMaxWidth().aspectRatio(thumbRatio), iconSize = 36, imageUrl = imageUrl)
            if (onAdd != null) AddCartButton(added, onAdd, Modifier.align(Alignment.BottomEnd), floating = true)
        }
        Spacer(Modifier.height(BcSpace.sm.dp))
        Text(name, style = BcType.body14Medium, color = BcColor.Text, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
        Text(priceText, style = BcType.body15Regular, color = BcColor.Text)
        if (orderCountText != null) Text(orderCountText, style = BcType.caption11, color = BcColor.Sub)
    }
}

/**
 * 피그마 ProductCard List: 썸네일 · 이름/가격/누적 · 카트 담기 버튼.
 * 장바구니가 아닌 곳에 담을 때(소분 구매 상품 추가)는 [addIcon]·[addLabel] 을 바꾼다.
 * [nameMaxLines] 는 이름 끝의 묶음 규격까지 보여야 하는 화면에서 늘린다.
 */
@Composable
fun ProductCardList(
    name: String,
    priceText: String,
    orderCountText: String?,
    art: ProductArt,
    onClick: () -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
    added: Boolean = false,
    imageUrl: String? = null,
    nameMaxLines: Int = 2,
    addIcon: ImageVector = BcIcons.addCart,
    addLabel: String = "장바구니 담기",
) {
    Row(
        modifier.fillMaxWidth().clip(CardShape).background(BcColor.Background).border(1.dp, BcColor.Line, CardShape)
            .clickable(onClick = onClick).padding(BcSpace.sm.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        ProductThumb(art, Modifier.size(76.dp), iconSize = 28, imageUrl = imageUrl)
        Column(Modifier.weight(1f)) {
            Text(name, style = BcType.body14Medium, color = BcColor.Text, maxLines = nameMaxLines, overflow = TextOverflow.Ellipsis)
            Text(priceText, style = BcType.body15Regular, color = BcColor.Text)
            if (orderCountText != null) Text(orderCountText, style = BcType.caption11, color = BcColor.Sub)
        }
        AddCartButton(added, onAdd, icon = addIcon, label = addLabel)
    }
}

/**
 * 담기 버튼: 연파랑 원 + 카트 담기, 담은 뒤에는 연초록 + 체크. 보이는 원은 36dp 이고 누르는 영역은 48dp 다.
 * [floating] 이면 사진 위에 띄우는 모양(흰 바탕 + 그림자)으로 그린다.
 */
@Composable
fun AddCartButton(
    added: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = BcIcons.addCart,
    label: String = "장바구니 담기",
    floating: Boolean = false,
) {
    val description = if (added) "담음" else label
    val fill = when {
        added -> BcColor.SuccessSurface
        floating -> BcColor.Background
        else -> BcColor.InfoSurface
    }
    Box(modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = description, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(36.dp).then(if (floating) Modifier.shadow(4.dp, CircleShape) else Modifier).background(fill, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (added) BcIcons.check else icon, description, tint = if (added) BcColor.SuccessText else BcColor.Primary, modifier = Modifier.size(20.dp))
        }
    }
}

// ---------------- ItemRow (Usage=Order / Picking) ----------------

/**
 * 피그마 ItemRow: 품목마다 테두리 카드. 품절도 이름은 그대로 두고 배지로만 알린다.
 * 상품명은 규격까지 봐야 물건을 고를 수 있어서 자르지 않고 줄을 바꿔 끝까지 보여 준다.
 * [actions] 는 쇼퍼 장보기의 "담음 / 품절" 버튼처럼 카드 아래쪽에 붙는 영역.
 * [onClick] 은 사진·이름 줄에만 걸어 [actions] 버튼 옆을 잘못 눌러도 화면이 넘어가지 않게 한다.
 */
@Composable
fun ItemRow(
    name: String,
    detail: String,
    art: ProductArt,
    badge: BadgeState?,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null,
    imageUrl: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val thumb = if (badge == BadgeState.OutOfStock) art.copy(background = BcColor.ErrorSurface) else art
    Column(
        modifier.fillMaxWidth().clip(CardShape).background(BcColor.Background).border(1.dp, BcColor.Line, CardShape).padding(BcSpace.md.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        Row(
            if (onClick != null) Modifier.clip(ThumbShape).clickable(onClickLabel = "상품 상세 보기", onClick = onClick) else Modifier,
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        ) {
            ProductThumb(thumb, Modifier.size(48.dp), iconSize = 20, imageUrl = imageUrl)
            Column(Modifier.weight(1f)) {
                Text(name, style = BcType.body15Regular, color = BcColor.Text)
                Text(detail, style = BcType.caption12, color = BcColor.Sub)
            }
            when {
                trailing != null -> trailing()
                badge != null -> StatusBadge(badge, Modifier.width(96.dp))
            }
        }
        if (actions != null) actions()
    }
}

// ---------------- OrderStepper (6단계) ----------------

/**
 * 피그마 OrderStepper: 흰 카드 안 제목(현재 단계) + "n / 6" + 번호 원 6개.
 * 지난 단계 = 연파랑 원 + 체크, 현재 = 파랑 원 + 흰 숫자, 남은 단계 = 회색 원 + 숫자.
 * 서버 status 를 그대로 표시한다. [currentStep] 은 0~5, [labels] 는 6개.
 */
@Composable
fun OrderStepper(labels: List<String>, currentStep: Int, modifier: Modifier = Modifier, title: String? = labels.getOrNull(currentStep)) {
    Column(
        modifier.fillMaxWidth().clip(CardShape).background(BcColor.Background).border(1.dp, BcColor.Line, CardShape)
            .padding(horizontal = BcSpace.sm.dp, vertical = BcSpace.md.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = BcSpace.xs.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title.orEmpty(), style = BcType.title20, color = BcColor.Navy, modifier = Modifier.weight(1f))
            Text("${currentStep + 1} / ${labels.size}", style = BcType.caption12, color = BcColor.Sub)
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i, label ->
                val current = i == currentStep
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
                    Box(
                        Modifier.size(24.dp).clip(CircleShape).background(
                            when {
                                current -> BcColor.Primary
                                i < currentStep -> BcColor.InfoSurface
                                else -> BcColor.Surface
                            },
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (i < currentStep) {
                            Icon(BcIcons.check, null, tint = BcColor.Primary, modifier = Modifier.size(16.dp))
                        } else {
                            Text("${i + 1}", style = BcType.label12, color = if (current) BcColor.OnPrimary else BcColor.NeutralText)
                        }
                    }
                    Text(
                        label, style = BcType.caption11, maxLines = 1,
                        color = when {
                            current -> BcColor.Primary
                            i < currentStep -> BcColor.Text
                            else -> BcColor.NeutralText
                        },
                    )
                }
            }
        }
    }
}

// ---------------- 카드 / 섹션 / 상태 ----------------

/** 고객이 고른 배송 날짜와 희망 시간 한 줄. 값이 없으면 아무것도 그리지 않는다. */
@Composable
fun DeliveryTimeLine(date: String?, time: String?, modifier: Modifier = Modifier, compact: Boolean = false) {
    val label = deliveryLabel(date, time) ?: return
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
        // compact: 목록 카드용. 다른 줄과 같은 작은 글자에 본문 색으로 적는다.
        val color = if (compact) BcColor.Text else BcColor.Primary
        Icon(BcIcons.clock, null, tint = color, modifier = Modifier.size(16.dp))
        Text(label, style = if (compact) BcType.caption12 else BcType.body14Medium, color = color)
    }
}

@Composable
fun BcCard(modifier: Modifier = Modifier, background: Color = BcColor.Background, bordered: Boolean = true, content: @Composable () -> Unit) {
    Box(
        modifier.clip(CardShape).background(background)
            .then(if (bordered) Modifier.border(1.dp, BcColor.Line, CardShape) else Modifier)
            .padding(BcSpace.lg.dp),
    ) { content() }
}

/** 상태 안내 카드의 색 조합. 피그마: 접수=Info, 도착·결제 완료=Success, 품절 취소·불일치=Error, 일반 안내=Neutral. */
enum class NoticeTone(val background: Color, val title: Color, val body: Color) {
    Info(BcColor.InfoSurface, BcColor.Primary, BcColor.NeutralText),
    Success(BcColor.SuccessSurface, BcColor.SuccessText, BcColor.NeutralText),
    Error(BcColor.ErrorSurface, BcColor.ErrorText, BcColor.NeutralText),
    Neutral(BcColor.Surface, BcColor.Text, BcColor.NeutralText),
}

/**
 * 피그마 화면 곳곳의 둥근 안내 카드(“주문을 접수했어요”, “코스트코 대구점에 도착했어요”, “태그하기 전에 확인해요” 등).
 * [large] 면 제목을 title20 으로(주문 상세 상단 배너), 아니면 body15Medium.
 */
@Composable
fun NoticeCard(
    title: String,
    body: String? = null,
    tone: NoticeTone = NoticeTone.Info,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    large: Boolean = false,
    content: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().clip(CardShape).background(tone.background).padding(BcSpace.md.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
            if (icon != null) Icon(icon, null, tint = tone.title, modifier = Modifier.size(if (large) 24.dp else 20.dp))
            Text(title, style = if (large) BcType.title20 else BcType.body15Medium, color = tone.title)
        }
        if (body != null) Text(body, style = if (large) BcType.body14Regular else BcType.caption12, color = tone.body)
        if (content != null) content()
    }
}

/** 쇼퍼 멤버십 시안 StatusNotice 의 네 종류. 제목 색만 다르고 설명은 모두 [BcColor.Text]. */
enum class StatusNoticeKind(val background: Color, val title: Color) {
    Info(BcColor.InfoSurface, BcColor.Navy),
    Success(BcColor.SuccessSurface, BcColor.SuccessText),
    Warning(BcColor.AmberSurface, BcColor.AmberText),
    Error(BcColor.ErrorSurface, BcColor.ErrorText),
}

/** 쇼퍼 멤버십 시안 StatusNotice: 연한 바탕 둥근 상자 + 14 굵은 제목 + 12 설명. 아이콘 없음. */
@Composable
fun StatusNotice(kind: StatusNoticeKind, title: String, description: String?, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().clip(ButtonShape).background(kind.background).padding(BcSpace.md.dp),
        verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
    ) {
        Text(title, style = BcType.label14, color = kind.title)
        if (description != null) Text(description, style = BcType.caption12, color = BcColor.Text)
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, trailing: String? = null, onTrailing: (() -> Unit)? = null, style: TextStyle = BcType.title18) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = style, color = BcColor.Navy, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Text(
                trailing, style = BcType.caption12, color = BcColor.Sub,
                modifier = if (onTrailing != null) Modifier.clickable(onClick = onTrailing) else Modifier,
            )
        }
    }
}

@Composable
fun AmountLine(label: String, value: String, modifier: Modifier = Modifier, emphasize: Boolean = false, valueColor: Color = BcColor.Text, labelColor: Color = BcColor.Sub) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = if (emphasize) BcType.body15Medium else BcType.caption12, color = if (emphasize) BcColor.Navy else labelColor)
        Text(value, style = if (emphasize) BcType.title18 else BcType.caption12, color = if (emphasize) BcColor.Navy else valueColor)
    }
}

/**
 * 피그마 ContentState (Empty / Error): 원 아이콘 + 제목 + 설명 + Primary 버튼.
 * 경고 아이콘이면 오류 색(연빨강 원)으로 그린다.
 */
@Composable
fun ContentState(
    icon: ImageVector,
    title: String,
    body: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    error: Boolean = icon == BcIcons.warning,
) {
    Column(
        modifier.fillMaxSize().padding(BcSpace.xxl.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp, Alignment.CenterVertically),
    ) {
        ContentStateBody(icon, title, body, actionLabel, onAction, error)
    }
}

/** ContentState 를 테두리 카드 안에 그린다(AI 장보기 오류 카드). */
@Composable
fun ContentStateCard(
    icon: ImageVector,
    title: String,
    body: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    error: Boolean = icon == BcIcons.warning,
) {
    Column(
        modifier.fillMaxWidth().clip(CardShape).background(BcColor.Background).border(1.dp, BcColor.Line, CardShape).padding(BcSpace.lg.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        ContentStateBody(icon, title, body, actionLabel, onAction, error)
    }
}

@Composable
private fun ContentStateBody(icon: ImageVector, title: String, body: String?, actionLabel: String?, onAction: (() -> Unit)?, error: Boolean) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(if (error) BcColor.ErrorSurface else BcColor.InfoSurface),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = if (error) BcColor.ErrorText else BcColor.Primary, modifier = Modifier.size(24.dp)) }
    Text(title, style = BcType.title18, color = BcColor.Text, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    if (body != null) Text(body, style = BcType.body14Regular, color = BcColor.Sub, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    if (actionLabel != null && onAction != null) {
        BcButton(actionLabel, onAction, Modifier.width(144.dp))
    }
}

/** 피그마 ContentState Loading: 회색 막대 스켈레톤 카드. */
@Composable
fun SkeletonCard(modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().clip(CardShape).background(BcColor.Background).border(1.dp, BcColor.Line, CardShape).padding(BcSpace.xxl.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(60.dp).clip(ButtonShape).background(BcColor.Surface))
        Spacer(Modifier.height(BcSpace.xs.dp))
        Box(Modifier.fillMaxWidth(0.66f).height(16.dp).clip(CircleShape).background(BcColor.Surface))
        Box(Modifier.fillMaxWidth(0.9f).height(16.dp).clip(CircleShape).background(BcColor.Surface))
        Spacer(Modifier.height(BcSpace.xs.dp))
        Box(Modifier.width(144.dp).height(40.dp).clip(ButtonShape).background(BcColor.Surface))
    }
}

/** 화면 하단 고정 영역(버튼 바). 피그마는 구분선 없이 흰 바탕 위 버튼. [bottom] 은 버튼 아래 여백(BcSpace 값). */
@Composable
fun BottomActionBar(bottom: Int = BcSpace.md, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxWidth().background(BcColor.Background).navigationBarsPadding()
            .padding(start = BcSpace.lg.dp, end = BcSpace.lg.dp, top = BcSpace.md.dp, bottom = bottom.dp),
    ) { content() }
}

// ---------------- BottomSheet ----------------

/**
 * 피그마 BottomSheet: 딤(Scrim) 위에 위쪽만 둥근 흰 시트 + 손잡이.
 * Material ModalBottomSheet 대신 화면 위에 겹쳐 그리는 정적 시트(미리보기·스냅샷에서도 그대로 보인다).
 */
@Composable
fun BcBottomSheet(onDismiss: () -> Unit, modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    // 시스템 뒤로 가기는 화면이 아니라 시트만 닫는다(없으면 시트가 열린 채 앱이 꺼진다).
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    Box(
        Modifier.fillMaxSize().background(BcColor.Scrim).clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss,
        ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier.fillMaxWidth()
                .clip(RoundedCornerShape(topStart = BcRadius.card.dp, topEnd = BcRadius.card.dp))
                .background(BcColor.Background)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.md.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).width(32.dp).height(4.dp).clip(CircleShape).background(BcColor.Line))
            content()
        }
    }
}

/** 바텀시트 결과 머리(원 아이콘 + 제목 + 설명), 피그마 "배달 인증 완료" 시트. */
@Composable
fun SheetResultHeader(icon: ImageVector, title: String, body: String?, tone: NoticeTone = NoticeTone.Success) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp)) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(tone.background), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tone.title, modifier = Modifier.size(24.dp))
        }
        Text(title, style = BcType.title20, color = BcColor.Text)
        if (body != null) Text(body, style = BcType.body14Regular, color = BcColor.Sub)
    }
}

/**
 * 눌러서 값을 고르는 칸. 값이 없으면 왼쪽에 안내 글, 있으면 고른 값을 본문 색으로 보여 주고 오른쪽에 펼침 표시를 둔다.
 * [enabled] 가 false 면 회색 바탕·흐린 글자이고 펼침 표시와 누름 효과가 없다. [reason] 은 칸 아래 짧은 이유.
 */
@Composable
fun BcSelectField(
    value: String?,
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    reason: String? = null,
) {
    val shape = RoundedCornerShape(BcRadius.button.dp)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape)
                .background(if (enabled) BcColor.Background else BcColor.Surface)
                .then(if (enabled) Modifier.border(1.dp, BcColor.Line, shape) else Modifier)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = BcSpace.lg.dp, vertical = BcSpace.sm.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
        ) {
            Text(
                value ?: placeholder,
                style = BcType.body15Regular,
                color = when {
                    !enabled -> BcColor.NeutralText
                    value == null -> BcColor.Sub
                    else -> BcColor.Text
                },
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (enabled) Icon(BcIcons.chevron, null, tint = BcColor.Sub, modifier = Modifier.size(24.dp))
        }
        if (!enabled && reason != null) Text(reason, style = BcType.caption12, color = BcColor.Sub)
    }
}

/** 주문서 카드 두 가지. Active 는 흰 바탕 + 1dp 테두리, Disabled 는 회색 바탕. */
@Composable
fun BcChoiceCard(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(BcRadius.card.dp)
    Box(
        modifier.fillMaxWidth().clip(shape)
            .background(if (enabled) BcColor.Background else BcColor.Surface)
            .then(if (enabled) Modifier.border(1.dp, BcColor.Line, shape) else Modifier)
            .padding(BcSpace.lg.dp),
    ) { content() }
}

// ---------------- 입력칸 ----------------

/** Figma 토큰을 입힌 입력칸(라운드 button, 라인 색 테두리). 로그인·회원가입·영수증 금액 수정에서 쓴다. */
@Composable
fun BcTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    suffix: String? = null,
    isError: Boolean = false,
    supportingText: String? = null,
    /** false 면 긴 값이 가려지지 않게 줄을 바꿔 보여 준다. */
    singleLine: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, style = BcType.body14Regular) },
        singleLine = singleLine,
        textStyle = BcType.body15Regular,
        shape = RoundedCornerShape(BcRadius.button.dp),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType),
        suffix = suffix?.let { { Text(it, style = BcType.body15Regular, color = BcColor.Sub) } },
        isError = isError,
        supportingText = supportingText?.let { { Text(it, style = BcType.caption12) } },
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = BcColor.Primary,
            unfocusedBorderColor = BcColor.Line,
            focusedLabelColor = BcColor.Primary,
            unfocusedLabelColor = BcColor.Sub,
            cursorColor = BcColor.Primary,
            errorBorderColor = BcColor.Error,
            errorLabelColor = BcColor.ErrorText,
            errorSupportingTextColor = BcColor.ErrorText,
        ),
        modifier = modifier,
    )
}

/**
 * 밑줄형 입력칸(로그인 화면). 테두리 없이 아래 선만 있고, 포커스면 선이 Primary 로 두꺼워진다.
 * 값이 비어 있으면 [label] 을 회색 안내 글자로 보여 준다.
 */
@Composable
fun BcUnderlineTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: () -> Unit = {},
    isError: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val lineColor = when {
        isError -> BcColor.Error
        focused -> BcColor.Primary
        else -> BcColor.Line
    }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = BcType.body15Regular.copy(color = BcColor.Text),
        cursorBrush = SolidColor(BcColor.Primary),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(onAny = { onImeAction() }),
        modifier = modifier.onFocusChanged { focused = it.isFocused },
        decorationBox = { inner ->
            Column {
                // 글자를 가운데가 아니라 아래에 붙여서 글자와 밑줄 사이를 정확히 sm(8dp) 로 둔다.
                // 줄 높이가 22dp 라 48dp 칸 가운데에 두면 위아래가 13dp 씩 남는다.
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.BottomStart) {
                    Row(Modifier.padding(bottom = BcSpace.sm.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            if (value.isEmpty()) Text(label, style = BcType.body15Regular, color = BcColor.Disabled)
                            inner()
                        }
                        trailing?.invoke()
                    }
                }
                Box(Modifier.fillMaxWidth().height(if (focused || isError) 2.dp else 1.dp).background(lineColor))
            }
        },
    )
}

/**
 * 쇼퍼 멤버십 시안 SignupField: 위에 작은 남색 라벨, 아래 회색 바탕 48dp 입력칸(라운드 12).
 * [trailingText] 는 칸 안 오른쪽 글자("확인됨" 등). [onTrailingClick] 이 있으면 그 글자가 누를 수 있는 동작("중복 확인")이 된다.
 * [error] 는 칸 아래 빨간 안내.
 */
@Composable
fun BcFilledField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    readOnly: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    trailingText: String? = null,
    trailingColor: Color = BcColor.SuccessText,
    onTrailingClick: (() -> Unit)? = null,
    error: String? = null,
    /** 비어 있을 때 칸 안에 보이는 안내. */
    placeholder: String? = null,
    /** 있으면 칸 오른쪽 끝에 돋보기를 둔다. 돋보기나 키보드의 검색을 누르면 부른다. */
    onSearch: (() -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
        Text(label, style = BcType.caption12, color = BcColor.Navy)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            readOnly = readOnly,
            singleLine = true,
            textStyle = BcType.body14Regular.copy(color = BcColor.Text),
            cursorBrush = SolidColor(BcColor.Primary),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType, imeAction = if (onSearch != null) ImeAction.Search else imeAction),
            keyboardActions = if (onSearch != null) KeyboardActions(onSearch = { onSearch() }) else KeyboardActions.Default,
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                Row(
                    Modifier.fillMaxWidth().height(48.dp).clip(ThumbShape).background(BcColor.Surface).padding(start = BcSpace.md.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholder != null) Text(placeholder, style = BcType.body14Regular, color = BcColor.Sub)
                        inner()
                    }
                    if (onSearch != null) {
                        IconBox(BcIcons.search, "검색", onSearch)
                    } else if (trailingText != null) {
                        if (onTrailingClick != null) {
                            Box(
                                Modifier.fillMaxHeight().clickable(onClick = onTrailingClick).padding(horizontal = BcSpace.md.dp),
                                contentAlignment = Alignment.Center,
                            ) { Text(trailingText, style = BcType.label12, color = BcColor.Primary) }
                        } else {
                            Text(trailingText, style = BcType.caption11, color = trailingColor, modifier = Modifier.padding(horizontal = BcSpace.md.dp))
                        }
                    } else {
                        Spacer(Modifier.width(BcSpace.md.dp))
                    }
                }
            },
        )
        if (error != null) Text(error, style = BcType.caption12, color = BcColor.ErrorText)
    }
}

/** 동그란 체크(로그인 "자동 로그인"). 선택되면 Primary 원 + 흰 체크, 아니면 회색 테두리 원. 글자까지 눌린다. */
@Composable
fun BcCheckRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit, label: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(BcRadius.thumbnail.dp))
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
            .padding(vertical = BcSpace.xs.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Box(
            Modifier.size(20.dp).clip(CircleShape)
                .background(if (checked) BcColor.Primary else BcColor.Background)
                .border(2.dp, if (checked) BcColor.Primary else BcColor.Disabled, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(BcIcons.check, null, tint = if (checked) BcColor.OnPrimary else BcColor.Disabled, modifier = Modifier.size(12.dp))
        }
        Text(label, style = BcType.body14Regular, color = BcColor.Text)
    }
}

/** 작은 회색 글자 링크를 세로 구분선으로 잇는다(로그인 "아이디 찾기 | 비밀번호 찾기 | 회원가입"). */
@Composable
fun BcLinkRow(links: List<Pair<String, () -> Unit>>, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        links.forEachIndexed { i, (label, onClick) ->
            if (i > 0) Box(Modifier.width(1.dp).height(12.dp).background(BcColor.Line))
            Text(
                label, style = BcType.caption12, color = BcColor.Sub,
                modifier = Modifier.clip(RoundedCornerShape(BcRadius.thumbnail.dp)).clickable(onClick = onClick)
                    .padding(horizontal = BcSpace.md.dp, vertical = BcSpace.sm.dp),
            )
        }
    }
}

/**
 * 로그인 화면의 회원 종류 탭(고객 회원 | 쇼퍼 회원). 선택된 탭은 위·양옆 테두리만 있고 아래가 열려 본문과 이어지는
 * 폴더 탭 모양, 선택 안 된 탭은 회색 바탕에 아래 선만 있다.
 */
@Composable
fun BcLoginTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(52.dp)) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier.weight(1f).fillMaxHeight()
                    .background(if (on) BcColor.Background else BcColor.Surface)
                    .drawBehind {
                        val w = 1.dp.toPx()
                        if (on) {
                            drawLine(BcColor.Navy, Offset(0f, w / 2), Offset(size.width, w / 2), w)
                            drawLine(BcColor.Navy, Offset(w / 2, 0f), Offset(w / 2, size.height), w)
                            drawLine(BcColor.Navy, Offset(size.width - w / 2, 0f), Offset(size.width - w / 2, size.height), w)
                        } else {
                            drawLine(BcColor.Navy, Offset(0f, size.height - w / 2), Offset(size.width, size.height - w / 2), w)
                        }
                    }
                    .selectable(selected = on, role = Role.Tab, onClick = { onSelect(i) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = if (on) BcType.body15Medium else BcType.body15Regular, color = if (on) BcColor.Navy else BcColor.Sub)
            }
        }
    }
}

/**
 * 상단 바 아래 세부 탭(피그마 CartPurchaseTab): 선택된 칸은 연파랑 배경 + 파란 글자.
 * 고객 장바구니(일반 구매 | 소액 구매)와 쇼퍼 배달 탭(일반 구매 | 소분 구매)이 함께 쓴다.
 */
@Composable
fun BcSubTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(56.dp)) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier.weight(1f).fillMaxHeight().background(if (on) BcColor.InfoSurface else BcColor.Background)
                    .selectable(selected = on, role = Role.Tab, onClick = { onSelect(i) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = BcType.body15Medium.copy(fontWeight = FontWeight.Bold), color = if (on) BcColor.Primary else BcColor.NeutralText)
            }
        }
    }
}

/** 고객/쇼퍼 구분 배지(쇼퍼는 쇼퍼 모드 배지와 같은 연분홍 + 남색). 아이디·비밀번호 찾기 화면 제목 옆에 둔다. */
@Composable
fun BcRoleBadge(shopper: Boolean, modifier: Modifier = Modifier) {
    Text(
        if (shopper) "쇼퍼 회원" else "고객 회원",
        style = BcType.label12,
        color = if (shopper) BcColor.Navy else BcColor.Primary,
        modifier = modifier.clip(CircleShape).background(if (shopper) BcColor.PinkSurface else BcColor.InfoSurface)
            .padding(horizontal = BcSpace.md.dp, vertical = BcSpace.xs.dp),
    )
}
