package com.bigcart.core.network.dto

import kotlinx.serialization.Serializable

/** 저장한 배송지 한 곳(서버 AddressDto). 배송지가 있으면 그중 하나만 [isDefault]. */
@Serializable
data class AddressDto(
    val id: Long,
    val label: String,
    val zonecode: String,
    val roadAddress: String,
    /** 상세 주소. 없으면 빈 문자열. */
    val detail: String = "",
    val recipientName: String? = null,
    val recipientPhone: String? = null,
    val isDefault: Boolean = false,
)

/** 배송지 추가·수정 요청(서버 AddressRequestDto). [zonecode] 는 숫자 5자리여야 한다. */
@Serializable
data class AddressRequest(
    val label: String,
    val zonecode: String,
    val roadAddress: String,
    val detail: String? = null,
    val recipientName: String? = null,
    val recipientPhone: String? = null,
)
