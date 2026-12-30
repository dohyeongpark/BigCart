package com.bigcart.server.review.mapper;

import com.bigcart.server.review.dto.ReviewInputDto;
import com.bigcart.server.review.dto.ReviewSummaryRowDto;
import com.bigcart.server.review.dto.ReviewSummaryStateRowDto;
import java.time.LocalDate;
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

    /** 다시 만들기 표시와 실패 기록. 행이 없으면 null(고쳐진 적도 실패한 적도 없다). */
    ReviewSummaryStateRowDto selectState(@Param("productId") long productId);

    /** 후기가 고쳐지거나 지워졌음을 적는다(change_seq + 1). 다음 상세 조회 때 요약을 다시 만든다. */
    void bumpChangeSeq(@Param("productId") long productId);

    /** 요약을 저장했음을 적는다: 반영한 change_seq 를 남기고 실패 기록을 지운다. */
    void markSummarized(@Param("productId") long productId, @Param("summarizedSeq") long summarizedSeq);

    /** 생성 실패를 적는다. retryDelaySeconds 가 지나기 전에는 이 상품을 다시 만들지 않는다. */
    void markFailed(@Param("productId") long productId, @Param("failCount") int failCount,
                    @Param("retryDelaySeconds") long retryDelaySeconds);

    /** 오늘 호출 수 행이 없으면 0 으로 만든다. */
    void ensureDailyCallRow(@Param("callDate") LocalDate callDate);

    /** 오늘 호출 수가 limit 아래면 하나 올린다. 올렸으면 1, 상한에 닿아 못 올렸으면 0. */
    int reserveDailyCall(@Param("callDate") LocalDate callDate, @Param("limit") int limit);
}
