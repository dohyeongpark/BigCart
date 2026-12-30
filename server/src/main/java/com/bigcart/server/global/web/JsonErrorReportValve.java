package com.bigcart.server.global.web;

import com.bigcart.server.global.error.ErrorCode;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.catalina.connector.Request;
import org.apache.catalina.connector.Response;
import org.apache.catalina.valves.ErrorReportValve;
import org.apache.coyote.ActionCode;
import org.springframework.http.MediaType;

/**
 * Spring 에 닿기 전에 Tomcat 이 거절한 요청의 오류 본문을 {code, message} JSON 으로 쓴다.
 *
 * <p>주소나 헤더가 8KB(server.tomcat.max-http-request-header-size 기본값)를 넘는 요청, 요청 줄이 깨진 요청은
 * 필터·컨트롤러·GlobalExceptionHandler 까지 오지 않는다. Tomcat 이 상태 코드만 정하고, 본문은 Host 의
 * ErrorReportValve 가 쓴다. 기본 밸브는 HTML 을 쓰므로 이 클래스로 바꿔 끼운다({@link TomcatErrorReportConfig}).
 * 상태 코드는 Tomcat 이 정한 값 그대로 둔다. 본문이 이미 쓰인 응답(컨트롤러·오류 페이지가 답한 것)은 건드리지 않는다.
 *
 * <p>Tomcat 이 클래스 이름으로 만들기 때문에 Spring 빈이 아니다. 인자 없는 public 생성자가 있어야 한다.
 */
public class JsonErrorReportValve extends ErrorReportValve {

    @Override
    protected void report(Request request, Response response, Throwable throwable) {
        int status = response.getStatus();
        // 아래 세 조건과 쓰는 순서는 Tomcat ErrorReportValve.report 와 같다.
        if (status < 400 || response.getContentWritten() > 0 || !response.setErrorReported()) {
            return;
        }
        AtomicBoolean ioAllowed = new AtomicBoolean(false);
        response.getCoyoteResponse().action(ActionCode.IS_IO_ALLOWED, ioAllowed);
        if (!ioAllowed.get()) {
            return;
        }
        try {
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            Writer writer = response.getReporter();
            if (writer != null) {
                writer.write(body(status));
                response.finishResponse();
            }
        } catch (IOException | IllegalStateException e) {
            // 연결이 이미 끊겼으면 쓸 곳이 없다. Tomcat 기본 밸브도 여기서 그만둔다.
        }
    }

    /** 상태 코드에 맞는 공통 오류 코드의 본문. 문구에는 따옴표·역슬래시가 없어 그대로 이어 붙인다. */
    static String body(int status) {
        ErrorCode code = codeOf(status);
        return "{\"code\":\"" + code.name() + "\",\"message\":\"" + code.getMessage() + "\"}";
    }

    static ErrorCode codeOf(int status) {
        return switch (status) {
            case 401 -> ErrorCode.UNAUTHORIZED;
            case 403 -> ErrorCode.FORBIDDEN;
            case 404 -> ErrorCode.NOT_FOUND;
            default -> status >= 500 ? ErrorCode.INTERNAL_ERROR : ErrorCode.INVALID_INPUT;
        };
    }
}
