package com.bigcart.server.global.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * Spring 에 닿기 전에 Tomcat 이 거절하는 요청도 {code, message} JSON 으로 답하는지 실제 Tomcat 으로 확인한다.
 * MockMvc 는 Tomcat 을 거치지 않아 이 오류를 만들지 못한다. 주소·헤더 상한은 Tomcat 기본값 8KB 다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(MySqlTestcontainersConfig.class)
class TomcatErrorResponseIntegrationTest {

    static final int HEADER_LIMIT = 8 * 1024;

    @LocalServerPort
    int port;

    @Test
    void 주소가_8KB를_넘으면_400과_JSON_오류_본문을_준다() throws Exception {
        String response = exchange("GET /api/products?keyword=" + "a".repeat(HEADER_LIMIT) + " HTTP/1.1\r\n"
                + "Host: localhost\r\n\r\n");

        assertJsonInvalidInput(response);
    }

    @Test
    void 헤더가_8KB를_넘어도_400과_JSON_오류_본문을_준다() throws Exception {
        String response = exchange("GET /api/stores HTTP/1.1\r\nHost: localhost\r\n"
                + "X-Padding: " + "a".repeat(HEADER_LIMIT) + "\r\n\r\n");

        assertJsonInvalidInput(response);
    }

    @Test
    void 요청_줄이_깨진_요청도_400과_JSON_오류_본문을_준다() throws Exception {
        String response = exchange("GET /api/stores?a=\u0001 HTTP/1.1\r\nHost: localhost\r\n\r\n");

        assertJsonInvalidInput(response);
    }

    @Test
    void 상한_안의_요청은_전처럼_컨트롤러가_답한다() throws Exception {
        String response = exchange("GET /api/stores HTTP/1.1\r\nHost: localhost\r\n"
                + "X-Padding: " + "a".repeat(HEADER_LIMIT / 2) + "\r\nConnection: close\r\n\r\n");

        assertThat(response).startsWith("HTTP/1.1 200").contains("\"name\":");
    }

    @Test
    void 없는_주소는_전처럼_404_NOT_FOUND다() throws Exception {
        String response = exchange("GET /api/no-such-path HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n");

        assertThat(response).startsWith("HTTP/1.1 404").contains("\"code\":\"NOT_FOUND\"");
    }

    private static void assertJsonInvalidInput(String response) {
        assertThat(response).startsWith("HTTP/1.1 400");
        assertThat(response.toLowerCase()).contains("content-type: application/json");
        assertThat(response).contains("{\"code\":\"INVALID_INPUT\",\"message\":\"요청 값이 올바르지 않아요.\"}");
        assertThat(response).doesNotContain("<html", "<!doctype", "Tomcat");
    }

    /** 요청을 그대로 보내고, 서버가 연결을 닫을 때까지(또는 오류 본문의 닫는 괄호까지) 받은 응답을 돌려준다. */
    private String exchange(String request) throws IOException {
        try (Socket socket = new Socket("localhost", port)) {
            socket.setSoTimeout(5_000);
            OutputStream out = socket.getOutputStream();
            out.write(request.getBytes(StandardCharsets.ISO_8859_1));
            out.flush();
            InputStream in = socket.getInputStream();
            ByteArrayOutputStream response = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            try {
                for (int read; (read = in.read(buffer)) > 0; ) {
                    response.write(buffer, 0, read);
                }
            } catch (SocketTimeoutException e) {
                throw new AssertionError("5초 안에 답이 끝나지 않았다. 받은 것: " + response.toString(StandardCharsets.UTF_8), e);
            } catch (IOException e) {
                // 서버가 요청을 다 읽지 않고 닫으면 연결이 끊겼다고 나올 수 있다. 그때까지 받은 것으로 확인한다.
            }
            return response.toString(StandardCharsets.UTF_8);
        }
    }
}
