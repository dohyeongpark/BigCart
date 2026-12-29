package com.bigcart.server.address.dto;

/**
 * 저장한 배송지 한 곳.
 *
 * @param detail    상세 주소. 없으면 빈 문자열
 * @param isDefault 기본 배송지. 배송지가 있으면 그중 하나만 true
 */
public record AddressDto(
        long id,
        String label,
        String zonecode,
        String roadAddress,
        String detail,
        boolean isDefault) {
}
