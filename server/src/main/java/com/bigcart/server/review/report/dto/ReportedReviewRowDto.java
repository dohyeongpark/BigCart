package com.bigcart.server.review.report.dto;

import com.bigcart.server.member.domain.NameMasker;
import java.time.LocalDateTime;

/**
 * 처리하지 않은 신고가 있는 후기 한 행(review + product + users + 신고 집계).
 *
 * @param authorNickname  작성자 닉네임. 없으면 null
 * @param authorName      작성자 실명. 화면에는 {@link #authorDisplayName()} 만 쓴다
 * @param authorWithdrawn 작성자가 탈퇴했는지. 탈퇴한 회원에게는 알림을 보내지 않는다
 * @param openCount       아직 처리하지 않은 신고 수
 */
public record ReportedReviewRowDto(
        long reviewId,
        long productId,
        String productName,
        long authorId,
        String authorNickname,
        String authorName,
        boolean authorWithdrawn,
        int rating,
        String content,
        LocalDateTime createdAt,
        int openCount,
        LocalDateTime firstReportedAt) {

    /** 앱의 후기 목록과 같은 표시 이름: 닉네임, 없으면 가린 이름, 탈퇴했으면 "탈퇴한 회원". */
    public String authorDisplayName() {
        return NameMasker.displayName(authorNickname, authorName);
    }
}
