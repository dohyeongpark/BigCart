package com.bigcart.server.cart.mapper;

import com.bigcart.server.cart.dto.CartItemDto;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** SQL 위치: src/main/resources/mapper/cart/CartMapper.xml */
@Mapper
public interface CartMapper {

    /** 회원의 장바구니, 먼저 담은 것부터. */
    List<CartItemDto> selectItems(@Param("userId") long userId);

    /** 이 상품을 이미 담았는지. */
    boolean exists(@Param("userId") long userId, @Param("productId") long productId);

    /** 담은 상품 가짓수. */
    int count(@Param("userId") long userId);

    /** 없으면 담고, 이미 담겨 있으면 수량만 바꾼다(담은 시각은 그대로). */
    void upsert(@Param("userId") long userId, @Param("productId") long productId, @Param("quantity") int quantity);

    void delete(@Param("userId") long userId, @Param("productId") long productId);

    /** 주어진 상품들을 뺀다(주문한 상품). 담지 않은 상품은 건너뛴다. */
    int deleteByProducts(@Param("userId") long userId, @Param("productIds") Collection<Long> productIds);

    /** 이 회원의 장바구니를 비운다(탈퇴). */
    int deleteAllByUser(@Param("userId") long userId);
}
