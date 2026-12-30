package com.bigcart.server.wishlist.mapper;

import com.bigcart.server.product.dto.ProductDto;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** SQL 위치: src/main/resources/mapper/wishlist/WishlistMapper.xml */
@Mapper
public interface WishlistMapper {

    /** 회원이 찜한 상품, 최근에 찜한 것부터. 찜한 뒤에 빼는 카테고리로 바뀐 상품은 나오지 않는다(행은 남는다). */
    List<ProductDto> selectProducts(@Param("userId") long userId,
                                    @Param("excludedCategories") List<String> excludedCategories);

    /** 이미 찜했으면 아무것도 바꾸지 않는다(찜한 시각도 그대로). */
    void insert(@Param("userId") long userId, @Param("productId") long productId);

    void delete(@Param("userId") long userId, @Param("productId") long productId);

    /** 이 회원의 찜 목록을 비운다(탈퇴). */
    int deleteAllByUser(@Param("userId") long userId);
}
