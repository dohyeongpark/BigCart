package com.bigcart.server.member.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestImages;
import com.bigcart.server.global.image.ImageDecodeSlots;
import com.jayway.jsonpath.JsonPath;
import com.zaxxer.hikari.HikariDataSource;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * 프로필 사진을 다시 만들어 저장하는 규칙 (실제 MySQL, 임시 업로드 폴더).
 * 올라온 파일을 그대로 두지 않고 사진으로 읽어 JPEG 로 다시 만든다. 사진 폴더는 로그인 없이 열린다.
 * 시드: 고객 2 = 김민지, 쇼퍼 3 = 이쇼퍼, 쇼퍼 4 = 박대기, 고객 101.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class ProfileImageReencodeIntegrationTest {

    static final String PROFILE_IMAGE = "/api/members/me/profile-image";
    static Path uploadDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
        uploadDir = Files.createTempDirectory("bigcart-uploads");
        registry.add("bigcart.upload-dir", uploadDir::toString);
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    @Test
    void 큰_PNG를_올리면_긴_변_720px의_JPEG로_다시_만들어_저장하고_파일_이름에_회원_번호가_없다() throws Exception {
        String url = uploadedUrl(upload(2, "image/png", TestImages.png(1600, 900)));

        assertThat(url).matches("/uploads/profile/[0-9a-f-]{36}\\.jpg");
        byte[] stored = Files.readAllBytes(file(url));
        assertThat(stored).as("JPEG 로 시작한다").startsWith((byte) 0xFF, (byte) 0xD8, (byte) 0xFF);
        BufferedImage image = TestImages.read(stored);
        assertThat(image.getWidth()).isEqualTo(720);
        assertThat(image.getHeight()).isEqualTo(405);
        assertThat(mvc.get().uri(url)).hasStatusOk().hasContentType("image/jpeg");
    }

    @Test
    void 세로로_긴_사진은_세로가_720px가_되고_작은_사진은_키우지_않는다() throws Exception {
        BufferedImage tall = TestImages.read(Files.readAllBytes(file(uploadedUrl(
                upload(2, "image/jpeg", TestImages.jpeg(900, 1600))))));
        assertThat(tall.getWidth()).isEqualTo(405);
        assertThat(tall.getHeight()).isEqualTo(720);

        BufferedImage small = TestImages.read(Files.readAllBytes(file(uploadedUrl(
                upload(2, "image/jpeg", TestImages.jpeg(64, 48))))));
        assertThat(small.getWidth()).isEqualTo(64);
        assertThat(small.getHeight()).isEqualTo(48);
    }

    static Stream<Arguments> 사진이_아닌_파일() {
        byte[] brokenJpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1, 2, 3};
        byte[] webp = {'R', 'I', 'F', 'F', 24, 0, 0, 0, 'W', 'E', 'B', 'P', 'V', 'P', '8', ' ', 0, 0, 0, 0};
        return Stream.of(
                Arguments.of("사진이라고 적어 보낸 HTML", "image/jpeg",
                        "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8)),
                Arguments.of("SVG", "image/svg+xml",
                        "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>"
                                .getBytes(StandardCharsets.UTF_8)),
                Arguments.of("GIF", "image/gif", "GIF89a\u0001\u0000\u0001\u0000".getBytes(StandardCharsets.ISO_8859_1)),
                Arguments.of("WebP", "image/webp", webp),
                Arguments.of("앞부분만 JPEG 인 깨진 파일", "image/jpeg", brokenJpeg),
                Arguments.of("빈 파일", "image/jpeg", new byte[0]),
                Arguments.of("2MB 를 넘는 파일", "image/jpeg", new byte[2 * 1024 * 1024 + 1]));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("사진이_아닌_파일")
    void 사진으로_읽히지_않거나_너무_크면_INVALID_INPUT이고_쓰던_사진과_폴더는_그대로다(
            String what, String contentType, byte[] content) throws Exception {
        String current = uploadedUrl(upload(101, "image/jpeg", TestImages.jpeg()));
        List<Path> before = storedFiles();

        assertThat(upload(101, contentType, content))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");

        assertThat(myProfileImageUrl(101)).isEqualTo(current);
        assertThat(storedFiles()).as("거절된 파일은 저장되지 않는다").isEqualTo(before);
    }

    @Test
    void 옛_이름으로_저장된_사진도_계속_열리고_바꾸거나_지우면_파일이_없어진다() throws Exception {
        // 고치기 전에는 올라온 바이트를 "회원번호-임의값.확장자" 로 그대로 저장했다
        String oldWebp = oldStyleImage(3, ".webp");
        assertThat(mvc.get().uri(oldWebp)).hasStatusOk().body().containsExactly(1, 2, 3);
        assertThat(myProfileImageUrl(3)).isEqualTo(oldWebp);

        String replaced = uploadedUrl(upload(3, "image/jpeg", TestImages.jpeg()));
        assertThat(file(oldWebp)).doesNotExist();
        assertThat(file(replaced)).exists();

        String oldPng = oldStyleImage(3, ".png");
        assertThat(mvc.delete().uri(PROFILE_IMAGE).header("X-User-Id", 3)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(file(oldPng)).doesNotExist();
        assertThat(myProfileImageUrl(3)).isNull();
    }

    @Test
    void 사진을_여는_동안에는_DB_연결도_회원_행_잠금도_쥐고_있지_않다() throws Exception {
        HikariDataSource pool = dataSource.unwrap(HikariDataSource.class);
        // 풀은 첫 연결 때 만들어진다. 이 테스트가 클래스에서 가장 먼저 돌아도 풀 상태를 읽을 수 있게 한 번 쓴다.
        jdbc.queryForObject("SELECT 1", Integer.class);
        CompletableFuture<MvcTestResult> uploading;
        // 사진을 여는 자리를 모두 차지해, 올린 사진이 "여는 중" 단계에서 멈춰 있게 한다
        try (ImageDecodeSlots.Held held = ImageDecodeSlots.occupyAll()) {
            uploading = CompletableFuture.supplyAsync(() -> upload(4, "image/jpeg", TestImages.jpeg()));
            await("올린 사진이 여는 자리를 기다린다", ImageDecodeSlots::hasWaiting);

            await("올리는 요청이 DB 연결을 쥐고 있지 않다", () -> pool.getHikariPoolMXBean().getActiveConnections() == 0);
            // 잠겨 있으면 NOWAIT 가 바로 오류를 낸다
            assertThat(jdbc.queryForObject("SELECT id FROM users WHERE id = 4 FOR UPDATE NOWAIT", Long.class))
                    .isEqualTo(4);
        }

        // 자리가 나면 그대로 저장된다
        String url = uploadedUrl(uploading.get(20, TimeUnit.SECONDS));
        assertThat(myProfileImageUrl(4)).isEqualTo(url);
        assertThat(file(url)).exists();
    }

    @Test
    void 거절되는_사진은_DB_연결이_하나도_남아_있지_않아도_기다리지_않고_INVALID_INPUT으로_끝난다() throws Exception {
        HikariDataSource pool = dataSource.unwrap(HikariDataSource.class);
        List<Connection> all = new ArrayList<>();
        try {
            for (int i = 0; i < pool.getMaximumPoolSize(); i++) {
                all.add(dataSource.getConnection());
            }
            // 트랜잭션을 열고 나서 사진을 본다면 이 요청은 연결을 얻으려고 기다리다 여기서 시간 초과로 실패한다
            CompletableFuture<MvcTestResult> sent = CompletableFuture.supplyAsync(() ->
                    upload(4, "image/jpeg", "<html></html>".getBytes(StandardCharsets.UTF_8)));
            assertThat(sent.get(10, TimeUnit.SECONDS))
                    .hasStatus(HttpStatus.BAD_REQUEST)
                    .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
        } finally {
            for (Connection connection : all) {
                connection.close();
            }
        }
    }

    // ---- 도우미 ----

    private MvcTestResult upload(long userId, String contentType, byte[] content) {
        MockMultipartFile image = new MockMultipartFile("image", "me", contentType, content);
        return mvc.perform(MockMvcRequestBuilders
                .multipart(HttpMethod.PUT, PROFILE_IMAGE).file(image).header("X-User-Id", userId));
    }

    private static String uploadedUrl(MvcTestResult uploaded) throws Exception {
        assertThat(uploaded).hasStatusOk();
        return JsonPath.read(uploaded.getResponse().getContentAsString(), "$.profileImageUrl");
    }

    private String myProfileImageUrl(long userId) throws Exception {
        MvcTestResult me = mvc.get().uri("/api/members/me").header("X-User-Id", userId).exchange();
        assertThat(me).hasStatusOk();
        return JsonPath.read(me.getResponse().getContentAsString(), "$.profileImageUrl");
    }

    /** 옛 방식의 파일(회원번호-임의값.확장자, 내용은 바이트 1 2 3)을 만들어 이 회원의 프로필 사진으로 둔다. */
    private String oldStyleImage(long userId, String extension) throws Exception {
        String url = "/uploads/profile/" + userId + "-" + UUID.randomUUID() + extension;
        Files.createDirectories(file(url).getParent());
        Files.write(file(url), new byte[] {1, 2, 3});
        jdbc.update("UPDATE users SET profile_image_url = ? WHERE id = ?", url, userId);
        return url;
    }

    private static List<Path> storedFiles() throws Exception {
        try (Stream<Path> files = Files.list(uploadDir.resolve("profile"))) {
            return files.sorted().toList();
        }
    }

    /** /uploads/profile/파일명 이 실제로 저장된 파일. */
    private static Path file(String imageUrl) {
        return uploadDir.resolve(imageUrl.substring("/uploads/".length()));
    }

    /** 조건이 참이 될 때까지, 길어도 2초 기다린다. 사진을 여는 자리는 3초 동안 기다리므로 그 안에 확인이 끝난다. */
    private static void await(String what, java.util.function.BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("2초 안에 이렇게 되지 않았다: " + what);
            }
            Thread.sleep(10);
        }
    }
}
