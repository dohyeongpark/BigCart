package com.bigcart.customer.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** 현재 선택한 매장. TODO: 앱 재시작 후에도 유지하려면 DataStore 로 옮긴다. */
@Singleton
class StoreSelection @Inject constructor() {
    private val _storeId = MutableStateFlow(1L)
    val storeId: StateFlow<Long> = _storeId.asStateFlow()
    fun select(id: Long) { _storeId.value = id }
}
