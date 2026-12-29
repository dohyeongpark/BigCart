package com.bigcart.server.shopper.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestImages;
import com.bigcart.server.global.image.ImageDecodeSlots;
import com.zaxxer.hikari.HikariDataSource;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 문 앞 배달 사진은 DB 트랜잭션을 열기 전에, 주문을 잠그기 전에 연다. 사진을 여는 일이 느리거나 자리를 기다려도
 * DB 연결과 주문 잠금을 쥐고 있지 않다. 사진을 여는 자리를 테스트가 모두 차지해 "여는 중"인 상태를 만든다.
 * 시드: 고객 2, 승인 쇼퍼 3, 승인 전 쇼퍼 4, 매장 1.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class DoorPhotoBeforeTransactionIntegrationTest {

    static final long SHOPPER = 3;
    static final long OTHER_SHOPPER = 4;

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

    @Autowired
    PlatformTransactionManager transactionManager;

    final ExecutorService background = Executors.newSingleThreadExecutor();

    @AfterEach
    void stopBackground() {
        background.shutdownNow();
    }

    @Test
    void 사진을_여는_동안_DB_연결을_쥐지_않고_주문도_잠그지_않는다() throws Exception {
        long order = insertOrder("DELIVERING");
        Future<MvcTestResult> upload;
        try (ImageDecodeSlots.Held held = ImageDecodeSlots.occupyAll()) {
            upload = background.submit(() -> upload(SHOPPER, order, TestImages.jpeg()));
            awaitWaitingForSlot();

            // 요청은 사진을 열 자리를 기다리는 중이다. 이때 쥐고 있는 DB 연결이 없다.
            assertThat(dataSource.unwrap(HikariDataSource.class).getHikariPoolMXBean().getActiveConnections()).isZero();
            // 주문 행도 잠겨 있지 않다: 기다리지 않는 잠금(NOWAIT)이 바로 잡힌다.
            new TransactionTemplate(transactionManager).executeWithoutResult(tx ->
                    jdbc.queryForObject("SELECT id FROM orders WHERE id = ? FOR UPDATE NOWAIT", Long.class, order));
            assertThat(upload.isDone()).isFalse();
            assertThat(status(order)).isEqualTo("DELIVERING");
        }

        // 자리가 나면 그대로 끝난다.
        assertThat(upload.get(20, TimeUnit.SECONDS)).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("COMPLETED");
        assertThat(photoUrl(order)).startsWith("/uploads/door/" + order + "-").endsWith(".jpg");
    }

    @Test
    void 사진을_여는_사이에_주문_상태가_바뀌면_잠근_뒤_다시_확인해_거절하고_파일을_남기지_않는다() throws Exception {
        long order = insertOrder("DELIVERING");
        Future<MvcTestResult> upload;
        try (ImageDecodeSlots.Held held = ImageDecodeSlots.occupyAll()) {
            upload = background.submit(() -> upload(SHOPPER, order, TestImages.jpeg()));
            awaitWaitingForSlot();
            // 먼저 한 확인은 통과했다. 그 뒤에 다른 요청이 주문을 끝냈다.
            jdbc.update("UPDATE orders SET status = 'COMPLETED' WHERE id = ?", order);
        }

        assertThat(upload.get(20, TimeUnit.SECONDS)).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_STATUS");
        assertThat(photoUrl(order)).isNull();
        assertThat(savedFiles(order)).isZero();
    }

    @Test
    void 담당이_아니거나_배송_중이_아니면_사진을_열지_않고_바로_거절한다() {
        long order = insertOrder("DELIVERING");
        long paid = insertOrder("PAID");
        long missing = 987_654_321L;

        // 자리가 없어도 기다리지 않는다: 사진을 열기 전에 끝난다는 뜻이다(자리를 기다리면 3초 뒤 503 이다).
        try (ImageDecodeSlots.Held held = ImageDecodeSlots.occupyAll()) {
            assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
                assertThat(upload(OTHER_SHOPPER, order, TestImages.jpeg())).hasStatus(HttpStatus.FORBIDDEN)
                        .bodyJson().extractingPath("$.code").isEqualTo("FORBIDDEN");
                assertThat(upload(SHOPPER, paid, TestImages.jpeg())).hasStatus(HttpStatus.CONFLICT)
                        .bodyJson().extractingPath("$.code").isEqualTo("INVALID_STATUS");
                assertThat(upload(SHOPPER, missing, TestImages.jpeg())).hasStatus(HttpStatus.NOT_FOUND);
                assertThat(mvc.post().uri("/api/shopper/orders/" + order + "/door-delivered").multipart()
                        .file(new MockMultipartFile("photo", "door.jpg", "image/jpeg", TestImages.jpeg()))
                        .header("X-User-Id", 2).header("X-User-Role", "CUSTOMER").exchange())
                        .hasStatus(HttpStatus.FORBIDDEN);
                assertThat(upload(SHOPPER, order, new byte[0])).hasStatus(HttpStatus.BAD_REQUEST)
                        .bodyJson().extractingPath("$.message").isEqualTo("배달 완료 사진이 필요해요.");
            });
        }

        assertThat(status(order)).isEqualTo("DELIVERING");
        assertThat(status(paid)).isEqualTo("PAID");
        assertThat(savedFiles(order)).isZero();
    }

    @Test
    void 사진을_열_자리가_끝내_나지_않으면_503_SERVER_BUSY_이고_주문은_그대로다() {
        long order = insertOrder("DELIVERING");

        try (ImageDecodeSlots.Held held = ImageDecodeSlots.occupyAll()) {
            assertThat(upload(SHOPPER, order, TestImages.jpeg())).hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
                    .bodyJson().extractingPath("$.code").isEqualTo("SERVER_BUSY");
        }

        assertThat(status(order)).isEqualTo("DELIVERING");
        assertThat(photoUrl(order)).isNull();
        assertThat(savedFiles(order)).isZero();
        // 자리가 나면 같은 요청이 된다.
        assertThat(upload(SHOPPER, order, TestImages.jpeg())).hasStatusOk();
    }

    @Test
    void 너무_큰_사진은_거절하고_주문과_폴더를_그대로_둔다() {
        long order = insertOrder("DELIVERING");

        // 4097 × 3072: 화소 수 상한을 넘는다.
        assertThat(upload(SHOPPER, order, TestImages.png(4097, 3072))).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");

        assertThat(status(order)).isEqualTo("DELIVERING");
        assertThat(photoUrl(order)).isNull();
        assertThat(savedFiles(order)).isZero();
    }

    // ---- 도우미 ----

    private static void awaitWaitingForSlot() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (!ImageDecodeSlots.hasWaiting()) {
            assertThat(System.nanoTime()).as("올리기 요청이 사진을 열 자리를 기다리는 데까지 가지 않았다").isLessThan(deadline);
            Thread.sleep(10);
        }
    }

    private MvcTestResult upload(long shopper, long orderId, byte[] photo) {
        return mvc.post().uri("/api/shopper/orders/" + orderId + "/door-delivered").multipart()
                .file(new MockMultipartFile("photo", "door.jpg", "image/jpeg", photo))
                .header("X-User-Id", shopper).header("X-User-Role", "SHOPPER").exchange();
    }

    private String status(long order) {
        return jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, order);
    }

    private String photoUrl(long order) {
        return jdbc.queryForObject("SELECT delivery_photo_url FROM orders WHERE id = ?", String.class, order);
    }

    /** 이 주문의 배달 사진 파일 수. 다른 테스트가 남긴 파일은 세지 않는다. */
    private static long savedFiles(long order) {
        Path door = uploadDir.resolve("door");
        if (!Files.exists(door)) {
            return 0;
        }
        try (var files = Files.list(door)) {
            return files.filter(file -> file.getFileName().toString().startsWith(order + "-")).count();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private long insertOrder(String status) {
        Map<String, Object> order = new HashMap<>();
        order.put("customer_id", 2);
        order.put("shopper_id", SHOPPER);
        order.put("store_id", 1);
        order.put("status", status);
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
