package com.bigcart.customer.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigcart.core.designsystem.BcButton
import com.bigcart.core.designsystem.BcButtonType
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.designsystem.BcRadius
import com.bigcart.core.designsystem.BcSearchBar
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.BcType
import com.bigcart.core.designsystem.BigCartTheme
import com.bigcart.core.designsystem.DetailTopAppBar
import com.bigcart.core.network.dto.ProductSearchRule
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 최근 검색어(앱이 켜져 있는 동안만, 기기 밖으로 보내지 않음).
 * TODO: 앱을 다시 켜도 남겨야 하면 DataStore 로 옮긴다(시안에는 기한 표시가 없어 메모리로 둠).
 */
@Singleton
class RecentSearches @Inject constructor() {
    private val _items = MutableStateFlow(emptyList<String>())
    val items: StateFlow<List<String>> = _items.asStateFlow()

    fun add(q: String) = _items.update { (listOf(q) + it.filterNot { old -> old == q }).take(MAX) }

    fun remove(q: String) = _items.update { it - q }

    fun clear() = _items.update { emptyList() }

    private companion object { const val MAX = 10 }
}

@HiltViewModel
class ProductSearchViewModel @Inject constructor(private val recent: RecentSearches) : ViewModel() {
    val items = recent.items
    fun remember(q: String) = recent.add(q)
    fun remove(q: String) = recent.remove(q)
    fun clear() = recent.clear()
}

/**
 * 시안 12-21 "07 홈 검색": 홈 검색 칸을 누르면 열리는 상품 검색.
 * - HomeSearchFocus: 빈 검색 칸 + 최근 검색 + 안내 문구. 최근 검색은 X 로 하나씩, [전체 삭제] 로 한 번에 지운다(시안에 없는 추가 기능).
 * - HomeSearchTyped: 글자를 적은 상태. [검색어 지우기] 는 Focus 로, [검색] 은 결과로.
 * - HomeSearchResult: 결과는 카테고리 탭(상품 둘러보기)에서 그 검색어로 보여 준다(시안에서 카테고리 탭이 켜짐).
 * 하단 탭은 그대로 보이도록 홈 탭 안에서 연다.
 */
@Composable
fun ProductSearchScreen(
    onBack: () -> Unit,
    onSearch: (String) -> Unit,
    vm: ProductSearchViewModel = hiltViewModel(),
) {
    val recent by vm.items.collectAsStateWithLifecycle()
    ProductSearchContent(
        recent = recent,
        onBack = onBack,
        onSearch = { q -> vm.remember(q); onSearch(q) },
        onRemoveRecent = vm::remove,
        onClearRecent = vm::clear,
    )
}

@Composable
fun ProductSearchContent(
    recent: List<String>,
    onBack: () -> Unit,
    onSearch: (String) -> Unit,
    initialQuery: String = "",
    onRemoveRecent: (String) -> Unit = {},
    onClearRecent: () -> Unit = {},
) {
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    // Typed 에서 뒤로 가기 → Focus(검색어 비움), Focus 에서 뒤로 가기 → 홈.
    BackHandler { if (query.isNotEmpty()) query = "" else onBack() }

    Column(Modifier.fillMaxSize().background(BcColor.Background)) {
        DetailTopAppBar("상품 검색", onBack = { if (query.isNotEmpty()) query = "" else onBack() })
        Column(
            Modifier.fillMaxWidth().padding(horizontal = BcSpace.lg.dp),
            verticalArrangement = Arrangement.spacedBy(BcSpace.md.dp),
        ) {
            BcSearchBar(
                query = query,
                onQueryChange = { query = ProductSearchRule.clean(it) },
                onSearch = { if (query.isNotBlank()) onSearch(query.trim()) },
                placeholder = "상품 이름을 검색해 보세요",
            )
            if (query.isEmpty()) {
                if (recent.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("최근 검색", style = BcType.title18, color = BcColor.Text, modifier = Modifier.weight(1f))
                        Text(
                            "전체 삭제",
                            style = BcType.body14Medium,
                            color = BcColor.Sub,
                            modifier = Modifier
                                .clip(RoundedCornerShape(BcRadius.thumbnail.dp))
                                .clickable(onClickLabel = "최근 검색 전체 삭제", onClick = onClearRecent)
                                .padding(BcSpace.sm.dp),
                        )
                    }
                    recent.forEach { word -> RecentSearchRow(word, onClick = { query = word }, onRemove = { onRemoveRecent(word) }) }
                }
                Text("상품 이름을 적고 검색해 보세요.", style = BcType.body14Regular, color = BcColor.Sub)
            } else {
                BcButton("검색어 지우기", onClick = { query = "" }, type = BcButtonType.Secondary)
                BcButton("검색", onClick = { onSearch(query.trim()) }, enabled = query.isNotBlank())
            }
        }
    }
}

/** 최근 검색어 한 줄. 줄을 누르면 검색 칸에 넣고, 오른쪽 X 는 그 검색어만 지운다. */
@Composable
private fun RecentSearchRow(word: String, onClick: () -> Unit, onRemove: () -> Unit) {
    val shape = RoundedCornerShape(BcRadius.button.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, BcColor.Line, shape)
            .clickable(onClickLabel = "$word 검색어 넣기", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            word,
            style = BcType.body14Medium,
            color = BcColor.Primary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 48.dp), // X 버튼(48dp) 과 겹치지 않게
        )
        IconButton(onClick = onRemove, modifier = Modifier.align(Alignment.CenterEnd)) {
            Icon(BcIcons.close, "$word 최근 검색 삭제", tint = BcColor.Sub, modifier = Modifier.size(20.dp))
        }
    }
}

@Preview(showBackground = true, name = "HomeSearchFocus")
@Composable
private fun ProductSearchFocusPreview() = BigCartTheme {
    ProductSearchContent(recent = listOf("베이글", "우유"), onBack = {}, onSearch = {})
}

@Preview(showBackground = true, name = "HomeSearchTyped")
@Composable
private fun ProductSearchTypedPreview() = BigCartTheme {
    ProductSearchContent(recent = listOf("베이글"), onBack = {}, onSearch = {}, initialQuery = "베이글")
}

@Preview(showBackground = true, name = "최근 검색 없음")
@Composable
private fun ProductSearchEmptyPreview() = BigCartTheme {
    ProductSearchContent(recent = emptyList(), onBack = {}, onSearch = {})
}
