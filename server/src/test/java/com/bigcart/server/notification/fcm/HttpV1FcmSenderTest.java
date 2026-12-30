package com.bigcart.server.notification.fcm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.bigcart.server.notification.fcm.FcmSendException.Kind;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 이 PC 에 띄운 가짜 FCM 서버로 요청 모양, 오류 응답 처리, 타임아웃을 본다. 실제 FCM 은 부르지 않는다.
 * 오류 본문은 Firebase 문서 "FCM Error Codes"의 예시 모양이다.
 */
class HttpV1FcmSenderTest {

    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    static final Duration READ_TIMEOUT = Duration.ofMillis(500);

    HttpServer server;
    final List<String> requests = new CopyOnWriteArrayList<>();
    final List<String> authorizations = new CopyOnWriteArrayList<>();
    final CountDownLatch hang = new CountDownLatch(1);
    volatile int status = 200;
    volatile String responseBody = "{\"name\":\"projects/test/messages/1\"}";
    volatile boolean neverRespond;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/v1/projects/test/messages:send", exchange -> {
            requests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            authorizations.add(exchange.getRequestHeaders().getFirst("Authorization"));
            if (neverRespond) {
                try {
                    hang.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        hang.countDown();
        server.stop(0);
    }

    private HttpV1FcmSender sender() {
        return sender("http://127.0.0.1:" + server.getAddress().getPort() + "/v1/projects/test/messages:send");
    }

    private static HttpV1FcmSender sender(String url) {
        return new HttpV1FcmSender(() -> "test-access-token", url, CONNECT_TIMEOUT, READ_TIMEOUT);
    }

    private FcmSendException failureOf(Runnable call) {
        return catchThrowableOfType(FcmSendException.class, call::run);
    }

    @Test
    void 알림은_높은_우선순위로_신호는_보통_우선순위로_데이터만_보낸다() {
        HttpV1FcmSender sender = sender();

        assertThatCode(() -> sender.send("device-1", Map.of("type", "NOTICE"))).doesNotThrowAnyException();
        assertThatCode(() -> sender.sendSilent("device-2", Map.of("type", "SPLIT_ROOM_CHANGED"))).doesNotThrowAnyException();

        assertThat(requests).hasSize(2);
        assertThat(requests.get(0)).contains("\"token\":\"device-1\"", "\"priority\":\"high\"", "\"type\":\"NOTICE\"")
                .doesNotContain("\"notification\"");
        assertThat(requests.get(1)).contains("\"token\":\"device-2\"", "\"priority\":\"normal\"");
        assertThat(authorizations).containsOnly("Bearer test-access-token");
    }

    @Test
    void 등록이_풀린_토큰이라는_404_는_토큰을_지울_실패로_던진다() {
        status = 404;
        responseBody = FcmErrorResponseTest.fcmError(404, "NOT_FOUND", "UNREGISTERED", "Requested entity was not found.");

        FcmSendException e = failureOf(() -> sender().send("gone", Map.of("type", "NOTICE")));

        assertThat(e.kind()).isEqualTo(Kind.TOKEN_GONE);
        assertThat(e).hasMessage("HTTP 404 UNREGISTERED");
    }

    @Test
    void 잘못된_토큰이라는_400_은_토큰을_지울_실패로_보낸_값이_잘못됐다는_400_은_거절로_던진다() {
        status = 400;
        responseBody = FcmErrorResponseTest.INVALID_TOKEN;
        assertThat(failureOf(() -> sender().send("garbage", Map.of("type", "NOTICE"))).kind()).isEqualTo(Kind.TOKEN_GONE);

        responseBody = FcmErrorResponseTest.INVALID_VALUE;
        FcmSendException rejected = failureOf(() -> sender().send("device", Map.of("type", "NOTICE")));
        assertThat(rejected.kind()).isEqualTo(Kind.REJECTED);
        // FCM 이 돌려준 설명(보낸 값이 섞여 있다)은 예외 메시지에 넣지 않는다
        assertThat(rejected.getMessage()).doesNotContain("Invalid value");
    }

    @Test
    void 서버_오류_503_은_다시_보낼_실패로_던진다() {
        status = 503;
        responseBody = FcmErrorResponseTest.fcmError(503, "UNAVAILABLE", "UNAVAILABLE", "The service is currently unavailable.");

        FcmSendException e = failureOf(() -> sender().sendSilent("device", Map.of("type", "NOTICE")));

        assertThat(e.kind()).isEqualTo(Kind.RETRYABLE);
        assertThat(e).hasMessage("HTTP 503 UNAVAILABLE");
    }

    @Test
    void 응답이_오지_않으면_응답_타임아웃_뒤에_다시_보낼_실패로_끝난다() {
        neverRespond = true;
        HttpV1FcmSender sender = sender();

        // 타임아웃이 없으면 여기서 끝나지 않는다
        FcmSendException e = assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> failureOf(() -> sender.send("device", Map.of("type", "NOTICE"))));

        assertThat(e.kind()).isEqualTo(Kind.RETRYABLE);
        assertThat(e.getMessage()).startsWith("연결 오류(");
    }

    @Test
    void 연결을_받지_않는_주소면_다시_보낼_실패로_끝난다() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        HttpV1FcmSender sender = sender("http://127.0.0.1:" + closedPort + "/v1/projects/test/messages:send");

        FcmSendException e = assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> failureOf(() -> sender.send("device", Map.of("type", "NOTICE"))));

        assertThat(e.kind()).isEqualTo(Kind.RETRYABLE);
    }

    @Test
    void 액세스_토큰을_받지_못하면_FCM_을_부르지_않고_다시_보낼_실패로_끝난다() {
        HttpV1FcmSender sender = new HttpV1FcmSender(() -> {
            throw new IllegalStateException("토큰 발급 실패");
        }, "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/projects/test/messages:send",
                CONNECT_TIMEOUT, READ_TIMEOUT);

        FcmSendException e = failureOf(() -> sender.send("device", Map.of("type", "NOTICE")));

        assertThat(e.kind()).isEqualTo(Kind.RETRYABLE);
        assertThat(requests).isEmpty();
    }
}
