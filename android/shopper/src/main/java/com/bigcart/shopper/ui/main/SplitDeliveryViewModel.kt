package com.bigcart.shopper.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bigcart.core.designsystem.UiState
import com.bigcart.core.fcm.FcmEventBus
import com.bigcart.core.model.OrderStatus
import com.bigcart.shopper.data.repository.SplitDelivery
import com.bigcart.shopper.data.repository.SplitDeliveryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 배달 탭의 "소분 구매" 목록. 일반 주문 목록(ShopperHomeViewModel)과 따로 불러온다. */
@HiltViewModel
class SplitDeliveryViewModel @Inject constructor(private val repo: SplitDeliveryRepository) : ViewModel() {
    private val _state = MutableStateFlow<UiState<List<SplitDelivery>>>(UiState.Loading)
    val state = _state.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing = _refreshing.asStateFlow()

    init {
        viewModelScope.launch { FcmEventBus.events.collect { load() } }
    }

    fun load() = viewModelScope.launch {
        repo.getDeliveries()
            .onSuccess { _state.value = UiState.Success(it) }
            .onFailure { if (_state.value !is UiState.Success) _state.value = UiState.Error(it.message ?: "소분 구매 배달을 불러오지 못했어요.") }
    }

    fun refresh() = viewModelScope.launch {
        _refreshing.value = true
        load().join()
        _refreshing.value = false
    }

    /** 서버 요청 중인 방. 이때는 그 카드의 버튼을 막는다. */
    private val _busyRoomId = MutableStateFlow<Long?>(null)
    val busyRoomId = _busyRoomId.asStateFlow()

    /** 결과·실패 안내(토스트). */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** 출발·배달 인증이 끝났다. 오늘 주문 등 다른 탭의 목록을 다시 받을 때 쓴다. */
    val changed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    fun depart(roomId: Long) {
        val orderId = (_state.value as? UiState.Success)?.data?.firstOrNull { it.roomId == roomId }?.stops?.firstOrNull()?.orderId ?: return
        act(roomId) { repo.depart(roomId, orderId) }
    }
    fun doorDelivered(roomId: Long, orderId: Long, photo: ByteArray) = act(roomId) { repo.doorDelivered(roomId, orderId, photo) }

    /** 서버가 돌려준 방으로 바꿔 끼운다. 다음 배송지와 완료 여부는 서버가 정한다. */
    private fun act(roomId: Long, call: suspend () -> Result<SplitDelivery>) {
        if (_busyRoomId.value != null) return
        _busyRoomId.value = roomId
        viewModelScope.launch {
            call()
                .onSuccess { new ->
                    val done = new.status == OrderStatus.COMPLETED
                    _state.update { s ->
                        if (s !is UiState.Success) s
                        else UiState.Success(s.data.mapNotNull { if (it.roomId != roomId) it else new.takeUnless { done } })
                    }
                    changed.tryEmit(Unit)
                    if (done) messages.tryEmit("${new.title} 배달을 모두 마쳤어요.")
                }
                .onFailure {
                    messages.tryEmit(it.message ?: "처리하지 못했어요. 다시 시도해 주세요.")
                    load()
                }
            _busyRoomId.value = null
        }
    }
}
