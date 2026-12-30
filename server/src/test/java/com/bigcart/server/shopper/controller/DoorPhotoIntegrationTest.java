package com.bigcart.server.shopper.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestImages;
import java.awt.image.BufferedImage;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 문 앞 배달 사진은 올라온 바이트를 그대로 두지 않고, 사진으로 읽어 JPEG 로 다시 만든 것만 저장한다.
 * 이 폴더(/uploads/door)는 로그인 없이 열린다. 시드: 고객 2, 승인 쇼퍼 3, 매장 1.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class DoorPhotoIntegrationTest {

    static final long SHOPPER = 3;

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

    @Test
    void Content_Type_만_사진인_파일은_받지_않고_주문도_그대로_둔다() throws Exception {
        long order = insertDeliveringOrder();
        // 같은 클래스의 다른 테스트가 먼저 돌아 사진을 저장했을 수 있으므로, 시작할 때의 파일 수와 비교한다.
        long filesBefore = savedFiles();
        byte[] html = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8);
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>".getBytes(StandardCharsets.UTF_8);

        assertInvalid(upload(order, new MockMultipartFile("photo", "door.jpg", "image/jpeg", html)));
        assertInvalid(upload(order, new MockMultipartFile("photo", "door.svg", "image/svg+xml", svg)));
        assertInvalid(upload(order, new MockMultipartFile("photo", "door.jpg", "image/jpeg", new byte[] {1, 2, 3})));
        // 머리만 JPEG 인 파일
        byte[] fakeJpeg = Arrays.copyOf(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0}, 4 + html.length);
        System.arraycopy(html, 0, fakeJpeg, 4, html.length);
        assertInvalid(upload(order, new MockMultipartFile("photo", "door.jpg", "image/jpeg", fakeJpeg)));

        assertThat(jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, order)).isEqualTo("DELIVERING");
        assertThat(jdbc.queryForObject("SELECT delivery_photo_url FROM orders WHERE id = ?", String.class, order)).isNull();
        assertThat(savedFiles()).isEqualTo(filesBefore);
    }

    @Test
    void 사진은_Content_Type_과_파일_이름이_무엇이든_JPEG_로_다시_만들어_jpg_로_저장한다() throws Exception {
        long order = insertDeliveringOrder();
        // PNG 를 webp 라고 올려도 내용대로 읽어 JPEG 로 저장한다. 긴 변은 1600 으로 줄인다.
        MockMultipartFile photo = new MockMultipartFile("photo", "door.webp", "image/webp", TestImages.png(2000, 1000));

        assertThat(upload(order, photo)).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("COMPLETED");

        String url = jdbc.queryForObject("SELECT delivery_photo_url FROM orders WHERE id = ?", String.class, order);
        assertThat(url).startsWith("/uploads/door/" + order + "-").endsWith(".jpg");
        byte[] saved = Files.readAllBytes(uploadDir.resolve(url.substring("/uploads/".length())));
        assertThat(saved[0] & 0xFF).isEqualTo(0xFF);
        assertThat(saved[1] & 0xFF).isEqualTo(0xD8);
        BufferedImage image = TestImages.read(saved);
        assertThat(image.getWidth()).isEqualTo(1600);
        assertThat(image.getHeight()).isEqualTo(800);
        // 저장한 주소로 열면 JPEG 로 내려간다.
        assertThat(mvc.get().uri(url)).hasStatusOk().hasContentType("image/jpeg");
    }

    @Test
    void 사진_뒤에_덧붙인_내용은_저장되지_않는다() throws Exception {
        long order = insertDeliveringOrder();
        byte[] jpeg = TestImages.jpeg();
        byte[] tail = "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8);
        byte[] polyglot = Arrays.copyOf(jpeg, jpeg.length + tail.length);
        System.arraycopy(tail, 0, polyglot, jpeg.length, tail.length);

        assertThat(upload(order, new MockMultipartFile("photo", "door.jpg", "image/jpeg", polyglot))).hasStatusOk();

        String url = jdbc.queryForObject("SELECT delivery_photo_url FROM orders WHERE id = ?", String.class, order);
        byte[] saved = Files.readAllBytes(uploadDir.resolve(url.substring("/uploads/".length())));
        assertThat(new String(saved, StandardCharsets.ISO_8859_1)).doesNotContain("<script>");
        assertThat(TestImages.read(saved)).isNotNull();
    }

    // ---- 도우미 ----

    private static void assertInvalid(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
    }

    private MvcTestResult upload(long orderId, MockMultipartFile file) {
        return mvc.post().uri("/api/shopper/orders/" + orderId + "/door-delivered").multipart().file(file)
                .header("X-User-Id", SHOPPER).header("X-User-Role", "SHOPPER").exchange();
    }

    private static long savedFiles() throws Exception {
        Path door = uploadDir.resolve("door");
        if (!Files.exists(door)) {
            return 0;
        }
        try (var files = Files.list(door)) {
            return files.count();
        }
    }

    private long insertDeliveringOrder() {
        Map<String, Object> order = new HashMap<>();
        order.put("customer_id", 2);
        order.put("shopper_id", SHOPPER);
        order.put("store_id", 1);
        order.put("status", "DELIVERING");
        order.put("address", "대구광역시 북구 복현로 100 (가상 주소)");
        order.put("address_lat", new BigDecimal("35.8945000"));
        order.put("address_lng", new BigDecimal("128.6205000"));
        order.put("fee_rate", new BigDecimal("0.100"));
        order.put("item_amount", 21990);
        order.put("fee", 2199);
        order.put("delivery_fee", 3500);
        order.put("approved_amount", 27689);
        return new SimpleJdbcInsert(jdbc).withTableName("orders")
                .usingColumns(order.keySet().toArray(String[]::new))
                .usingGeneratedKeyColumns("id").executeAndReturnKey(order).longValue();
    }
}
