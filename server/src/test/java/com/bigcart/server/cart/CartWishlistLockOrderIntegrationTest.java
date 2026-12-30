package com.bigcart.server.cart;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import java.sql.Connection;
import java.sql.Statement;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * 장바구니·찜에 새 상품을 넣을 때의 잠금 순서(상품 → 회원)를 고정한다.
 * 배달 완료(ShopperOrderServiceImpl.completeAtDoor)는 상품 누적 주문 수를 바꾼 뒤 고객의 Stamp 를 올린다.
 * 담기가 회원 행을 먼저 잡고 상품을 기다리면 둘이 서로 기다려 한쪽이 교착(1213)으로 실패한다.
 * 시드: 고객 2(민지), 상품 2(아몬드).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class CartWishlistLockOrderIntegrationTest {

    static final long MINJI = 2;
    static final long ALMONDS = 2;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    @BeforeEach
    void 장바구니와_찜을_비운다() {
        jdbc.update("DELETE FROM cart_item");
        jdbc.update("DELETE FROM wishlist");
    }

    @ParameterizedTest
    @ValueSource(strings = {"cart_item", "wishlist"})
    void 배달_완료가_상품을_잠근_동안_새로_담으면_회원_행을_잡지_않고_기다렸다가_담긴다(String table) throws Exception {
        try (ExecutorService pool = Executors.newSingleThreadExecutor();
             Connection delivery = dataSource.getConnection();
             Statement sql = delivery.createStatement()) {
            delivery.setAutoCommit(false);
            try {
                sql.execute("SET SESSION innodb_lock_wait_timeout = 10");
                // 배달 완료가 잠그는 순서 그대로: 먼저 상품 누적 주문 수
                sql.executeUpdate("UPDATE product SET total_order_count = total_order_count + 1 WHERE id = " + ALMONDS);

                Future<Integer> put = pool.submit(() -> put(table).exchange().getResponse().getStatus());
                waitUntilRunning("%FROM product%FOR SHARE%");
                assertThat(put).isNotDone();

                // 그다음 고객의 Stamp. 담기가 회원 행을 먼저 잡고 상품을 기다리는 중이면 여기서 교착이 난다.
                sql.executeUpdate("UPDATE users SET stamp_count = stamp_count + 1 WHERE id = " + MINJI);
                // 시드 값을 바꾸지 않게 되돌린다. 잠금이 풀리는 것은 커밋과 같다.
                delivery.rollback();

                assertThat(put.get(10, TimeUnit.SECONDS)).isEqualTo(204);
            } finally {
                delivery.rollback();
            }
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE user_id = ? AND product_id = ?",
                Integer.class, MINJI, ALMONDS)).isEqualTo(1);
    }

    private MockMvcTester.MockMvcRequestBuilder put(String table) {
        MockMvcTester.MockMvcRequestBuilder request = table.equals("cart_item")
                ? mvc.put().uri("/api/cart/" + ALMONDS).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":1}")
                : mvc.put().uri("/api/wishlist/" + ALMONDS);
        return request.header("X-User-Id", MINJI).header("X-User-Role", "CUSTOMER");
    }

    /** 다른 연결이 이 SQL 을 실행하는(잠금을 기다리는) 중이 될 때까지, 길어도 3초만 기다린다. */
    private void waitUntilRunning(String sqlLike) {
        long deadline = System.nanoTime() + 3_000_000_000L;
        while (System.nanoTime() < deadline && jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.processlist"
                + " WHERE id != CONNECTION_ID() AND info LIKE ?", Integer.class, sqlLike) < 1) {
            Thread.onSpinWait();
        }
    }
}
