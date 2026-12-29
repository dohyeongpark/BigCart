package com.bigcart.server.global.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.web.servlet.HandlerInterceptor;

/** 정해 둔 응답 헤더를 붙인다. 컨트롤러나 뒤의 인터셉터가 리다이렉트·오류로 끝내도 붙도록 처리 전에 넣는다. */
public class ResponseHeaderInterceptor implements HandlerInterceptor {

    /** 브라우저가 Content-Type 을 무시하고 내용을 보고 형식을 추측하지 못하게 한다(사진으로 올린 파일을 HTML 로 열지 않게). */
    public static final Map<String, String> NO_SNIFF = Map.of("X-Content-Type-Options", "nosniff");
    /** 위에 더해 브라우저와 중간 서버가 응답을 저장해 두지 않게 한다(관리자 화면, 회원권 사진). */
    public static final Map<String, String> NO_SNIFF_NO_STORE =
            Map.of("X-Content-Type-Options", "nosniff", "Cache-Control", "no-store");

    private final Map<String, String> headers;

    public ResponseHeaderInterceptor(Map<String, String> headers) {
        this.headers = Map.copyOf(headers);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        headers.forEach(response::setHeader);
        return true;
    }
}
