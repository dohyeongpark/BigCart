package com.bigcart.server.catalog.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.catalog.dto.CatalogDto;
import com.bigcart.server.catalog.service.CatalogService;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 카탈로그 스냅샷을 버전마다 한 번만 만들어 메모리에 두는 동작.
 * 다른 스레드와 서버의 다음 요청이 보도록 상품과 버전을 실제로 커밋해 바꾼다.
 * 설정이 같은 테스트 클래스(CatalogApiIntegrationTest 등)와 Spring 컨텍스트·DB 를 함께 쓰므로, 각 테스트는 끝날 때
 * 상품 1의 이름, 버전, 버전 행의 updated_at 을 되돌린다. updated_at 은 새벽 버전 올리기가 "버전을 정한 뒤 수령 완료된
 * 주문이 있는가"를 볼 때 쓰는 값이라, 지금 시각으로 남기면 같은 초에 도는 그 테스트가 버전을 올리지 못한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class CatalogSnapshotCacheIntegrationTest {

    static final long PRODUCT = 1;

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    CatalogService catalogService;

    @Autowired
    TransactionTemplate tx;

    @Test
    void 버전이_같으면_상품이_바뀌어도_둔_스냅샷을_주고_버전이_오르거나_내리면_새로_만든다() {
        long version = currentVersion();
        String name = productName();
        LocalDateTime versionSetAt = versionSetAt();
        try {
            assertSnapshot(version, name);

            // 버전을 올리지 않고 상품만 바꾸면 둔 것이 그대로 나간다
            rename("이름만 바꾼 상품");
            assertSnapshot(version, name);
            assertThat(mvc.get().uri("/api/catalog?version=" + version)).hasStatus(HttpStatus.NOT_MODIFIED);

            // 버전을 올리면 새 내용
            setVersion(version + 2);
            assertSnapshot(version + 2, "이름만 바꾼 상품");
            assertThat(mvc.get().uri("/api/catalog?version=" + version))
                    .hasStatusOk()
                    .bodyJson().extractingPath("$.version").isEqualTo((int) (version + 2));
            assertThat(mvc.get().uri("/api/catalog?version=" + (version + 2))).hasStatus(HttpStatus.NOT_MODIFIED);

            // 버전이 내려가도(DB 를 되돌린 경우) 같지 않으니 새 내용
            changeTogether(version + 1, "버전을 내린 상품");
            assertSnapshot(version + 1, "버전을 내린 상품");
            assertThat(mvc.get().uri("/api/catalog?version=" + (version + 2)))
                    .hasStatusOk()
                    .bodyJson().extractingPath("$.version").isEqualTo((int) (version + 1));
        } finally {
            restore(version, name, versionSetAt);
        }
        assertSnapshot(version, name);
    }

    /**
     * 쓰는 쪽은 "상품 1의 이름 = 버전 번호"가 되게 이름과 버전을 한 트랜잭션에서 올렸다 내렸다 한다.
     * 그동안 여러 스레드가 받은 스냅샷마다 버전과 이름이 짝이 맞아야 한다.
     */
    @Test
    void 버전이_바뀌는_동안_동시에_받아도_버전과_내용이_맞는다() throws Exception {
        long base = currentVersion();
        String name = productName();
        LocalDateTime versionSetAt = versionSetAt();
        int readers = 6;
        int steps = 20;
        AtomicBoolean writing = new AtomicBoolean(true);
        Set<Long> seenVersions = ConcurrentHashMap.newKeySet();
        ExecutorService pool = Executors.newFixedThreadPool(readers);
        try {
            List<Future<List<String>>> results = new ArrayList<>();
            for (int i = 0; i < readers; i++) {
                results.add(pool.submit(() -> {
                    List<String> wrong = new ArrayList<>();
                    do {
                        CatalogDto snapshot = catalogService.getSnapshot();
                        seenVersions.add(snapshot.version());
                        String expected = snapshot.version() == base ? name : marker(snapshot.version());
                        String actual = snapshot.items().get(0).name();
                        if (snapshot.items().get(0).id() != PRODUCT || !expected.equals(actual)) {
                            wrong.add("버전 " + snapshot.version() + " 에 이름 " + actual);
                        }
                    } while (writing.get());
                    return wrong;
                }));
            }
            for (int i = 1; i <= steps; i++) {
                changeTogether(base + i, marker(base + i));
                Thread.sleep(5);
            }
            for (int i = steps - 1; i >= 1; i--) {
                changeTogether(base + i, marker(base + i));
                Thread.sleep(5);
            }
            writing.set(false);

            for (Future<List<String>> result : results) {
                assertThat(result.get(30, TimeUnit.SECONDS)).isEmpty();
            }
            assertThat(seenVersions).as("읽는 쪽이 바뀌는 버전을 실제로 여러 개 봤어야 한다").hasSizeGreaterThan(2);
        } finally {
            writing.set(false);
            pool.shutdownNow();
            restore(base, name, versionSetAt);
        }
        assertSnapshot(base, name);
    }

    private static String marker(long version) {
        return "버전 " + version + " 의 상품";
    }

    private void assertSnapshot(long version, String firstItemName) {
        assertThat(mvc.get().uri("/api/catalog"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.version").isEqualTo((int) version);
                    json.assertThat().extractingPath("$.items[0].id").isEqualTo((int) PRODUCT);
                    json.assertThat().extractingPath("$.items[0].name").isEqualTo(firstItemName);
                });
    }

    private long currentVersion() {
        return Long.parseLong(jdbc.queryForObject(
                "SELECT setting_value FROM app_setting WHERE setting_key = 'catalog_version'", String.class));
    }

    private LocalDateTime versionSetAt() {
        return jdbc.queryForObject(
                "SELECT updated_at FROM app_setting WHERE setting_key = 'catalog_version'", LocalDateTime.class);
    }

    private String productName() {
        return jdbc.queryForObject("SELECT name FROM product WHERE id = ?", String.class, PRODUCT);
    }

    private void rename(String name) {
        jdbc.update("UPDATE product SET name = ? WHERE id = ?", name, PRODUCT);
    }

    private void setVersion(long version) {
        jdbc.update("UPDATE app_setting SET setting_value = ? WHERE setting_key = 'catalog_version'",
                String.valueOf(version));
    }

    /** 이름과 버전을 한 트랜잭션에서 바꾼다(상품 데이터를 바꾸면 버전도 같이 바꾼다는 운영 규칙과 같다). */
    private void changeTogether(long version, String name) {
        tx.executeWithoutResult(status -> {
            rename(name);
            setVersion(version);
        });
    }

    /** 테스트를 시작할 때의 이름·버전·버전을 정한 시각으로 한 트랜잭션에서 되돌린다. */
    private void restore(long version, String name, LocalDateTime versionSetAt) {
        tx.executeWithoutResult(status -> {
            rename(name);
            jdbc.update("UPDATE app_setting SET setting_value = ?, updated_at = ? WHERE setting_key = 'catalog_version'",
                    String.valueOf(version), versionSetAt);
        });
    }
}
