package com.bigcart.server.admin.controller;

import com.bigcart.server.admin.config.AdminSessionInterceptor;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.review.report.service.ReviewReportService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * 관리자 웹: 신고된 후기 목록 · 후기 삭제(사유) · 신고 기각.
 * 회원권 화면(AdminController)과 같이 AdminSessionInterceptor 가 관리자 세션과 POST 의 CSRF 토큰을 확인한 뒤에만 들어온다.
 */
@Controller
@RequestMapping("/admin/reviews")
public class AdminReviewController {

    private static final String REDIRECT_LIST = "redirect:/admin/reviews/reports";

    private final ReviewReportService reviewReportService;

    public AdminReviewController(ReviewReportService reviewReportService) {
        this.reviewReportService = reviewReportService;
    }

    @GetMapping("/reports")
    public String reports(@RequestParam(defaultValue = "1") int page, HttpSession session, Model model) {
        model.addAttribute("page", reviewReportService.getReported(page));
        model.addAttribute("reportedCount", reviewReportService.countReported());
        model.addAttribute("csrf", session.getAttribute(AdminSessionInterceptor.CSRF_TOKEN));
        return "admin/review-reports";
    }

    /** 후기를 지운다. 사유는 기록에 남고 작성자 알림에 들어간다. */
    @PostMapping("/{reviewId}/delete")
    public String delete(@PathVariable long reviewId, @RequestParam(required = false) String reason,
                         @RequestParam(defaultValue = "1") int page,
                         HttpSession session, RedirectAttributes redirect) {
        try {
            boolean done = reviewReportService.remove(reviewId, adminId(session), reason);
            redirect.addFlashAttribute(done ? "message" : "error",
                    done ? "후기를 지웠어요. 작성자에게 사유를 알렸어요." : "이미 지워진 후기예요.");
        } catch (BusinessException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        redirect.addAttribute("page", page);
        return REDIRECT_LIST;
    }

    /** 후기는 그대로 두고 신고만 닫는다. */
    @PostMapping("/{reviewId}/dismiss")
    public String dismiss(@PathVariable long reviewId, @RequestParam(defaultValue = "1") int page,
                          HttpSession session, RedirectAttributes redirect) {
        boolean done = reviewReportService.dismiss(reviewId, adminId(session));
        redirect.addFlashAttribute(done ? "message" : "error",
                done ? "신고를 기각했어요. 후기는 그대로 보여요." : "이미 처리됐거나 신고가 없는 후기예요.");
        redirect.addAttribute("page", page);
        return REDIRECT_LIST;
    }

    private static long adminId(HttpSession session) {
        return (Long) session.getAttribute(AdminSessionInterceptor.ADMIN_ID);
    }
}
