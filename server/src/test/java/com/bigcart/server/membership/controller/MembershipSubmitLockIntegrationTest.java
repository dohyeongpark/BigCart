package com.bigcart.server.membership.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestImages;
import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.Role;
import com.bigcart.server.membership.dto.MembershipStatusDto;
import com.bigcart.server.membership.service.MembershipService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.sql.DataSource;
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
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 회원권 제출이 사진을 여는 동안 DB 트랜잭션과 회원 행 잠금을 쥐지 않는지 보는 통합 테스트 (실제 MySQL).
 * 테스트가 다른 트랜잭션으로 그 쇼퍼의 회원 행을 잠가 두고 제출을 보낸다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class MembershipSubmitLockIntegrationTest {

    static Path uploadDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
        uploadDir = Files.createTempDirectory("bigcart-uploads-lock");
        registry.add("bigcart.upload-dir", uploadDir::toString);
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    MySQLContainer mysql;

    @Autowired
    DataSource dataSource;

    @Autowired
    MembershipService membershipService;

    @Test
    void 사진을_읽고_여는_동안에는_트랜잭션도_DB_연결도_쥐지_않는다() {
        long shopper = insertShopper();
        List<Boolean> transactionActive = new ArrayList<>();
        List<Object> boundConnection = new ArrayList<>();
        // 서비스는 사진 바이트를 꺼낸 바로 다음에 사진을 연다. 그 순간 이 스레드의 상태를 적어 둔다.
        MockMultipartFile image = new MockMultipartFile("image", "card.jpg", "image/jpeg", TestImages.jpeg()) {
            @Override
            public byte[] getBytes() throws IOException {
                transactionActive.add(TransactionSynchronizationManager.isActualTransactionActive());
                boundConnection.add(TransactionSynchronizationManager.getResource(dataSource));
                return super.getBytes();
            }
        };

        MembershipStatusDto status = membershipService.submit(new AuthUser(shopper, Role.SHOPPER), image);

        assertThat(status.status()).isEqualTo("PENDING");
        assertThat(transactionActive).containsExactly(false);
        assertThat(boundConnection).containsExactly((Object) null);
        assertThat(rowCount(shopper)).isEqualTo(1);
    }

    @Test
    void 회원_행이_잠겨_있어도_사진이_아닌_제출은_잠금을_기다리지_않고_거절한다() throws IOException {
        long shopper = insertShopper();
        byte[] notImage = "<html></html>".getBytes(StandardCharsets.UTF_8);

        // 사진을 잠금보다 먼저 열지 않으면 이 요청은 잠금이 풀릴 때까지 서 있다가 시간 초과로 실패한다
        MvcTestResult result = whileUserRowLocked(shopper,
                () -> CompletableFuture.supplyAsync(() -> submit(shopper, notImage)).get(10, TimeUnit.SECONDS));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
        assertThat(rowCount(shopper)).isZero();
        assertThat(filesOf(shopper)).isEmpty();
    }

    @Test
    void 이미_심사_중인_쇼퍼의_제출은_회원_행이_잠겨_있어도_바로_거절한다() {
        long shopper = insertShopper();
        assertThat(submit(shopper, TestImages.jpeg())).hasStatusOk();

        MvcTestResult result = whileUserRowLocked(shopper,
                () -> CompletableFuture.supplyAsync(() -> submit(shopper, TestImages.jpeg())).get(10, TimeUnit.SECONDS));

        assertThat(result).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("INVALID_STATUS");
        assertThat(rowCount(shopper)).isEqualTo(1);
    }

    @Test
    void 같은_쇼퍼가_동시에_두_번_내면_잠근_뒤에_다시_확인해_하나만_받는다() throws Exception {
        long shopper = insertShopper();

        // 두 요청 모두 잠금 없는 첫 확인과 사진 열기를 지나 회원 행 잠금 앞에 설 때까지 기다렸다가 잠금을 푼다
        List<CompletableFuture<MvcTestResult>> requests = whileUserRowLocked(shopper, () -> {
            List<CompletableFuture<MvcTestResult>> started = List.of(
                    CompletableFuture.supplyAsync(() -> submit(shopper, TestImages.jpeg())),
                    CompletableFuture.supplyAsync(() -> submit(shopper, TestImages.png())));
            awaitLockWaiters(2);
            assertThat(started).noneMatch(CompletableFuture::isDone);
            return started;
        });

        List<Integer> statuses = Stream.of(requests.get(0).get(10, TimeUnit.SECONDS), requests.get(1).get(10, TimeUnit.SECONDS))
                .map(result -> result.getResponse().getStatus()).sorted().toList();
        assertThat(statuses).containsExactly(200, 409);
        assertThat(rowCount(shopper)).isEqualTo(1);
        // 거절된 쪽은 파일을 쓰지 않는다
        assertThat(filesOf(shopper)).hasSize(1);
    }

    // ---- 도우미 ----

    private interface LockedAction<T> {
        T run() throws Exception;
    }

    /** 다른 트랜잭션으로 그 쇼퍼의 회원 행을 잠근 채 action 을 돌리고, 끝나면 잠금을 푼다. */
    private <T> T whileUserRowLocked(long userId, LockedAction<T> action) {
        return new TransactionTemplate(transactionManager).execute(status -> {
            jdbc.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", Long.class, userId);
            try {
                return action.run();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    /** 행 잠금을 기다리는 트랜잭션이 count 개가 될 때까지 기다린다. 테스트 계정으로는 볼 수 없어 root 로 본다. */
    private void awaitLockWaiters(int count) throws SQLException, InterruptedException {
        try (Connection root = DriverManager.getConnection(mysql.getJdbcUrl(), "root", mysql.getPassword());
                Statement statement = root.createStatement()) {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            int waiting = 0;
            while (System.nanoTime() < deadline) {
                try (ResultSet rs = statement.executeQuery(
                        "SELECT COUNT(*) FROM information_schema.innodb_trx WHERE trx_state = 'LOCK WAIT'")) {
                    rs.next();
                    waiting = rs.getInt(1);
                }
                if (waiting == count) {
                    return;
                }
                // innodb_trx 는 마지막으로 읽힌 지 0.1초가 지나야 새로 채워진다. 그보다 자주 읽으면 첫 결과에 묶인다.
                Thread.sleep(250);
            }
            assertThat(waiting).as("회원 행 잠금을 기다리는 제출 수").isEqualTo(count);
        }
    }

    private MvcTestResult submit(long shopper, byte[] bytes) {
        MockMultipartFile image = new MockMultipartFile("image", "card.jpg", "image/jpeg", bytes);
        return mvc.post().uri("/api/shoppers/membership").multipart().file(image)
                .header("X-User-Id", shopper).header("X-User-Role", "SHOPPER").exchange();
    }

    private long insertShopper() {
        return new SimpleJdbcInsert(jdbc).withTableName("users").usingGeneratedKeyColumns("id")
                .usingColumns("email", "password_hash", "name", "phone", "role")
                .executeAndReturnKey(java.util.Map.of(
                        "email", "lock-" + java.util.UUID.randomUUID() + "@bigcart.test",
                        "password_hash", "!no-login", "name", "잠금쇼퍼", "phone", "010-0000-0000", "role", "SHOPPER"))
                .longValue();
    }

    private int rowCount(long shopper) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM shopper_membership WHERE user_id = ?", Integer.class, shopper);
    }

    /** 회원권 사진 폴더에서 이 쇼퍼가 낸 사진 파일. */
    private static List<Path> filesOf(long shopper) throws IOException {
        Path dir = uploadDir.resolve("membership");
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(file -> file.getFileName().toString().startsWith(shopper + "-")).toList();
        }
    }
}
