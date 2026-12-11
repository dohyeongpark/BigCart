package com.bigcart.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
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

enum class BcButtonType { Primary, Secondary, Text }

@Composable
fun BcButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    type: BcButtonType = BcButtonType.Primary,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
) {
    val (bg, fg) = when {
        !enabled -> BcColor.Surface to BcColor.NeutralText
        type == BcButtonType.Primary -> BcColor.Primary to BcColor.OnPrimary
        else -> (if (type == BcButtonType.Secondary) BcColor.Background else Color.Transparent) to BcColor.Primary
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
        modifier.height(28.dp).clip(CircleShape).background(bg).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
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
        modifier.fillMaxWidth().height(48.dp).clip(ButtonShape).background(BcColor.Surface).padding(horizontal = BcSpace.md.dp),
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
            Icon(
                Icons.Default.Close, "지우기", tint = BcColor.Sub,
                modifier = Modifier.size(20.dp).clickable { onQueryChange(""); onSearch() },
            )
        }
    }
}

// ---------------- TopAppBar ----------------

/** Layout=Store: 위치 아이콘 + 매장명 ▼ + 알림. */
@Composable
fun StoreTopAppBar(storeName: String, onStoreClick: () -> Unit, onNotifications: () -> Unit, hasUnread: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().background(BcColor.Background).statusBarsPadding().height(56.dp).padding(horizontal = BcSpace.sm.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).clip(ButtonShape).clickable(onClick = onStoreClick).padding(BcSpace.sm.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
        ) {
            Icon(Icons.Outlined.LocationOn, null, tint = BcColor.Accent, modifier = Modifier.size(22.dp))
            Text(storeName, style = BcType.title18, color = BcColor.Text)
            Icon(Icons.Default.KeyboardArrowDown, "매장 변경", tint = BcColor.Sub, modifier = Modifier.size(20.dp))
        }
        IconBox(Icons.Outlined.Notifications, "알림함", onNotifications, badge = hasUnread)
    }
}

/** Layout=Detail: 뒤로 + 가운데 제목 + (선택) 동작. */
@Composable
fun DetailTopAppBar(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable () -> Unit = { Spacer(Modifier.size(48.dp)) },
    containerColor: Color = BcColor.Background,
) {
    Row(
        Modifier.fillMaxWidth().background(containerColor).statusBarsPadding().height(56.dp).padding(horizontal = BcSpace.xs.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconBox(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "뒤로", onBack) else Spacer(Modifier.size(48.dp))
        Text(title, style = BcType.title18, color = BcColor.Text, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        actions()
    }
}

@Composable
fun IconBox(icon: ImageVector, description: String?, onClick: () -> Unit, tint: Color = BcColor.Text, badge: Boolean = false) {
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(24.dp))
        if (badge) Box(Modifier.padding(start = 14.dp, bottom = 14.dp).size(7.dp).clip(CircleShape).background(BcColor.Accent))
    }
}

// ---------------- BottomNavigation (Role=Customer) ----------------

enum class CustomerTab(val label: String, val icon: ImageVector) {
    Home("홈", Icons.Outlined.Home),
    Category("카테고리", Icons.Outlined.Category),
    AiShopping("AI 장보기", Icons.Outlined.AutoAwesome),
    Orders("주문내역", Icons.AutoMirrored.Outlined.ReceiptLong),
    My("마이", Icons.Outlined.Person),
}

@Composable
fun CustomerBottomNavigation(selected: CustomerTab, onSelect: (CustomerTab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(BcColor.Background)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(BcColor.Line))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
            CustomerTab.entries.forEach { tab ->
                val active = tab == selected
                Column(
                    Modifier.weight(1f).height(62.dp).clickable { onSelect(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp, Alignment.CenterVertically),
                ) {
                    Box(
                        Modifier.width(48.dp).height(28.dp).clip(CircleShape)
                            .background(if (active) BcColor.InfoSurface else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            tab.icon, null, modifier = Modifier.size(24.dp),
                            tint = when {
                                active -> BcColor.Primary
                                tab == CustomerTab.AiShopping -> BcColor.Purple
                                else -> BcColor.NeutralText
                            },
                        )
                    }
                    Text(tab.label, style = BcType.caption11, color = if (active) BcColor.Primary else BcColor.Text)
                }
            }
        }
    }
}

// ---------------- FloatingCartBar ----------------

/**
 * 기획서 홈 하단 바: "③ 장바구니 보기 | 34,440원 주문하기".
 * [amountText] 는 서버 견적(quote) 값만 넣는다. null 이면 금액 없이 "주문하기".
 */
@Composable
fun FloatingCartBar(count: Int, amountText: String?, onClick: () -> Unit, modifier: Modifier = Modifier, updating: Boolean = false) {
    Row(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .shadow(20.dp, CardShape, ambientColor = BcColor.Navy.copy(alpha = 0.15f), spotColor = BcColor.Navy.copy(alpha = 0.15f))
            .clip(CardShape)
            .background(BcColor.Navy)
            .clickable(onClick = onClick)
            .padding(horizontal = BcSpace.md.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        Box(Modifier.size(20.dp).clip(CircleShape).background(BcColor.Accent), contentAlignment = Alignment.Center) {
            Text("$count", style = BcType.label12.copy(fontSize = 11.sp, lineHeight = 14.sp), color = BcColor.OnPrimary)
        }
        Text("장바구니 보기", style = BcType.body14Medium, color = BcColor.OnPrimary, modifier = Modifier.weight(1f))
        if (updating) {
            CircularProgressIndicator(Modifier.size(16.dp), color = BcColor.OnPrimary, strokeWidth = 2.dp)
        }
        Text(
            if (amountText != null) "$amountText 주문하기" else "주문하기",
            style = BcType.body15Medium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
            color = BcColor.OnPrimary,
        )
    }
}

// ---------------- 상품 썸네일 (기획서: 파스텔 배경 + 이모지) ----------------

@Composable
fun ProductThumb(emoji: String, background: Color, modifier: Modifier = Modifier, emojiSize: Int = 40) {
    Box(modifier.clip(ThumbShape).background(background), contentAlignment = Alignment.Center) {
        Text(emoji, fontSize = emojiSize.sp)
    }
}

// ---------------- ProductCard (Grid / List) ----------------

@Composable
fun ProductCardGrid(
    name: String,
    priceText: String,
    orderCountText: String?,
    emoji: String,
    thumbBackground: Color,
    onClick: () -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.clip(CardShape).clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
        Box {
            ProductThumb(emoji, thumbBackground, Modifier.fillMaxWidth().aspectRatio(1.1f), emojiSize = 56)
            Box(
                Modifier.align(Alignment.BottomEnd).padding(BcSpace.sm.dp).size(32.dp)
                    .shadow(2.dp, CircleShape).clip(CircleShape).background(BcColor.Background).clickable(onClick = onAdd),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Add, "장바구니 담기", tint = BcColor.Text, modifier = Modifier.size(18.dp)) }
        }
        Spacer(Modifier.height(2.dp))
        Text(name, style = BcType.body14Regular, color = BcColor.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(priceText, style = BcType.price, color = BcColor.Text)
        if (orderCountText != null) Text(orderCountText, style = BcType.caption11, color = BcColor.Primary)
    }
}

@Composable
fun ProductCardList(
    name: String,
    priceText: String,
    orderCountText: String?,
    emoji: String,
    thumbBackground: Color,
    onClick: () -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().clip(CardShape).background(BcColor.Background).border(1.dp, BcColor.Line, CardShape)
            .clickable(onClick = onClick).padding(BcSpace.sm.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BcSpace.sm.dp),
    ) {
        ProductThumb(emoji, thumbBackground, Modifier.size(76.dp), emojiSize = 36)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BcSpace.xs.dp)) {
            Text(name, style = BcType.body14Medium, color = BcColor.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(priceText, style = BcType.body15Medium, color = BcColor.Text)
            if (orderCountText != null) Text(orderCountText, style = BcType.caption11, color = BcColor.Sub)
        }
        Box(
            Modifier.size(48.dp).clip(ButtonShape).background(BcColor.InfoSurface).clickable(onClick = onAdd),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.ShoppingCart, "장바구니 담기", tint = BcColor.Primary) }
    }
}

// ---------------- ItemRow (Usage=Order) ----------------

@Composable
fun ItemRow(
    name: String,
    detail: String,
    emoji: String,
    thumbBackground: Color,
    badge: BadgeState?,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val struck = badge == BadgeState.OutOfStock
    Row(
        modifier.fillMaxWidth().padding(vertical = BcSpace.sm.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
    ) {
        ProductThumb(emoji, thumbBackground, Modifier.size(48.dp), emojiSize = 24)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                name, style = BcType.body14Medium,
                color = if (struck) BcColor.Disabled else BcColor.Text,
                textDecoration = if (struck) TextDecoration.LineThrough else null,
            )
            Text(detail, style = BcType.caption12, color = BcColor.Sub)
        }
        when {
            trailing != null -> trailing()
            badge != null -> StatusBadge(badge, label = if (badge == BadgeState.OutOfStock) "품절 · 제외" else badge.label)
        }
    }
}

// ---------------- OrderStepper (6단계) ----------------

/**
 * 서버 status 를 그대로 표시한다. [currentStep] 은 0~5, [labels] 는 6개.
 * [onDark] 가 true 면 파란 헤더 카드 안(기획서 주문 상세)에서 쓰는 흰색 버전.
 */
@Composable
fun OrderStepper(labels: List<String>, currentStep: Int, modifier: Modifier = Modifier, onDark: Boolean = false) {
    val done = if (onDark) BcColor.OnPrimary else BcColor.Primary
    val todo = if (onDark) BcColor.OnPrimary.copy(alpha = 0.35f) else BcColor.Line
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(20.dp), contentAlignment = Alignment.Center) {
            // 연결선
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                labels.indices.drop(1).forEach { i ->
                    Box(Modifier.weight(1f).height(2.dp).background(if (i <= currentStep) done else todo))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                labels.forEachIndexed { i, _ ->
                    Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) {
                        val current = i == currentStep
                        Box(
                            Modifier.size(if (current) 14.dp else 10.dp).clip(CircleShape)
                                .background(
                                    when {
                                        current -> BcColor.Accent
                                        i < currentStep -> done
                                        else -> if (onDark) BcColor.Primary else BcColor.Surface
                                    },
                                )
                                .then(if (i > currentStep) Modifier.border(2.dp, todo, CircleShape) else Modifier)
                                .then(if (current) Modifier.border(3.dp, BcColor.OnPrimary, CircleShape) else Modifier),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            labels.forEachIndexed { i, label ->
                val current = i == currentStep
                Text(
                    label,
                    modifier = Modifier.width(48.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = if (current) BcType.label12.copy(fontSize = 11.sp) else BcType.caption11,
                    color = when {
                        onDark && current -> BcColor.OnPrimary
                        onDark -> BcColor.OnPrimary.copy(alpha = 0.75f)
                        current -> BcColor.Primary
                        i < currentStep -> BcColor.Text
                        else -> BcColor.NeutralText
                    },
                )
            }
        }
    }
}

// ---------------- 카드 / 섹션 / 상태 ----------------

@Composable
fun BcCard(modifier: Modifier = Modifier, background: Color = BcColor.Background, bordered: Boolean = true, content: @Composable () -> Unit) {
    Box(
        modifier.clip(CardShape).background(background)
            .then(if (bordered) Modifier.border(1.dp, BcColor.Line, CardShape) else Modifier)
            .padding(BcSpace.lg.dp),
    ) { content() }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, trailing: String? = null, onTrailing: (() -> Unit)? = null, style: TextStyle = BcType.title18) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = style, color = BcColor.Text, modifier = Modifier.weight(1f))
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
    Row(modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = if (emphasize) BcType.body14Medium else BcType.caption12, color = if (emphasize) BcColor.Text else labelColor)
        Text(value, style = if (emphasize) BcType.title18 else BcType.caption12, color = valueColor)
    }
}

/** Figma ContentState (Empty / Error). */
@Composable
fun ContentState(emoji: String, title: String, body: String? = null, actionLabel: String? = null, onAction: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(BcSpace.sm.dp, Alignment.CenterVertically),
    ) {
        Text(emoji, fontSize = 40.sp)
        Text(title, style = BcType.title18, color = BcColor.Text)
        if (body != null) Text(body, style = BcType.body14Regular, color = BcColor.Sub)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(BcSpace.sm.dp))
            BcButton(actionLabel, onAction, type = BcButtonType.Secondary)
        }
    }
}

/** 화면 하단 고정 영역(버튼 바). */
@Composable
fun BottomActionBar(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().background(BcColor.Background)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(BcColor.Line))
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(PaddingValues(BcSpace.lg.dp, BcSpace.md.dp))) { content() }
    }
}

val ArrowForwardIcon: ImageVector get() = Icons.AutoMirrored.Filled.ArrowForward
