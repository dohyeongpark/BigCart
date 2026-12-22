package com.ssafy.bigcart.server.address.dto;

/**
 * 저장한 배송지 한 곳.
 *
 * @param detail         상세 주소. 없으면 빈 문자열
 * @param recipientName  받는 사람. 입력하지 않았으면 null
 * @param recipientPhone 받는 사람 전화번호. 입력하지 않았으면 null
 * @param isDefault      기본 배송지. 배송지가 있으면 그중 하나만 true
 */
public record AddressDto(
        long id,
        String label,
        String zonecode,
        String roadAddress,
        String detail,
        String recipientName,
        String recipientPhone,
        boolean isDefault) {
}
