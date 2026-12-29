package com.bigcart.server.cart.service;

import com.bigcart.server.cart.dto.CartItemDto;
import com.bigcart.server.global.auth.AuthUser;
import java.util.List;

/** 회원별 장바구니. 고객(CUSTOMER)만 쓰고, 다른 역할은 FORBIDDEN. */
public interface CartService {

    /** 내가 담은 상품과 수량, 먼저 담은 것부터. 없으면 빈 목록. */
    List<CartItemDto> getMyCart(AuthUser user);

    /** 상품의 수량을 quantity 로 정한다(더하지 않는다). 없는 상품이거나 고객에게 안 보이는 상품이면 NOT_FOUND. */
    void setQuantity(AuthUser user, long productId, int quantity);

    /** 담지 않았거나 없는 상품이어도 그대로 성공한다. */
    void remove(AuthUser user, long productId);

    /** 탈퇴 처리가 부른다. 이 회원의 장바구니를 비운다. 역할을 확인하지 않는다. */
    void deleteAllOnWithdrawal(long userId);
}
