package com.ssafy.bigcart.server.product.mapper;

import com.ssafy.bigcart.server.product.dto.ProductDto;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** SQL 위치: src/main/resources/mapper/product/ProductMapper.xml */
@Mapper
public interface ProductMapper {

    /** 주어진 카테고리를 뺀 전체 상품을 id 순으로 조회한다. 빈 목록이면 아무것도 빼지 않는다. */
    List<ProductDto> selectAllExcludingCategories(@Param("excludedCategories") List<String> excludedCategories);
}
