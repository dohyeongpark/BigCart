package com.ssafy.bigcart.server.wishlist;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.bigcart.server.MySqlTestcontainersConfig;
import java.util.Map;
import org.assertj.core.api.ObjectArrayAssert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 찜 목록 API 통합 테스트. 시드: 고객 2(민지)·101(가상 후기 작성자), 쇼퍼 3. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class WishlistApiIntegrationTest {

    static final long MINJI = 2;
    static final long OTHER_CUSTOMER = 101;
    static final long SHOPPER = 3;

    // JSON 의 id 는 Integer 로 읽혀서 목록 비교에 쓰는 상품 id 는 int 로 둔다
    static final int ALMONDS = 2;
    static final int COFFEE_BEANS = 18;
    static final int EGGS = 61;
    static final int FOOD_COURT_PRODUCT = 400;
    static final int MISSING_PRODUCT = 99999;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void 찜을_비운다() {
        jdbc.update("DELETE FROM wishlist");
    }

    @Test
    void 찜한_상품이_내_목록에_최근에_찜한_것부터_보인다() {
        assertWishedIds(MINJI).isEmpty();

        wish(MINJI, COFFEE_BEANS);
        wish(MINJI, EGGS);
        wish(MINJI, ALMONDS);
        backdateWishTimes(MINJI, COFFEE_BEANS, EGGS, ALMONDS);

        Map<String, Object> almonds = jdbc.queryForMap(
                "SELECT name, price, image, unit_desc, total_order_count FROM product WHERE id = ?", ALMONDS);
        assertThat(asCustomer(MINJI, mvc.get().uri("/api/wishlist")))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$[*].id").asArray().containsExactly(ALMONDS, EGGS, COFFEE_BEANS);
                    json.assertThat().extractingPath("$[0].name").isEqualTo(almonds.get("name"));
                    json.assertThat().extractingPath("$[0].price").isEqualTo(almonds.get("price"));
                    json.assertThat().extractingPath("$[0].imageUrl").isEqualTo(almonds.get("image"));
                    json.assertThat().extractingPath("$[0].unit").isEqualTo(almonds.get("unit_desc"));
                    json.assertThat().extractingPath("$[0].orderCount").isEqualTo(almonds.get("total_order_count"));
                });
    }

    @Test
    void 이미_찜한_상품을_다시_찜해도_204이고_목록에_한_번만_있으며_순서가_바뀌지_않는다() {
        wish(MINJI, COFFEE_BEANS);
        wish(MINJI, EGGS);
        wish(MINJI, ALMONDS);
        backdateWishTimes(MINJI, COFFEE_BEANS, EGGS, ALMONDS);

        wish(MINJI, COFFEE_BEANS);

        assertWishedIds(MINJI).containsExactly(ALMONDS, EGGS, COFFEE_BEANS);
    }

    @Test
    void 찜을_풀면_목록에서_빠지고_찜하지_않았거나_없는_상품을_풀어도_204다() {
        wish(MINJI, ALMONDS);
        wish(MINJI, EGGS);

        unwish(MINJI, EGGS);
        assertWishedIds(MINJI).containsExactly(ALMONDS);

        unwish(MINJI, EGGS);
        unwish(MINJI, COFFEE_BEANS);
        unwish(MINJI, MISSING_PRODUCT);
        assertWishedIds(MINJI).containsExactly(ALMONDS);

        unwish(MINJI, ALMONDS);
        assertWishedIds(MINJI).isEmpty();
    }

    @Test
    void 내_찜은_다른_고객의_목록에_없고_다른_고객이_같은_상품을_찜하거나_풀어도_내_목록은_그대로다() {
        wish(MINJI, ALMONDS);
        wish(MINJI, EGGS);
        backdateWishTimes(MINJI, ALMONDS, EGGS);

        assertWishedIds(OTHER_CUSTOMER).isEmpty();

        wish(OTHER_CUSTOMER, ALMONDS);
        assertWishedIds(OTHER_CUSTOMER).containsExactly(ALMONDS);
        assertWishedIds(MINJI).containsExactly(EGGS, ALMONDS);

        unwish(OTHER_CUSTOMER, ALMONDS);
        unwish(OTHER_CUSTOMER, EGGS);
        assertWishedIds(OTHER_CUSTOMER).isEmpty();
        assertWishedIds(MINJI).containsExactly(EGGS, ALMONDS);
    }

    @Test
    void 없는_상품이나_푸드코트_상품을_찜하면_404_NOT_FOUND이고_목록에_들어가지_않는다() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM product WHERE id = ?", Integer.class, MISSING_PRODUCT))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT category FROM product WHERE id = ?", String.class, FOOD_COURT_PRODUCT))
                .isEqualTo("푸드코트");

        assertThat(asCustomer(MINJI, mvc.put().uri("/api/wishlist/" + MISSING_PRODUCT)))
                .hasStatus(HttpStatus.NOT_FOUND).bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");
        assertThat(asCustomer(MINJI, mvc.put().uri("/api/wishlist/" + FOOD_COURT_PRODUCT)))
                .hasStatus(HttpStatus.NOT_FOUND).bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");

        assertWishedIds(MINJI).isEmpty();
    }

    @Test
    void 로그인하지_않으면_401이고_쇼퍼는_403이며_쇼퍼가_찜해도_저장되지_않는다() {
        assertThat(mvc.get().uri("/api/wishlist"))
                .hasStatus(HttpStatus.UNAUTHORIZED).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        assertThat(mvc.put().uri("/api/wishlist/" + ALMONDS))
                .hasStatus(HttpStatus.UNAUTHORIZED).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        assertThat(mvc.delete().uri("/api/wishlist/" + ALMONDS))
                .hasStatus(HttpStatus.UNAUTHORIZED).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");

        assertThat(asShopper(mvc.get().uri("/api/wishlist")))
                .hasStatus(HttpStatus.FORBIDDEN).bodyJson().extractingPath("$.code").isEqualTo("FORBIDDEN");
        assertThat(asShopper(mvc.put().uri("/api/wishlist/" + ALMONDS)))
                .hasStatus(HttpStatus.FORBIDDEN).bodyJson().extractingPath("$.code").isEqualTo("FORBIDDEN");
        assertThat(asShopper(mvc.delete().uri("/api/wishlist/" + ALMONDS)))
                .hasStatus(HttpStatus.FORBIDDEN).bodyJson().extractingPath("$.code").isEqualTo("FORBIDDEN");

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wishlist WHERE user_id = ?", Integer.class, SHOPPER))
                .isZero();
    }

    // ---- 도우미 ----

    private void wish(long userId, long productId) {
        assertThat(asCustomer(userId, mvc.put().uri("/api/wishlist/" + productId))).hasStatus(HttpStatus.NO_CONTENT);
    }

    private void unwish(long userId, long productId) {
        assertThat(asCustomer(userId, mvc.delete().uri("/api/wishlist/" + productId))).hasStatus(HttpStatus.NO_CONTENT);
    }

    private ObjectArrayAssert<Object> assertWishedIds(long userId) {
        return assertThat(asCustomer(userId, mvc.get().uri("/api/wishlist")))
                .hasStatusOk().bodyJson().extractingPath("$[*].id").asArray();
    }

    /** 찜한 순서대로 10분씩 벌려 과거로 돌린다. 요청 시각에 기대지 않고, 다시 찜해 시각이 지금으로 바뀌면 맨 앞으로 올라와 드러난다. */
    private void backdateWishTimes(long userId, long... productIdsInWishOrder) {
        int count = productIdsInWishOrder.length;
        for (int i = 0; i < count; i++) {
            int updated = jdbc.update(
                    "UPDATE wishlist SET created_at = NOW(3) - INTERVAL ? MINUTE WHERE user_id = ? AND product_id = ?",
                    (count - i) * 10, userId, productIdsInWishOrder[i]);
            assertThat(updated).isEqualTo(1);
        }
    }

    private MvcTestResult asCustomer(long userId, MockMvcTester.MockMvcRequestBuilder request) {
        return request.header("X-User-Id", userId).header("X-User-Role", "CUSTOMER").exchange();
    }

    private MvcTestResult asShopper(MockMvcTester.MockMvcRequestBuilder request) {
        return request.header("X-User-Id", SHOPPER).header("X-User-Role", "SHOPPER").exchange();
    }
}
