package com.bigcart.server.review.report.mapper;

import com.bigcart.server.review.report.domain.ReviewReportReason;
import com.bigcart.server.review.report.dto.ReportedReviewRowDto;
import com.bigcart.server.review.report.dto.ReviewRemovalInsertDto;
import com.bigcart.server.review.report.dto.ReviewReportDetailRowDto;
import com.bigcart.server.review.report.dto.ReviewReportReasonCountRowDto;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 후기 신고와 관리자 삭제 기록 쿼리. SQL 위치: src/main/resources/mapper/review/ReviewReportMapper.xml */
@Mapper
public interface ReviewReportMapper {

    /** 후기 작성자. 없는 후기면 null. */
    Long selectReviewAuthorId(@Param("reviewId") long reviewId);

    /**
     * 신고하는 회원의 행을 잠근다. 같은 회원의 신고를 한 줄로 세워 하루 상한을 정확히 센다.
     * 없는 회원이거나 탈퇴한 회원이면 null.
     */
    Long lockReporter(@Param("userId") long userId);

    boolean existsByReviewAndReporter(@Param("reviewId") long reviewId, @Param("reporterId") long reporterId);

    /** 이 회원이 최근 hours 시간 동안 한 신고 수(DB 시계). 처리된 신고도 센다. */
    int countRecentByReporter(@Param("reporterId") long reporterId, @Param("hours") int hours);

    /** 같은 회원이 같은 후기를 또 신고하면 uk_review_report_once 때문에 DuplicateKeyException 이 난다. */
    void insert(@Param("reviewId") long reviewId, @Param("reporterId") long reporterId,
                @Param("reason") ReviewReportReason reason, @Param("detail") String detail);

    /** 처리하지 않은 신고가 있는 후기. 신고가 많은 순, 같으면 먼저 신고된 순. */
    List<ReportedReviewRowDto> selectReported(@Param("offset") int offset, @Param("limit") int limit);

    /** 처리하지 않은 신고가 있는 후기 수. */
    int countReported();

    /** 후기 하나를 목록과 같은 모양으로 읽는다(신고가 없어도 읽는다). 없는 후기면 null. */
    ReportedReviewRowDto selectReportTarget(@Param("reviewId") long reviewId);

    List<ReviewReportReasonCountRowDto> selectReasonCounts(@Param("reviewIds") List<Long> reviewIds);

    /** 후기마다 처리하지 않은 신고의 설명을 최근 것부터 perReview 개까지. 설명이 없는 신고는 뺀다. */
    List<ReviewReportDetailRowDto> selectRecentDetails(@Param("reviewIds") List<Long> reviewIds,
                                                       @Param("perReview") int perReview);

    /** 이 후기의 처리하지 않은 신고를 모두 기각으로 바꾸고 바꾼 건수를 돌려준다. */
    int dismissOpen(@Param("reviewId") long reviewId, @Param("adminId") long adminId);

    void insertRemoval(ReviewRemovalInsertDto removal);
}
