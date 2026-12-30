package com.bigcart.server.admin.controller;

import com.bigcart.server.admin.config.AdminSessionInterceptor;
import com.bigcart.server.admin.service.AdminAuthService;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.membership.service.MembershipService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * 관리자 웹 (M01): 로그인 · 회원권 승인 대기 목록 · 사진 보기 · 승인 · 반려(사유) · 승인된 회원권 목록 · 승인 취소(사유)와 되돌리기.
 * /admin/login 외의 경로는 AdminSessionInterceptor 가 관리자 세션을 확인한 뒤에만 들어온다.
 * 신고된 후기 화면은 AdminReviewController 에 있다.
 */
@Controller
@RequestMapping("/admin")
public class AdminController {

    private static final String REDIRECT_LIST = "redirect:/admin/memberships";
    private static final String REDIRECT_APPROVED = "redirect:/admin/memberships/approved";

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
        Long adminId;
        String error = "이메일 또는 비밀번호가 맞지 않거나 관리자 계정이 아니에요.";
        try {
            adminId = adminAuthService.login(email, password, request.getRemoteAddr());
        } catch (BusinessException e) {
            // 10분에 5번 넘게 시도한 경우(TOO_MANY_REQUESTS)
            adminId = null;
            error = e.getMessage();
        }
        // 세션에 로그인 때의 토큰 버전을 같이 둔다. 그 뒤 비밀번호가 바뀌면 AdminSessionInterceptor 가 세션을 끊는다.
        Integer tokenVersion = adminId == null ? null : adminAuthService.adminTokenVersion(adminId);
        if (tokenVersion == null) {
            model.addAttribute("error", error);
            model.addAttribute("email", email);
            return "admin/login";
        }
        // 로그인 전 세션 id 를 그대로 쓰지 않도록 바꾼다 (세션 고정 공격 방지).
        request.getSession(true);
        request.changeSessionId();
        HttpSession session = request.getSession();
        session.setAttribute(AdminSessionInterceptor.ADMIN_ID, adminId);
        session.setAttribute(AdminSessionInterceptor.ADMIN_TOKEN_VERSION, tokenVersion);
        session.setAttribute(AdminSessionInterceptor.CSRF_TOKEN, UUID.randomUUID().toString());
        return REDIRECT_LIST;
    }

    @PostMapping("/logout")
    public String logout(HttpSession session) {
        session.invalidate();
        return "redirect:/admin/login";
    }

    @GetMapping("/memberships")
    public String memberships(@RequestParam(defaultValue = "1") int page, HttpSession session, Model model) {
        model.addAttribute("page", membershipService.getPending(page));
        model.addAttribute("pendingCount", membershipService.countPending());
        model.addAttribute("csrf", session.getAttribute(AdminSessionInterceptor.CSRF_TOKEN));
        return "admin/memberships";
    }

    /** 지금 유효한 회원권 목록. 여기서 승인을 취소하거나 취소를 되돌린다. */
    @GetMapping("/memberships/approved")
    public String approvedMemberships(@RequestParam(defaultValue = "1") int page, HttpSession session, Model model) {
        model.addAttribute("page", membershipService.getApproved(page));
        model.addAttribute("csrf", session.getAttribute(AdminSessionInterceptor.CSRF_TOKEN));
        return "admin/memberships-approved";
    }

    /** 회원권 사진은 이 주소로만 내려준다. 공개 /uploads 경로로는 열리지 않는다(SCRUM-67). */
    @GetMapping("/memberships/{id}/photo")
    public ResponseEntity<Resource> photo(@PathVariable long id) {
        Optional<Path> photo = membershipService.findPhoto(id);
        if (photo.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        MediaType type = MediaTypeFactory.getMediaType(photo.get().getFileName().toString())
                .orElse(MediaType.APPLICATION_OCTET_STREAM);
        return ResponseEntity.ok().contentType(type).body(new FileSystemResource(photo.get()));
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

    /** 승인 취소. 바로 끊지 않고 대비 기간 뒤에 효력이 생긴다. */
    @PostMapping("/memberships/{id}/revoke")
    public String revoke(@PathVariable long id, @RequestParam(required = false) String reason,
                         HttpSession session, RedirectAttributes redirect) {
        try {
            boolean done = membershipService.revoke(id, adminId(session), reason);
            redirect.addFlashAttribute(done ? "message" : "error",
                    done ? "승인을 취소했어요. 쇼퍼에게 알렸고, 효력일 전에는 되돌릴 수 있어요." : "이미 취소했거나 지금 유효한 회원권이 아니에요.");
        } catch (BusinessException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return REDIRECT_APPROVED;
    }

    @PostMapping("/memberships/{id}/revoke/undo")
    public String undoRevoke(@PathVariable long id, HttpSession session, RedirectAttributes redirect) {
        boolean done = membershipService.undoRevoke(id, adminId(session));
        redirect.addFlashAttribute(done ? "message" : "error",
                done ? "승인 취소를 되돌렸어요." : "되돌릴 수 있는 승인 취소가 아니에요.");
        return REDIRECT_APPROVED;
    }

    private static long adminId(HttpSession session) {
        return (Long) session.getAttribute(AdminSessionInterceptor.ADMIN_ID);
    }
}
