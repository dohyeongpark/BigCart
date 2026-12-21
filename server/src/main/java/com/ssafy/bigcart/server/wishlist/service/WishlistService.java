package com.ssafy.bigcart.server.wishlist.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.product.dto.ProductListItemDto;
import java.util.List;

/** 회원별 찜 목록. 고객(CUSTOMER)만 쓰고, 다른 역할은 FORBIDDEN. */
public interface WishlistService {

    /** 내가 찜한 상품, 최근에 찜한 것부터. 없으면 빈 목록. */
    List<ProductListItemDto> getMyWishlist(AuthUser user);

    /** 이미 찜한 상품이면 바뀌는 것이 없다. 없는 상품이거나 고객에게 안 보이는 상품이면 NOT_FOUND. */
    void add(AuthUser user, long productId);

    /** 찜하지 않았거나 없는 상품이어도 그대로 성공한다. */
    void remove(AuthUser user, long productId);
}
