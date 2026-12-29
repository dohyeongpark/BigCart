package com.bigcart.server.global.web;

import com.bigcart.server.global.error.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.http.server.RequestPath;
import org.springframework.stereotype.Component;
import org.springframework.util.unit.DataSize;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartRequest;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.util.ServletRequestPathUtils;

/**
 * 요청 본문 크기 상한(bigcart.request.max-body-size, 기본 64KB). 컨트롤러가 본문을 읽기 전에 끊는다.
 *
 * <ul>
 *   <li>Content-Length 가 상한보다 크면 본문을 읽지 않고 400 INVALID_INPUT 으로 답한다.</li>
 *   <li>길이를 알리지 않은 요청(chunked)은 읽는 바이트를 세다가 상한을 넘는 순간 읽기를 멈춘다
 *       ({@link RequestBodyTooLargeException} → 400 INVALID_INPUT).</li>
 *   <li>사진 올리기만 뺀다: 파일을 받는 컨트롤러 메서드({@code MultipartFile}·{@code @RequestPart} 인자)로 가는
 *       multipart 요청. 이 요청의 크기는 spring.servlet.multipart.max-file-size·max-request-size 가 막는다.
 *       뺄 주소를 따로 적어 두지 않고 컨트롤러 매핑에서 찾으므로, 사진 올리기 API 를 더해도 여기를 고칠 필요가 없다.</li>
 * </ul>
 *
 * 주소가 /api 로 시작하지 않는 요청(관리자 웹 폼 등)에도 같은 상한을 건다.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RequestBodyLimitFilter extends OncePerRequestFilter {

    private static final String TOO_LARGE_MESSAGE = "요청이 너무 커요.";

    private final long maxBytes;
    private final ObjectProvider<RequestMappingHandlerMapping> handlerMapping;
    /** 파일을 받는 컨트롤러 매핑. 필터가 MVC 보다 먼저 만들어지므로 첫 요청 때 찾는다. */
    private volatile List<RequestMappingInfo> uploadMappings;

    public RequestBodyLimitFilter(
            @Value("${bigcart.request.max-body-size:64KB}") DataSize maxBodySize,
            @Qualifier("requestMappingHandlerMapping") ObjectProvider<RequestMappingHandlerMapping> handlerMapping) {
        this.maxBytes = maxBodySize.toBytes();
        this.handlerMapping = handlerMapping;
    }

    /** 읽다가 상한을 넘은 요청에 GlobalExceptionHandler 가 주는 문구. 길이를 보고 바로 거절할 때와 같다. */
    public static String tooLargeMessage() {
        return TOO_LARGE_MESSAGE;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (isFileUpload(request)) {
            chain.doFilter(request, response);
            return;
        }
        long length = request.getContentLengthLong();
        if (length > maxBytes) {
            reject(response);
            return;
        }
        // 길이를 아는 요청은 서블릿 컨테이너가 그 길이까지만 읽어 준다. 모르는 요청만 세면서 읽는다.
        chain.doFilter(length < 0 ? new CountingRequest(request, maxBytes) : request, response);
    }

    private void reject(HttpServletResponse response) throws IOException {
        response.setStatus(ErrorCode.INVALID_INPUT.getStatus().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"code\":\"" + ErrorCode.INVALID_INPUT.name() + "\",\"message\":\"" + TOO_LARGE_MESSAGE + "\"}");
    }

    /** multipart 요청이고, Spring 이 이 요청을 보낼 컨트롤러 메서드 가운데 파일을 받는 것이 있는가. */
    private boolean isFileUpload(HttpServletRequest request) {
        String contentType = request.getContentType();
        if (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith("multipart/")) {
            return false;
        }
        // 매핑 조건은 파싱해 둔 요청 경로를 본다. DispatcherServlet 과 같은 방법으로 넣었다가 되돌린다.
        RequestPath previous = (RequestPath) request.getAttribute(ServletRequestPathUtils.PATH_ATTRIBUTE);
        ServletRequestPathUtils.parseAndCache(request);
        try {
            for (RequestMappingInfo mapping : uploadMappings()) {
                if (mapping.getMatchingCondition(request) != null) {
                    return true;
                }
            }
            return false;
        } finally {
            ServletRequestPathUtils.setParsedRequestPath(previous, request);
        }
    }

    private List<RequestMappingInfo> uploadMappings() {
        List<RequestMappingInfo> mappings = uploadMappings;
        if (mappings == null) {
            mappings = handlerMapping.getObject().getHandlerMethods().entrySet().stream()
                    .filter(entry -> takesFile(entry.getValue()))
                    .map(java.util.Map.Entry::getKey)
                    .toList();
            uploadMappings = mappings;
        }
        return mappings;
    }

    private static boolean takesFile(HandlerMethod method) {
        for (var parameter : method.getMethodParameters()) {
            Class<?> type = parameter.getParameterType();
            if (parameter.hasParameterAnnotation(RequestPart.class)
                    || MultipartFile.class.isAssignableFrom(type) || MultipartFile[].class.isAssignableFrom(type)
                    || MultipartRequest.class.isAssignableFrom(type) || Part.class.isAssignableFrom(type)
                    || MultipartFile.class.isAssignableFrom(parameter.nested().getNestedParameterType())) {
                return true;
            }
        }
        return false;
    }

    /** 본문을 읽는 두 길(getInputStream, getReader)을 모두 세는 스트림으로 바꾼다. */
    private static final class CountingRequest extends HttpServletRequestWrapper {

        private final long maxBytes;
        private ServletInputStream stream;
        private BufferedReader reader;

        CountingRequest(HttpServletRequest request, long maxBytes) {
            super(request);
            this.maxBytes = maxBytes;
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            if (reader != null) {
                throw new IllegalStateException("getReader() 를 이미 불렀습니다");
            }
            if (stream == null) {
                stream = new CountingStream(super.getInputStream(), maxBytes);
            }
            return stream;
        }

        @Override
        public BufferedReader getReader() throws IOException {
            if (reader == null) {
                if (stream != null) {
                    throw new IllegalStateException("getInputStream() 을 이미 불렀습니다");
                }
                String encoding = getCharacterEncoding();
                Charset charset = encoding == null ? StandardCharsets.ISO_8859_1 : Charset.forName(encoding);
                reader = new BufferedReader(new InputStreamReader(new CountingStream(super.getInputStream(), maxBytes), charset));
            }
            return reader;
        }
    }

    private static final class CountingStream extends ServletInputStream {

        private final ServletInputStream delegate;
        private final long maxBytes;
        private long count;

        CountingStream(ServletInputStream delegate, long maxBytes) {
            this.delegate = delegate;
            this.maxBytes = maxBytes;
        }

        @Override
        public int read() throws IOException {
            int value = delegate.read();
            if (value >= 0) {
                count(1);
            }
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int read = delegate.read(buffer, offset, length);
            if (read > 0) {
                count(read);
            }
            return read;
        }

        private void count(int read) throws IOException {
            count += read;
            if (count > maxBytes) {
                throw new RequestBodyTooLargeException(maxBytes);
            }
        }

        @Override
        public boolean isFinished() {
            return delegate.isFinished();
        }

        @Override
        public boolean isReady() {
            return delegate.isReady();
        }

        @Override
        public void setReadListener(ReadListener listener) {
            delegate.setReadListener(listener);
        }

        @Override
        public void close() throws IOException {
            delegate.close();
        }
    }
}
