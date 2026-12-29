package com.bigcart.customer.ui.order

import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.AddressRequest
import com.bigcart.customer.data.SavedAddress
import com.bigcart.customer.data.repository.AddressRepository
import com.bigcart.customer.data.toSavedAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AddressPickerState(
    /** 주문서([CheckoutStep.Form]) · 배송지 목록 · 새 배송지 입력 중 보이는 것. */
    val step: CheckoutStep = CheckoutStep.Form,
    /** 서버에 저장된 배송지. null 이면 아직 받지 못했다. */
    val items: List<SavedAddress>? = null,
    val selected: SavedAddress? = null,
    val error: String? = null,
    val editError: String? = null,
    val busy: Boolean = false,
)

/**
 * 배송지 고르기: 저장된 배송지 목록·추가·기본 지정·삭제. 화면은 일반 주문서와 같은 [AddressListContent]·[AddressEditContent] 를 쓴다.
 * 소액 구매 주문서가 쓴다. 처음에는 기본 배송지를 고른다.
 */
class AddressPicker(private val repo: AddressRepository, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(AddressPickerState())
    val state = _state.asStateFlow()

    fun load() = scope.launch { reload() }

    private suspend fun reload() {
        _state.update { it.copy(error = null) }
        repo.getAddresses()
            .onSuccess { dtos ->
                val list = dtos.map { it.toSavedAddress() }
                _state.update { s ->
                    val kept = s.selected?.let { old -> list.firstOrNull { it.id == old.id } }
                    s.copy(items = list, selected = kept ?: list.firstOrNull { it.isDefault })
                }
            }
            .onFailure { e -> _state.update { it.copy(error = e.text()) } }
    }

    fun open() {
        _state.update { it.copy(step = CheckoutStep.AddressList) }
        if (!_state.value.busy) load()
    }

    fun openNew() = _state.update { it.copy(step = CheckoutStep.AddressEdit, editError = null) }

    /** 새 배송지 → 목록 → 주문서. */
    fun back() = _state.update {
        it.copy(step = if (it.step == CheckoutStep.AddressEdit) CheckoutStep.AddressList else CheckoutStep.Form, editError = null)
    }

    fun choose(item: SavedAddress) = _state.update { it.copy(selected = item, step = CheckoutStep.Form) }

    /** 새 배송지를 저장하고 고른다. 이미 저장한 주소면 그것을 고른다. */
    fun add(zonecode: String, roadAddress: String, detail: String, label: String) {
        val name = label.trim().take(ADDRESS_LABEL_MAX)
        val zone = zonecode.trim()
        val road = roadAddress.trim().take(ADDRESS_ROAD_MAX)
        val rest = detail.trim().take(ADDRESS_DETAIL_MAX)
        if (_state.value.busy) return
        if (road.isEmpty()) { _state.update { it.copy(editError = "도로명 주소를 입력해 주세요.") }; return }
        if (zone.length != 5 || zone.any { it !in '0'..'9' }) { _state.update { it.copy(editError = ZONECODE_INVALID) }; return }
        val same = _state.value.items.orEmpty().firstOrNull {
            it.zonecode == zone && it.roadAddress == road && it.detail == rest && (name.isEmpty() || it.label == name)
        }
        if (same != null) { choose(same); return }
        _state.update { it.copy(busy = true, editError = null) }
        scope.launch {
            repo.add(AddressRequest(name.ifEmpty { NEW_ADDRESS_LABEL }, zone, road, rest.ifEmpty { null }))
                .onSuccess { added ->
                    // 저장하는 동안 뒤로 갔으면 저장만 하고 고른 배송지는 바꾸지 않는다.
                    if (_state.value.step == CheckoutStep.AddressEdit) choose(added.toSavedAddress())
                    reload()
                }
                .onFailure { e -> _state.update { it.copy(editError = e.text()) } }
            _state.update { it.copy(busy = false) }
        }
    }

    fun setDefault(item: SavedAddress) = change { repo.setDefault(item.id) }

    /** 지운 배송지를 골라 두었으면 새 기본 배송지로 바뀐다. */
    fun delete(item: SavedAddress) = change { repo.delete(item.id) }

    private fun change(request: suspend () -> Result<Unit>) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        scope.launch {
            val failure = request().exceptionOrNull()
            reload()
            _state.update { it.copy(busy = false, error = failure?.text() ?: it.error) }
        }
    }

    private fun Throwable.text() = (this as? ApiException)?.code?.message ?: "배송지를 처리하지 못했어요."
}
