package com.bigcart.server.review.report.service;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import com.bigcart.server.global.validation.PlainTextValidator;
import com.bigcart.server.notification.domain.NotificationType;
import com.bigcart.server.notification.service.NotificationService;
import com.bigcart.server.review.dto.ReviewRowDto;
import com.bigcart.server.review.report.domain.ReviewRemovalNotice;
import com.bigcart.server.review.report.domain.ReviewReportReason;
import com.bigcart.server.review.report.dto.ReportedReviewDto;
import com.bigcart.server.review.report.dto.ReportedReviewPageDto;
import com.bigcart.server.review.report.dto.ReportedReviewRowDto;
import com.bigcart.server.review.report.dto.ReviewRemovalInsertDto;
import com.bigcart.server.review.report.dto.ReviewReportDetailRowDto;
import com.bigcart.server.review.report.dto.ReviewReportReasonCountRowDto;
import com.bigcart.server.review.report.dto.ReviewReportRequestDto;
import com.bigcart.server.review.report.mapper.ReviewReportMapper;
import com.bigcart.server.review.service.ReviewService;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ReviewReportServiceImpl implements ReviewReportService {

    private static final Logger log = LoggerFactory.getLogger(ReviewReportServiceImpl.class);
    /** "하루"는 달력 날짜가 아니라 최근 24시간이다. 자정 앞뒤로 나눠 두 배를 신고하지 못한다. */
    private static final int LIMIT_WINDOW_HOURS = 24;
    private static final int PAGE_SIZE = 20;
    /** 주소에 큰 쪽 번호를 넣어도 깊은 OFFSET 조회가 되지 않게 한다. */
    private static final int MAX_PAGE = 500;
    /** 목록에서 후기마다 보여 주는 신고 설명 수. 신고가 많아도 화면이 길어지지 않게 한다. */
    private static final int DETAILS_PER_REVIEW = 5;
    private static final int MAX_REMOVAL_REASON_LENGTH = 200;

    private final ReviewReportMapper mapper;
    private final ReviewService reviewService;
    private final NotificationService notificationService;
    private final int dailyLimit;

    public ReviewReportServiceImpl(ReviewReportMapper mapper, ReviewService reviewService,
                                   NotificationService notificationService,
                                   @Value("${bigcart.review.report-daily-limit:10}") int dailyLimit) {
        if (dailyLimit < 1) {
            throw new IllegalArgumentException("bigcart.review.report-daily-limit 은 1 이상이어야 합니다: " + dailyLimit);
        }
        this.mapper = mapper;
        this.reviewService = reviewService;
        this.notificationService = notificationService;
        this.dailyLimit = dailyLimit;
    }

    /**
     * READ_COMMITTED 로 연다. 기본 격리 수준에서는 맨 처음 읽을 때(후기 작성자 조회)의 모습이 트랜잭션 끝까지 보여서,
     * 신고자 행을 잠그고 기다린 뒤에 세어도 그사이 커밋된 내 신고가 보이지 않아 상한을 넘는다.
     */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void report(AuthUser user, long reviewId, ReviewReportRequestDto request) {
        String detail = detailToStore(request.reason(), request.detail());
        Long authorId = mapper.selectReviewAuthorId(reviewId);
        if (authorId == null) {
            throw notFound();
        }
        if (authorId == user.id()) {
            throw new BusinessException(ErrorCode.REVIEW_REPORT_OWN);
        }
        // 잠그지 않으면 동시에 온 신고가 둘 다 개수 검사를 지나 상한을 넘는다.
        if (mapper.lockReporter(user.id()) == null) {
            // 로그인 확인을 지난 뒤에 탈퇴한 회원
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        if (mapper.existsByReviewAndReporter(reviewId, user.id())) {
            throw new BusinessException(ErrorCode.REVIEW_ALREADY_REPORTED);
        }
        if (mapper.countRecentByReporter(user.id(), LIMIT_WINDOW_HOURS) >= dailyLimit) {
            throw new BusinessException(ErrorCode.REVIEW_REPORT_LIMIT_EXCEEDED);
        }
        try {
            mapper.insert(reviewId, user.id(), request.reason(), detail);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.REVIEW_ALREADY_REPORTED);
        } catch (DataIntegrityViolationException e) {
            // 위에서 읽은 뒤에 후기가 지워졌다(외래 키).
            throw notFound();
        }
    }

    private static String detailToStore(ReviewReportReason reason, String detail) {
        try {
            return reason.detailToStore(detail);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, e.getMessage());
        }
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND, "후기를 찾을 수 없어요.");
    }

    @Override
    @Transactional(readOnly = true)
    public ReportedReviewPageDto getReported(int page) {
        int number = Math.min(Math.max(page, 1), MAX_PAGE);
        // 한 건 더 읽어 다음 쪽이 있는지 본다.
        List<ReportedReviewRowDto> rows = mapper.selectReported((number - 1) * PAGE_SIZE, PAGE_SIZE + 1);
        boolean hasNext = rows.size() > PAGE_SIZE;
        List<ReportedReviewRowDto> shown = hasNext ? rows.subList(0, PAGE_SIZE) : rows;
        if (shown.isEmpty()) {
            return new ReportedReviewPageDto(List.of(), number, false);
        }
        List<Long> reviewIds = shown.stream().map(ReportedReviewRowDto::reviewId).toList();
        Map<Long, String> reasons = mapper.selectReasonCounts(reviewIds).stream()
                .collect(Collectors.groupingBy(ReviewReportReasonCountRowDto::reviewId,
                        Collectors.mapping(c -> c.reason().label() + " " + c.count(), Collectors.joining(" · "))));
        Map<Long, List<ReviewReportDetailRowDto>> details =
                mapper.selectRecentDetails(reviewIds, DETAILS_PER_REVIEW).stream()
                        .collect(Collectors.groupingBy(ReviewReportDetailRowDto::reviewId));
        List<ReportedReviewDto> content = shown.stream()
                .map(row -> new ReportedReviewDto(row, reasons.getOrDefault(row.reviewId(), ""),
                        details.getOrDefault(row.reviewId(), List.of())))
                .toList();
        return new ReportedReviewPageDto(content, number, hasNext);
    }

    @Override
    @Transactional(readOnly = true)
    public int countReported() {
        return mapper.countReported();
    }

    @Override
    public boolean dismiss(long reviewId, long adminId) {
        int closed = mapper.dismissOpen(reviewId, adminId);
        if (closed > 0) {
            log.info("후기 신고를 기각했습니다: reviewId={}, adminId={}, 신고 {}건", reviewId, adminId, closed);
        }
        return closed > 0;
    }

    @Override
    public boolean remove(long reviewId, long adminId, String reason) {
        String trimmed = requireRemovalReason(reason);
        // 상품 이름, 작성자가 탈퇴했는지, 신고 수는 후기를 지우기 전에 읽는다(신고 행은 후기와 함께 지워진다).
        ReportedReviewRowDto target = mapper.selectReportTarget(reviewId);
        if (target == null) {
            return false;
        }
        // 지우는 일과 상품 평점 다시 계산은 작성자 삭제와 같은 곳(ReviewService)에서, 같은 잠금 순서로 한다.
        ReviewRowDto removed = reviewService.deleteByAdmin(reviewId);
        if (removed == null) {
            // 위에서 읽은 뒤에 작성자가 지웠다.
            return false;
        }
        // 글과 별점은 잠근 뒤에 읽은 값(removed)으로 남긴다. 작성자가 그사이 고쳤을 수 있다.
        // TODO: 지운 후기 기록(review_removal)을 언제까지 둘지 정해지지 않았다.
        mapper.insertRemoval(new ReviewRemovalInsertDto(reviewId, removed.productId(), removed.userId(),
                removed.rating(), removed.content(), removed.createdAt(), target.openCount(), trimmed, adminId));
        if (!target.authorWithdrawn()) {
            notificationService.notify(removed.userId(), NotificationType.REVIEW_REMOVED, ReviewRemovalNotice.TITLE,
                    ReviewRemovalNotice.body(target.productName(), trimmed), null);
        }
        log.info("후기를 지웠습니다: reviewId={}, productId={}, adminId={}, 신고 {}건",
                reviewId, removed.productId(), adminId, target.openCount());
        return true;
    }

    /** 사유는 작성자의 알림함에 그대로 보인다. 한 줄 1~200자만 받는다. */
    private static String requireRemovalReason(String reason) {
        String trimmed = reason == null ? "" : reason.strip();
        if (trimmed.isEmpty() || trimmed.length() > MAX_REMOVAL_REASON_LENGTH || !PlainTextValidator.isPlain(trimmed)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT,
                    "삭제 사유를 한 줄 1~" + MAX_REMOVAL_REASON_LENGTH + "자로 적어 주세요.");
        }
        return trimmed;
    }
}
