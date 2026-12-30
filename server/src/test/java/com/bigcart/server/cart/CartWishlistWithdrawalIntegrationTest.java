package com.bigcart.server.cart;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 탈퇴와 겹친 장바구니 담기·찜하기. 로그인 확인(토큰)은 서비스 트랜잭션 밖에서 한 번만 하므로,
 * 그 확인을 지난 요청이 탈퇴 뒤에 저장되면 탈퇴하면서 비운 장바구니·찜에 행이 다시 생긴다.
 * 테스트마다 새로 가입한 고객을 쓴다. 상품 2(아몬드), 18(원두).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class CartWishlistWithdrawalIntegrationTest {

    static final String PASSWORD = "password123";
    static final AtomicInteger SEQUENCE = new AtomicInteger();
    static final long ALMONDS = 2;
    static final long COFFEE_BEANS = 18;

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

    /** 방금 가입해 로그인한 고객. */
    record Member(long id, String token) {
    }

    @Test
    void 로그인_확인을_지난_뒤에_탈퇴한_회원의_담기와_찜하기는_401이고_행이_생기지_않는다() {
        Member member = signUpAndLogin();
        assertThat(withToken(member, putCart(ALMONDS))).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(withToken(member, mvc.put().uri("/api/wishlist/" + ALMONDS))).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(withdraw(member)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(rows("cart_item", member)).isZero();
        assertThat(rows("wishlist", member)).isZero();

        // 개발용 헤더는 토큰 확인(탈퇴 여부 포함)을 거치지 않는다. 로그인 확인을 이미 지난 요청이 서비스에 닿은 것과 같다.
        assertThat(asLoggedIn(member, putCart(COFFEE_BEANS)))
                .hasStatus(HttpStatus.UNAUTHORIZED).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        assertThat(asLoggedIn(member, mvc.put().uri("/api/wishlist/" + COFFEE_BEANS)))
                .hasStatus(HttpStatus.UNAUTHORIZED).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");

        assertThat(rows("cart_item", member)).isZero();
        assertThat(rows("wishlist", member)).isZero();
    }

    @Test
    void 탈퇴가_회원_행을_기다리는_동안_들어온_담기와_찜하기는_탈퇴_뒤에_행을_남기지_않는다() throws Exception {
        Member member = signUpAndLogin();
        assertThat(withToken(member, putCart(ALMONDS))).hasStatus(HttpStatus.NO_CONTENT);

        Future<Integer> withdrawal;
        Future<Integer> cart;
        Future<Integer> wish;
        try (ExecutorService pool = Executors.newFixedThreadPool(3); Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            try (PreparedStatement lock = holder.prepareStatement("SELECT id FROM users WHERE id = ? FOR UPDATE")) {
                lock.setLong(1, member.id());
                lock.executeQuery();
            }
            // 탈퇴가 먼저 회원 행 잠금을 기다리게 한 뒤, 같은 토큰으로 담기와 찜하기를 보낸다(둘 다 로그인 확인을 지난다).
            withdrawal = pool.submit(() -> withdraw(member).getResponse().getStatus());
            waitUntilRunning("%FROM users%FOR UPDATE%", 1);
            cart = pool.submit(() -> withToken(member, putCart(COFFEE_BEANS)).getResponse().getStatus());
            wish = pool.submit(() -> withToken(member, mvc.put().uri("/api/wishlist/" + COFFEE_BEANS))
                    .getResponse().getStatus());
            waitUntilRunning("%FROM users%FOR SHARE%", 2);
            holder.commit();

            assertThat(withdrawal.get(20, TimeUnit.SECONDS)).isEqualTo(204);
            // 탈퇴가 먼저 끝나면 401 이다. 느린 환경에서 담기가 먼저 끝났으면 204 이고 탈퇴가 그 행까지 지운다.
            assertThat(cart.get(20, TimeUnit.SECONDS)).isIn(401, 204);
            assertThat(wish.get(20, TimeUnit.SECONDS)).isIn(401, 204);
        }

        assertThat(jdbc.queryForObject("SELECT withdrawn_at IS NOT NULL FROM users WHERE id = ?", Boolean.class,
                member.id())).isTrue();
        assertThat(rows("cart_item", member)).isZero();
        assertThat(rows("wishlist", member)).isZero();
    }

    // ---- 도우미 ----

    private int rows(String table, Member member) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE user_id = ?", Integer.class, member.id());
    }

    /** 다른 연결 count 개가 이 SQL 을 실행하는(잠금을 기다리는) 중이 될 때까지, 길어도 5초만 기다린다. */
    private void waitUntilRunning(String sqlLike, int count) {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (System.nanoTime() < deadline && jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.processlist"
                + " WHERE id != CONNECTION_ID() AND info LIKE ?", Integer.class, sqlLike) < count) {
            Thread.onSpinWait();
        }
    }

    private Member signUpAndLogin() {
        int n = SEQUENCE.incrementAndGet();
        String email = "cart-withdraw" + n + "@bigcart.test";
        assertThat(post("/api/auth/signup", "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD
                + "\",\"name\":\"담기탈퇴\",\"phone\":\"" + String.format("010-78%02d-%04d", n, n)
                + "\",\"role\":\"CUSTOMER\"}")).hasStatus(HttpStatus.CREATED);
        MvcTestResult loggedIn = post("/api/auth/login", "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}");
        assertThat(loggedIn).hasStatusOk();
        long id = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
        String body = new String(loggedIn.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        return new Member(id, JsonPath.read(body, "$.accessToken"));
    }

    private MvcTestResult withdraw(Member member) {
        return withToken(member, mvc.post().uri("/api/auth/withdraw")
                .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"" + PASSWORD + "\"}"));
    }

    private MockMvcTester.MockMvcRequestBuilder putCart(long productId) {
        return mvc.put().uri("/api/cart/" + productId).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":1}");
    }

    private MvcTestResult withToken(Member member, MockMvcTester.MockMvcRequestBuilder request) {
        return request.header("Authorization", "Bearer " + member.token()).exchange();
    }

    private MvcTestResult asLoggedIn(Member member, MockMvcTester.MockMvcRequestBuilder request) {
        return request.header("X-User-Id", member.id()).header("X-User-Role", "CUSTOMER").exchange();
    }

    private MvcTestResult post(String uri, String json) {
        return mvc.post().uri(uri).contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }
}
