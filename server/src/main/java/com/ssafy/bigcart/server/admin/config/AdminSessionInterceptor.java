package com.ssafy.bigcart.server.admin.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 관리자 웹과 회원권 사진을 관리자 세션이 있을 때만 열어 준다. Spring Security 는 쓰지 않는다.
 * - 세션이 없으면: 관리자 화면은 로그인 화면으로 보내고, 회원권 사진(/uploads/membership)은 404 로 숨긴다.
 * - 세션이 있어도 POST 는 폼에 담긴 CSRF 토큰이 세션 값과 같아야 한다.
 */
public class AdminSessionInterceptor implements HandlerInterceptor {

    public static final String ADMIN_ID = "ADMIN_ID";
    public static final String CSRF_TOKEN = "ADMIN_CSRF";
    public static final String CSRF_PARAM = "_csrf";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        HttpSession session = request.getSession(false);
        Object adminId = session == null ? null : session.getAttribute(ADMIN_ID);
        if (adminId == null) {
            if (request.getRequestURI().startsWith(request.getContextPath() + "/uploads/")) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
            } else {
                response.sendRedirect(request.getContextPath() + "/admin/login");
            }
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
