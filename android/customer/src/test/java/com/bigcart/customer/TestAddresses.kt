package com.bigcart.customer

import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.AddressDto
import com.bigcart.core.network.dto.AddressRequest
import com.bigcart.customer.data.repository.AddressRepository

/** 서버 배송지 대역. [failWith] 를 넣으면 모든 요청이 그 오류로 실패한다. [beforeAdd] 는 추가 요청이 서버에 있는 동안 실행한다. */
class Addresses(vararg saved: AddressDto) : AddressRepository {
    var items = saved.toList()
    var failWith: ApiErrorCode? = null
    var beforeAdd: suspend () -> Unit = {}
    val added = mutableListOf<AddressRequest>()

    private fun <T> answer(value: () -> T): Result<T> = failWith?.let { Result.failure(ApiException(it)) } ?: Result.success(value())

    override suspend fun getAddresses() = answer { items.sortedByDescending { it.isDefault } }
    override suspend fun add(request: AddressRequest): Result<AddressDto> {
        beforeAdd()
        return answer {
            added += request
            AddressDto(100L + added.size, request.label, request.zonecode, request.roadAddress, request.detail.orEmpty(), isDefault = items.isEmpty())
                .also { items = items + it }
        }
    }
    override suspend fun update(addressId: Long, request: AddressRequest): Result<AddressDto> = Result.failure(UnsupportedOperationException())
    override suspend fun delete(addressId: Long) = answer {
        val wasDefault = items.first { it.id == addressId }.isDefault
        items = items.filter { it.id != addressId }
        if (wasDefault) items.firstOrNull()?.let { mark(it.id) }
        Unit
    }
    override suspend fun setDefault(addressId: Long) = answer { mark(addressId) }
    private fun mark(id: Long) { items = items.map { it.copy(isDefault = it.id == id) } }
}
