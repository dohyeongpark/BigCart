package com.ssafy.bigcart.server.admin.controller;

import com.ssafy.bigcart.server.admin.config.AdminSessionInterceptor;
import com.ssafy.bigcart.server.admin.service.AdminAuthService;
import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.membership.service.MembershipService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.UUID;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * 관리자 웹 (M01): 로그인 · 회원권 승인 대기 목록 · 사진 보기 · 승인 · 반려(사유).
 * /admin/login 외의 경로는 AdminSessionInterceptor 가 관리자 세션을 확인한 뒤에만 들어온다.
 */
@Controller
@RequestMapping("/admin")
public class AdminController {

    private static final String REDIRECT_LIST = "redirect:/admin/memberships";

    private final AdminAuthService adminAuthService;
    private final MembershipService membershipService;

    public AdminController(AdminAuthService adminAuthService, MembershipService membershipService) {
        this.adminAuthService = adminAuthService;
        this.membershipService = membershipService;
    }

    @GetMapping
    public String home() {
        return REDIRECT_LIST;
    }

    @GetMapping("/login")
    public String loginForm(HttpSession session) {
        if (session.getAttribute(AdminSessionInterceptor.ADMIN_ID) != null) {
            return REDIRECT_LIST;
        }
        return "admin/login";
    }

    @PostMapping("/login")
    public String login(@RequestParam(required = false) String email, @RequestParam(required = false) String password,
                        HttpServletRequest request, Model model) {
        Long adminId = adminAuthService.login(email, password);
        if (adminId == null) {
            model.addAttribute("error", "이메일 또는 비밀번호가 맞지 않거나 관리자 계정이 아니에요.");
            model.addAttribute("email", email);
            return "admin/login";
        }
        // 로그인 전 세션 id 를 그대로 쓰지 않도록 바꾼다 (세션 고정 공격 방지).
        request.getSession(true);
        request.changeSessionId();
        HttpSession session = request.getSession();
        session.setAttribute(AdminSessionInterceptor.ADMIN_ID, adminId);
        session.setAttribute(AdminSessionInterceptor.CSRF_TOKEN, UUID.randomUUID().toString());
        return REDIRECT_LIST;
    }

    @PostMapping("/logout")
    public String logout(HttpSession session) {
        session.invalidate();
        return "redirect:/admin/login";
    }

    @GetMapping("/memberships")
    public String memberships(HttpSession session, Model model) {
        model.addAttribute("memberships", membershipService.getPending());
        model.addAttribute("csrf", session.getAttribute(AdminSessionInterceptor.CSRF_TOKEN));
        return "admin/memberships";
    }

    @PostMapping("/memberships/{id}/approve")
    public String approve(@PathVariable long id, HttpSession session, RedirectAttributes redirect) {
        boolean done = membershipService.approve(id, adminId(session));
        redirect.addFlashAttribute(done ? "message" : "error", done ? "승인했어요." : "이미 처리됐거나 없는 신청이에요.");
        return REDIRECT_LIST;
    }

    @PostMapping("/memberships/{id}/reject")
    public String reject(@PathVariable long id, @RequestParam(required = false) String reason,
                         HttpSession session, RedirectAttributes redirect) {
        try {
            boolean done = membershipService.reject(id, adminId(session), reason);
            redirect.addFlashAttribute(done ? "message" : "error", done ? "반려했어요." : "이미 처리됐거나 없는 신청이에요.");
        } catch (BusinessException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return REDIRECT_LIST;
    }

    private static long adminId(HttpSession session) {
        return (Long) session.getAttribute(AdminSessionInterceptor.ADMIN_ID);
    }
}
