package com.bigcart.server.wishlist.service;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.product.dto.ProductListItemDto;
import java.util.List;

/** 회원별 찜 목록. 고객(CUSTOMER)만 쓰고, 다른 역할은 FORBIDDEN. */
public interface WishlistService {

    /** 내가 찜한 상품, 최근에 찜한 것부터. 없으면 빈 목록. 찜한 뒤 고객에게 안 보이게 된 상품(푸드코트)은 빠진다. */
    List<ProductListItemDto> getMyWishlist(AuthUser user);

    /**
     * 이미 찜한 상품이면 바뀌는 것이 없다. 없는 상품이거나 고객에게 안 보이는 상품이면 NOT_FOUND.
     * 로그인 확인을 지난 뒤에 탈퇴한 회원이면 UNAUTHORIZED.
     */
    void add(AuthUser user, long productId);

    /** 찜하지 않았거나 없는 상품이어도 그대로 성공한다. */
    void remove(AuthUser user, long productId);

    /** 탈퇴 처리가 부른다. 이 회원의 찜 목록을 비운다. 역할을 확인하지 않는다. */
    void deleteAllOnWithdrawal(long userId);
}
