package com.bigcart.server.cart.service;

import com.bigcart.server.cart.dto.CartItemDto;
import com.bigcart.server.global.auth.AuthUser;
import java.util.Collection;
import java.util.List;

/** 회원별 장바구니. 고객(CUSTOMER)만 쓰고, 다른 역할은 FORBIDDEN. */
public interface CartService {

    /**
     * 장바구니에 담을 수 있는 상품 가짓수. 주문은 장바구니에서 만들므로 한 번에 주문할 수 있는 가짓수도 이 값이다
     * (견적·주문 생성이 같은 상수로 막는다).
     */
    int MAX_KINDS = 100;

    /** 내가 담은 상품과 수량, 먼저 담은 것부터. 없으면 빈 목록. */
    List<CartItemDto> getMyCart(AuthUser user);

    /**
     * 상품의 수량을 quantity 로 정한다(더하지 않는다). 없는 상품이거나 고객에게 안 보이는 상품이면 NOT_FOUND.
     * 이미 MAX_KINDS 가지를 담았는데 새 상품이면 CART_FULL(담은 상품의 수량 바꾸기는 된다).
     * 로그인 확인을 지난 뒤에 탈퇴한 회원이면 UNAUTHORIZED.
     */
    void setQuantity(AuthUser user, long productId, int quantity);

    /** 담지 않았거나 없는 상품이어도 그대로 성공한다. */
    void remove(AuthUser user, long productId);

    /**
     * 주문 저장이 같은 트랜잭션에서 부른다. 주문한 상품을 이 회원의 장바구니에서 뺀다(수량이 달라도 뺀다).
     * 담지 않은 상품은 건너뛴다. 역할을 확인하지 않는다.
     */
    void removeOrdered(long userId, Collection<Long> productIds);

    /** 탈퇴 처리가 부른다. 이 회원의 장바구니를 비운다. 역할을 확인하지 않는다. */
    void deleteAllOnWithdrawal(long userId);
}
