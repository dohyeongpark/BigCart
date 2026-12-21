package com.bigcart.customer.ui.store

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.location.AddressLocator
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.data.location.NearbyStore
import com.bigcart.customer.data.location.matchStores
import com.bigcart.customer.data.location.nearestStores
import com.bigcart.customer.data.repository.ProductRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 이름·주소에 없는 동네를 검색했을 때 그 동네의 위치. */
data class SearchedPlace(val name: String, val at: LatLng)

data class StoreSelectUiState(
    val stores: UiState<List<StoreDto>> = UiState.Loading,
    val query: String = "",
    val me: LatLng? = null,
    val place: SearchedPlace? = null,
    /** 검색한 동네의 위치를 찾는 중. */
    val searching: Boolean = false,
    val selectedId: Long = 1,
) {
    /** 화면에 보일 매장(최대 5개). 이름·주소가 맞는 매장이 먼저고, 없으면 검색한 동네에서 가까운 매장. */
    val results: List<NearbyStore> get() {
        val all = (stores as? UiState.Success)?.data ?: return emptyList()
        val matched = matchStores(all, query)
        return when {
            matched.isNotEmpty() -> nearestStores(matched, me)
            place != null -> nearestStores(all, me, place.at)
            else -> emptyList()
        }
    }
}

@HiltViewModel
class StoreSelectViewModel @Inject constructor(
    private val products: ProductRepository,
    private val selection: StoreSelection,
    private val locator: AddressLocator,
) : ViewModel() {
    private val _state = MutableStateFlow(StoreSelectUiState(selectedId = selection.storeId.value))
    val state = _state.asStateFlow()
    private var placeJob: Job? = null

    init { load() }

    /** 화면을 열 때마다 검색어를 비우고 지금 매장을 고른 상태로 시작한다. */
    fun open() {
        onQuery("")
        _state.update { it.copy(selectedId = selection.storeId.value) }
        if (_state.value.stores is UiState.Error) load()
    }

    fun load() = viewModelScope.launch {
        _state.update { it.copy(stores = UiState.Loading) }
        products.getStores()
            .onSuccess { s ->
                _state.update { it.copy(stores = UiState.Success(s)) }
                findPlace()
            }
            .onFailure { e -> _state.update { it.copy(stores = UiState.Error(e.message ?: "잠시 후 다시 시도해 주세요.")) } }
    }

    fun onMyLocation(at: LatLng?) = _state.update { it.copy(me = at) }

    fun onSelect(id: Long) = _state.update { it.copy(selectedId = id) }

    fun onQuery(q: String) {
        _state.update { it.copy(query = q) }
        findPlace()
    }

    /** 이름·주소로 못 찾은 검색어는 동네 이름으로 보고 좌표를 찾는다. 글자마다 묻지 않게 입력이 멈춘 뒤에 한 번만. */
    private fun findPlace() {
        placeJob?.cancel()
        val s = _state.value
        val all = (s.stores as? UiState.Success)?.data
        val name = s.query.trim()
        val needed = all != null && name.length >= 2 && matchStores(all, name).isEmpty()
        _state.update { it.copy(place = null, searching = needed) }
        if (!needed) return
        placeJob = viewModelScope.launch {
            delay(PLACE_SEARCH_DELAY_MS)
            val at = locator.locate(name)
            _state.update { it.copy(place = at?.let { p -> SearchedPlace(name, p) }, searching = false) }
        }
    }
}

private const val PLACE_SEARCH_DELAY_MS = 500L
