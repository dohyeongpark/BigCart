package com.ssafy.bigcart.server.review.mapper;

import com.ssafy.bigcart.server.review.dto.ReviewInputDto;
import com.ssafy.bigcart.server.review.dto.ReviewSummaryRowDto;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** A02 후기 요약 캐시 쿼리. SQL 위치: src/main/resources/mapper/review/ReviewSummaryMapper.xml */
@Mapper
public interface ReviewSummaryMapper {

    /** 캐시된 요약. 없으면 null. */
    ReviewSummaryRowDto selectByProductId(@Param("productId") long productId);

    /** 상품의 현재 후기 수. */
    int countReviews(@Param("productId") long productId);

    /** 모델에 알려 줄 상품 이름. */
    String selectProductName(@Param("productId") long productId);

    /** 최근 후기 limit 개의 평점과 본문. */
    List<ReviewInputDto> selectRecentReviews(@Param("productId") long productId, @Param("limit") int limit);

    /** 요약을 새로 넣거나 바꾼다. */
    void upsert(ReviewSummaryRowDto summary);
}
