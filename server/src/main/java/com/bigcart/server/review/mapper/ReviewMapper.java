package com.bigcart.server.review.mapper;

import com.bigcart.server.product.dto.ProductReviewRowDto;
import com.bigcart.server.review.domain.ReviewSort;
import com.bigcart.server.review.dto.ReviewRowDto;
import com.bigcart.server.review.dto.ReviewTargetRowDto;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 상품 후기(F10~F13) 쿼리. SQL 위치: src/main/resources/mapper/review/ReviewMapper.xml
 * A02 요약 캐시 쿼리는 ReviewSummaryMapper 에 있다.
 */
@Mapper
public interface ReviewMapper {

    /** 상품 후기 한 페이지. 작성자 닉네임과 실명을 같이 읽는다 (표시 이름은 ProductReviewRowDto.toDto 가 고른다). */
    List<ProductReviewRowDto> selectPage(@Param("productId") long productId,
                                      @Param("sort") ReviewSort sort,
                                      @Param("offset") long offset,
                                      @Param("limit") int limit);

    long countByProduct(@Param("productId") long productId);

    /** 고객 본인 주문의 품목. 없는 품목이거나 남의 주문 품목이면 null. */
    ReviewTargetRowDto selectTarget(@Param("orderItemId") long orderItemId, @Param("customerId") long customerId);

    /** 없으면 null. */
    ReviewRowDto selectById(@Param("reviewId") long reviewId);

    ReviewRowDto selectByOrderItemId(@Param("orderItemId") long orderItemId);

    /**
     * 같은 상품의 후기 쓰기를 한 줄로 세우려고 product 행을 잠근다. 후기 INSERT 의 외래 키 검사와
     * 평점 재계산 UPDATE 가 같은 product 행을 잡으므로, 먼저 잠그지 않으면 동시에 쓸 때 교착된다.
     */
    void lockProduct(@Param("productId") long productId);

    /** 같은 주문 품목에 이미 후기가 있으면 uk_review_order_item 때문에 DuplicateKeyException 이 난다. */
    void insert(@Param("userId") long userId, @Param("productId") long productId,
                @Param("orderItemId") long orderItemId, @Param("rating") int rating,
                @Param("content") String content);

    void update(@Param("reviewId") long reviewId, @Param("rating") int rating, @Param("content") String content);

    void delete(@Param("reviewId") long reviewId);

    /** product.rating_avg·review_count 를 지금 남은 후기로 다시 계산한다. 몇 번 실행해도 결과가 같다. */
    void recomputeProductStats(@Param("productId") long productId);

    /**
     * 관리자 삭제가 쓴다. 후기 행을 잠그고 지금 저장된 값을 읽는다(없으면 null). 상품 행을 잠근 뒤에 부른다.
     * 같은 트랜잭션에서 selectById 를 이미 불렀어도 잠금 읽기라 그 뒤에 커밋된 수정·삭제가 보인다.
     */
    ReviewRowDto lockById(@Param("reviewId") long reviewId);
}
