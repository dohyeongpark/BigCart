package com.bigcart.server.global.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 요청 본문 상한과 사진 올리기를 실제 Tomcat 으로 확인한다.
 * MockMvc 는 본문을 통째로 메모리에 넣고 multipart 도 미리 풀어 주므로, "다 읽기 전에 끊는다"와
 * "로그인 전에는 사진을 받지 않는다"를 재현하지 못한다. 시드: 고객 2.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(MySqlTestcontainersConfig.class)
class RequestBodyLimitIntegrationTest {

    static final long CUSTOMER = 2;
    static final int LIMIT = 64 * 1024;
    static final String TOO_LARGE = "요청이 너무 커요.";
    static final String BOUNDARY = "----bigcart-test-boundary";

    static Path uploadDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
        uploadDir = Files.createTempDirectory("bigcart-uploads");
        registry.add("bigcart.upload-dir", uploadDir::toString);
    }

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    final HttpClient client = HttpClient.newHttpClient();

    @BeforeEach
    void 배송지를_비운다() {
        jdbc.update("DELETE FROM user_address");
    }

    // ---- 사진이 아닌 요청 ----

    @Test
    void 상한까지는_받고_1바이트라도_넘으면_400으로_거절한다() throws Exception {
        HttpResponse<String> atLimit = send(json("/api/addresses", addressBody(LIMIT)));
        assertThat(atLimit.statusCode()).as(atLimit.body()).isEqualTo(201);

        HttpResponse<String> over = send(json("/api/addresses", addressBody(LIMIT + 1)));
        assertTooLarge(over);
        assertThat(addressCount()).isEqualTo(1);
    }

    @Test
    void 길이를_알리지_않고_나눠_보낸_본문도_상한을_넘으면_400이다() throws Exception {
        // ofInputStream 은 Content-Length 없이 chunked 로 보낸다.
        byte[] small = addressBody(2_000);
        HttpResponse<String> ok = send(request("/api/addresses").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(small))));
        assertThat(ok.statusCode()).as(ok.body()).isEqualTo(201);

        // 상한을 넘는 순간 서버가 읽기를 멈추고 답한다. 남은 본문이 아주 크면(수 MB) 서버가 연결을 끊어
        // 보내는 쪽이 답 대신 연결 오류를 볼 수 있어서, 답까지 확인하는 이 테스트는 200KB 로 한다.
        byte[] big = addressBody(200 * 1024);
        HttpResponse<String> over = send(request("/api/addresses").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(big))));
        assertTooLarge(over);
        assertThat(addressCount()).isEqualTo(1);
    }

    @Test
    void 아주_큰_본문은_다_받기_전에_답한다() throws Exception {
        // 100MB 를 보내겠다고 알리고 64KB 만 보낸 채 답을 기다린다. 서버가 본문을 다 읽으려 하면 답이 오지 않는다.
        String head = "POST /api/addresses HTTP/1.1\r\nHost: localhost\r\nX-User-Id: 2\r\nX-User-Role: CUSTOMER\r\n"
                + "Content-Type: application/json\r\nContent-Length: " + (100L * 1024 * 1024) + "\r\n\r\n";

        String response = rawExchange(head, new byte[LIMIT]);

        assertThat(response).startsWith("HTTP/1.1 400").contains("INVALID_INPUT");
        assertThat(addressCount()).isZero();
    }

    @Test
    void 로그인하지_않은_큰_요청도_같은_상한으로_거절한다() throws Exception {
        HttpResponse<String> response = client.send(HttpRequest.newBuilder(uri("/api/auth/login"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(new byte[LIMIT + 1])).build(),
                HttpResponse.BodyHandlers.ofString());
        assertTooLarge(response);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/addresses", "/api/auth/login", "/admin/login", "/api/members/me/nickname"})
    void 사진을_받지_않는_주소는_multipart_로_보내도_상한을_넘지_못한다(String path) throws Exception {
        HttpResponse<String> response = send(request(path)
                .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                .POST(HttpRequest.BodyPublishers.ofByteArray(multipart("image", noiseJpeg()))));
        assertTooLarge(response);
    }

    // ---- 사진 올리기 ----

    @Test
    void 사진_올리기는_상한보다_커도_받는다() throws Exception {
        byte[] photo = noiseJpeg();
        assertThat(photo.length).isGreaterThan(LIMIT);

        HttpResponse<String> response = send(profileImage(multipart("image", photo)));

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT profile_image_url FROM users WHERE id = ?", String.class, CUSTOMER))
                .startsWith("/uploads/profile/");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "PUT /api/members/me/profile-image",
            "POST /api/shoppers/membership",
            "POST /api/shopper/orders/1/door-delivered",
    })
    void 로그인하지_않은_사진_올리기는_사진을_받지_않고_401로_답한다(String target) throws Exception {
        // 19MB 를 보내겠다고 알리고 앞부분 64KB 만 보낸다. 서버가 multipart 를 먼저 풀려고 하면 나머지를 기다리느라 답이 오지 않는다.
        String head = target + " HTTP/1.1\r\nHost: localhost\r\n"
                + "Content-Type: multipart/form-data; boundary=" + BOUNDARY + "\r\n"
                + "Content-Length: " + (19L * 1024 * 1024) + "\r\n\r\n";
        byte[] firstPart = java.util.Arrays.copyOf(multipart("image", new byte[LIMIT]), LIMIT);

        String response = rawExchange(head, firstPart);

        assertThat(response).startsWith("HTTP/1.1 401").contains("UNAUTHORIZED");
        assertThat(uploadedFiles()).isZero();
    }

    @Test
    void 사진이_10MB를_넘으면_전처럼_400이다() throws Exception {
        HttpResponse<String> response = send(profileImage(multipart("image", new byte[10 * 1024 * 1024 + 1])));

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("INVALID_INPUT", "10MB");
    }

    @Test
    void 빈_사진과_사진_파트가_없는_요청은_전처럼_400이다() throws Exception {
        HttpResponse<String> empty = send(profileImage(multipart("image", new byte[0])));
        assertThat(empty.statusCode()).isEqualTo(400);
        assertThat(empty.body()).contains("INVALID_INPUT");

        HttpResponse<String> otherPart = send(profileImage(multipart("other", noiseJpeg())));
        assertThat(otherPart.statusCode()).isEqualTo(400);
        assertThat(otherPart.body()).contains("INVALID_INPUT");
    }

    // ---- 응답 헤더 ----

    @Test
    void 공개_업로드_폴더의_파일은_형식을_추측하지_못하게_내려준다() throws Exception {
        Files.createDirectories(uploadDir.resolve("door"));
        Files.write(uploadDir.resolve("door/header-check.jpg"), noiseJpeg());

        HttpResponse<String> response = client.send(HttpRequest.newBuilder(uri("/uploads/door/header-check.jpg")).build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
        assertThat(response.headers().firstValue("Content-Type")).hasValue("image/jpeg");
    }

    // ---- 도우미 ----

    private void assertTooLarge(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
        assertThat(response.body()).contains("\"code\":\"INVALID_INPUT\"").contains(TOO_LARGE);
    }

    /** 정상 배송지에 모르는 칸을 붙여 전체가 딱 size 바이트인 JSON. */
    private static byte[] addressBody(int size) {
        String head = "{\"label\":\"집\",\"zonecode\":\"41585\",\"roadAddress\":\"대구 북구 가상로 1\",\"pad\":\"";
        String tail = "\"}";
        int pad = size - head.getBytes(StandardCharsets.UTF_8).length - tail.length();
        return (head + "x".repeat(pad) + tail).getBytes(StandardCharsets.UTF_8);
    }

    /** 잘 압축되지 않는 그림이라 파일이 상한(64KB)보다 크다. */
    private static byte[] noiseJpeg() throws IOException {
        BufferedImage image = new BufferedImage(640, 480, BufferedImage.TYPE_INT_RGB);
        Random random = new Random(7);
        for (int y = 0; y < 480; y++) {
            for (int x = 0; x < 640; x++) {
                image.setRGB(x, y, random.nextInt(0xFFFFFF));
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpeg", out);
        return out.toByteArray();
    }

    private static byte[] multipart(String partName, byte[] file) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(("--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"" + partName
                + "\"; filename=\"photo.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(file);
        out.write(("\r\n--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    private HttpRequest.Builder profileImage(byte[] body) {
        return request("/api/members/me/profile-image")
                .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                .PUT(HttpRequest.BodyPublishers.ofByteArray(body));
    }

    private HttpRequest.Builder json(String path, byte[] body) {
        return request(path).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body));
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(uri(path)).header("X-User-Id", String.valueOf(CUSTOMER)).header("X-User-Role", "CUSTOMER");
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    /** 머리와 본문 앞부분만 보내고, 나머지는 보내지 않은 채 받은 응답을 돌려준다. 5초 안에 답이 없으면 실패. */
    private String rawExchange(String head, byte[] firstBodyBytes) throws IOException {
        try (Socket socket = new Socket("localhost", port)) {
            socket.setSoTimeout(5_000);
            OutputStream out = socket.getOutputStream();
            out.write(head.getBytes(StandardCharsets.ISO_8859_1));
            out.write(firstBodyBytes);
            out.flush();
            InputStream in = socket.getInputStream();
            ByteArrayOutputStream response = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            try {
                // 오류 본문({"code":…})의 닫는 괄호까지 읽는다.
                for (int read; (read = in.read(buffer)) > 0; ) {
                    response.write(buffer, 0, read);
                    if (response.toString(StandardCharsets.UTF_8).contains("}")) {
                        break;
                    }
                }
            } catch (SocketTimeoutException e) {
                throw new AssertionError("5초 안에 답이 오지 않았다. 받은 것: " + response.toString(StandardCharsets.UTF_8), e);
            }
            return response.toString(StandardCharsets.UTF_8);
        }
    }

    private int addressCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM user_address WHERE user_id = ?", Integer.class, CUSTOMER);
    }

    private static long uploadedFiles() throws IOException {
        try (var files = Files.walk(uploadDir)) {
            return files.filter(Files::isRegularFile).filter(file -> !file.getFileName().toString().equals("header-check.jpg"))
                    .filter(file -> !file.getParent().getFileName().toString().equals("profile")).count();
        }
    }
}
