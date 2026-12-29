package com.bigcart.server.admin.config;

import com.bigcart.server.admin.service.AdminAuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 관리자 웹(회원권 사진 포함)을 관리자 세션이 있을 때만 열어 준다. Spring Security 는 쓰지 않는다.
 * - 세션이 없으면 로그인 화면으로 보낸다.
 * - 세션이 있어도 요청마다 그 회원을 다시 읽는다. 관리자 역할이 아니게 됐거나 로그인한 뒤 비밀번호가 바뀌었으면
 *   (토큰 버전이 로그인 때와 다르면) 세션을 끊고 로그인 화면으로 보낸다.
 * - POST 는 폼에 담긴 CSRF 토큰이 세션 값과 같아야 한다.
 */
public class AdminSessionInterceptor implements HandlerInterceptor {

    public static final String ADMIN_ID = "ADMIN_ID";
    /** 로그인할 때의 users.token_version. */
    public static final String ADMIN_TOKEN_VERSION = "ADMIN_TOKEN_VERSION";
    public static final String CSRF_TOKEN = "ADMIN_CSRF";
    public static final String CSRF_PARAM = "_csrf";

    private final ObjectProvider<AdminAuthService> adminAuthService;

    /** 서비스는 관리자 요청이 올 때 꺼낸다. 컨트롤러만 띄우는 테스트(@WebMvcTest)에는 서비스 빈이 없다. */
    public AdminSessionInterceptor(ObjectProvider<AdminAuthService> adminAuthService) {
        this.adminAuthService = adminAuthService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        HttpSession session = request.getSession(false);
        Object adminId = session == null ? null : session.getAttribute(ADMIN_ID);
        if (adminId == null) {
            response.sendRedirect(request.getContextPath() + "/admin/login");
            return false;
        }
        Integer currentVersion = adminAuthService.getObject().adminTokenVersion((Long) adminId);
        if (currentVersion == null || !currentVersion.equals(session.getAttribute(ADMIN_TOKEN_VERSION))) {
            session.invalidate();
            response.sendRedirect(request.getContextPath() + "/admin/login");
            return false;
        }
        if ("POST".equalsIgnoreCase(request.getMethod())) {
            Object expected = session.getAttribute(CSRF_TOKEN);
            if (expected == null || !expected.equals(request.getParameter(CSRF_PARAM))) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return false;
            }
        }
        return true;
    }
}
