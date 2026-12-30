package com.bigcart.server.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bigcart.server.product.dto.ReviewSummaryDto;
import com.bigcart.server.review.dto.ReviewSummaryRowDto;
import com.bigcart.server.review.mapper.ReviewSummaryMapper;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

/** 요약 상태를 읽지 못해도 상품 상세가 실패하지 않는지. DB 없이 가짜 매퍼로 본다. */
class ReviewSummaryServiceImplTest {

    private final ReviewSummaryMapper mapper = mock(ReviewSummaryMapper.class);
    private final ReviewSummaryGenerator generator = mock(ReviewSummaryGenerator.class);
    private final ReviewSummaryCallGuard guard = mock(ReviewSummaryCallGuard.class);
    private final ReviewSummaryServiceImpl service = new ReviewSummaryServiceImpl(mapper, generator, guard);

    private static ReviewSummaryRowDto cached() {
        ReviewSummaryRowDto row = new ReviewSummaryRowDto();
        row.setFeatures("고소해요\n양이 많아요");
        row.setRecommendedFor("간식을 찾는 분");
        row.setBasedOnCount(7);
        return row;
    }

    @Test
    void 요약_상태를_읽지_못해도_저장된_요약으로_답하고_생성은_시작하지_않는다() {
        when(mapper.countReviews(2L)).thenReturn(7);
        when(mapper.selectByProductId(2L)).thenReturn(cached());
        when(mapper.selectState(2L)).thenThrow(new DataAccessResourceFailureException("상태 표를 읽지 못함"));

        ReviewSummaryDto summary = service.getSummary(2L);

        assertThat(summary).isNotNull();
        assertThat(summary.recommendedFor()).isEqualTo("간식을 찾는 분");
        verify(generator, never()).generate(anyLong());
        verify(guard, never()).enter(anyLong());
    }

    @Test
    void 후기가_5개_아래면_저장된_요약이_있어도_주지_않고_아무것도_읽지_않는다() {
        when(mapper.countReviews(2L)).thenReturn(4);

        assertThat(service.getSummary(2L)).isNull();

        verify(mapper, never()).selectByProductId(anyLong());
        verify(mapper, never()).selectState(anyLong());
    }
}
