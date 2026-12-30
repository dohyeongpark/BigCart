package com.bigcart.server.review.report.controller;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.LoginUser;
import com.bigcart.server.review.report.dto.ReviewReportRequestDto;
import com.bigcart.server.review.report.service.ReviewReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Review", description = "상품 후기 목록 (인증 없음)·작성·수정·삭제 (고객 본인)")
@RestController
@RequestMapping("/api")
public class ReviewReportController {

    private final ReviewReportService reviewReportService;

    public ReviewReportController(ReviewReportService reviewReportService) {
        this.reviewReportService = reviewReportService;
    }

    @Operation(summary = "후기 신고",
            description = "로그인한 회원 누구나. 신고해도 후기는 그대로 보이고 관리자가 확인한다. 없는 후기면 404, "
                    + "내 후기면 REVIEW_REPORT_OWN, 이미 신고한 후기면 409 REVIEW_ALREADY_REPORTED, "
                    + "최근 24시간 신고가 상한에 닿았으면 429 REVIEW_REPORT_LIMIT_EXCEEDED")
    @PostMapping("/reviews/{reviewId}/reports")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void report(@LoginUser AuthUser user, @PathVariable long reviewId,
                       @Valid @RequestBody ReviewReportRequestDto request) {
        reviewReportService.report(user, reviewId, request);
    }
}
