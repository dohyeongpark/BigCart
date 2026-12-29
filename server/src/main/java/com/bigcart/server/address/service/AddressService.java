package com.bigcart.server.address.service;

import com.bigcart.server.address.dto.AddressDto;
import com.bigcart.server.address.dto.AddressRequestDto;
import com.bigcart.server.global.auth.AuthUser;
import java.util.List;

/**
 * 회원별 배송지 목록. 고객(CUSTOMER)만 쓰고, 다른 역할은 FORBIDDEN.
 * 배송지가 하나라도 있으면 기본 배송지는 항상 하나다. 없거나 남의 배송지면 NOT_FOUND.
 */
public interface AddressService {

    /** 회원 한 명이 저장할 수 있는 배송지 수. */
    int MAX_ADDRESSES = 10;

    /** 기본 배송지가 먼저, 나머지는 추가한 순서. 없으면 빈 목록. */
    List<AddressDto> getMyAddresses(AuthUser user);

    /** 첫 배송지는 기본 배송지가 된다. 이미 {@link #MAX_ADDRESSES}개면 ADDRESS_LIMIT_EXCEEDED. */
    AddressDto add(AuthUser user, AddressRequestDto request);

    /** 내용만 바꾼다. 기본 배송지 여부는 그대로다. */
    AddressDto update(AuthUser user, long addressId, AddressRequestDto request);

    /** 기본 배송지를 지우면 남은 것 중 가장 먼저 추가한 배송지가 기본이 된다. */
    void delete(AuthUser user, long addressId);

    void setDefault(AuthUser user, long addressId);

    /** 탈퇴 처리가 부른다. 이 회원의 배송지를 모두 지운다. 역할을 확인하지 않는다. */
    void deleteAllOnWithdrawal(long userId);
}
