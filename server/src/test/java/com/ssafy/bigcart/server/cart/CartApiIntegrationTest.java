package com.ssafy.bigcart.server.cart;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.bigcart.server.MySqlTestcontainersConfig;
import java.util.Map;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.assertj.core.api.ObjectArrayAssert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

/** 장바구니 API 통합 테스트. 시드: 고객 2(민지)·101(가상 후기 작성자), 쇼퍼 3. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class CartApiIntegrationTest {

    static final long MINJI = 2;
    static final long OTHER_CUSTOMER = 101;
    static final long SHOPPER = 3;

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
    void 장바구니를_비운다() {
        jdbc.update("DELETE FROM cart_item");
    }

    @Test
    void 두_고객의_장바구니는_따로이고_한쪽을_바꾸거나_빼도_다른_쪽은_그대로다() {
        put(MINJI, ALMONDS, 2);
        put(MINJI, EGGS, 1);
        backdateAddedTimes(MINJI, ALMONDS, EGGS);

        assertCart(OTHER_CUSTOMER).isEmpty();

        put(OTHER_CUSTOMER, ALMONDS, 7);
        assertCart(OTHER_CUSTOMER).containsExactly(line(ALMONDS, 7));
        assertCart(MINJI).containsExactly(line(ALMONDS, 2), line(EGGS, 1));

        remove(OTHER_CUSTOMER, ALMONDS);
        remove(OTHER_CUSTOMER, EGGS);
        assertCart(OTHER_CUSTOMER).isEmpty();
        assertCart(MINJI).containsExactly(line(ALMONDS, 2), line(EGGS, 1));
    }

    @Test
    void 담은_상품은_상품_목록과_같은_필드에_수량만_더해_지금_가격으로_보인다() {
        put(MINJI, ALMONDS, 3);
        Map<String, Object> almonds = jdbc.queryForMap(
                "SELECT name, category, price, image, unit_desc, total_order_count FROM product WHERE id = ?", ALMONDS);
        int oldPrice = (int) almonds.get("price");
        int newPrice = oldPrice + 1000;

        jdbc.update("UPDATE product SET price = ? WHERE id = ?", newPrice, ALMONDS);
        try {
            assertThat(asCustomer(MINJI, mvc.get().uri("/api/cart")))
                    .hasStatusOk().bodyJson().extractingPath("$").asArray().singleElement()
                    .asInstanceOf(InstanceOfAssertFactories.map(String.class, Object.class))
                    .containsExactlyInAnyOrderEntriesOf(Map.of(
                            "id", ALMONDS,
                            "name", almonds.get("name"),
                            "category", almonds.get("category"),
                            "price", newPrice,
                            "imageUrl", almonds.get("image"),
                            "unit", almonds.get("unit_desc"),
                            "orderCount", almonds.get("total_order_count"),
                            "quantity", 3));
        } finally {
            jdbc.update("UPDATE product SET price = ? WHERE id = ?", oldPrice, ALMONDS);
        }
    }

    @Test
    void 다시_PUT하면_수량이_더해지지_않고_그_값으로_바뀌며_담은_순서는_그대로다() {
        put(MINJI, EGGS, 2);
        put(MINJI, COFFEE_BEANS, 1);
        put(MINJI, ALMONDS, 4);
        backdateAddedTimes(MINJI, EGGS, COFFEE_BEANS, ALMONDS);

        put(MINJI, EGGS, 5);
        assertCart(MINJI).containsExactly(line(EGGS, 5), line(COFFEE_BEANS, 1), line(ALMONDS, 4));

        put(MINJI, EGGS, 5);
        assertCart(MINJI).containsExactly(line(EGGS, 5), line(COFFEE_BEANS, 1), line(ALMONDS, 4));
    }

    @Test
    void 같은_시각에_담은_상품은_상품_id_순으로_보인다() {
        put(MINJI, EGGS, 1);
        put(MINJI, ALMONDS, 1);
        put(MINJI, COFFEE_BEANS, 1);
        jdbc.update("UPDATE cart_item SET created_at = '2026-12-22 10:00:00.000' WHERE user_id = ?", MINJI);

        assertCart(MINJI).containsExactly(line(ALMONDS, 1), line(COFFEE_BEANS, 1), line(EGGS, 1));
    }

    @Test
    void 수량은_1부터_999까지_담긴다() {
        put(MINJI, ALMONDS, 1);
        assertCart(MINJI).containsExactly(line(ALMONDS, 1));

        put(MINJI, ALMONDS, 999);
        assertCart(MINJI).containsExactly(line(ALMONDS, 999));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"quantity\": null}", "{\"quantity\": 0}", "{\"quantity\": -1}", "{\"quantity\": 1000}"})
    void 수량이_없거나_1에서_999_밖이면_400_INVALID_INPUT이고_담긴_수량은_그대로다(String body) {
        put(MINJI, ALMONDS, 2);

        assertThat(asCustomer(MINJI, putRequest(ALMONDS, body)))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");

        assertCart(MINJI).containsExactly(line(ALMONDS, 2));
    }

    @Test
    void 빼면_목록에서_없어지고_담지_않았거나_없는_상품을_빼도_204다() {
        put(MINJI, ALMONDS, 2);
        put(MINJI, EGGS, 1);

        remove(MINJI, EGGS);
        assertCart(MINJI).containsExactly(line(ALMONDS, 2));

        remove(MINJI, EGGS);
        remove(MINJI, COFFEE_BEANS);
        remove(MINJI, MISSING_PRODUCT);
        assertCart(MINJI).containsExactly(line(ALMONDS, 2));

        remove(MINJI, ALMONDS);
        assertCart(MINJI).isEmpty();
    }

    @Test
    void 없는_상품이나_푸드코트_상품을_담으면_404_NOT_FOUND이고_장바구니에_들어가지_않는다() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM product WHERE id = ?", Integer.class, MISSING_PRODUCT))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT category FROM product WHERE id = ?", String.class, FOOD_COURT_PRODUCT))
                .isEqualTo("푸드코트");

        assertThat(asCustomer(MINJI, putRequest(MISSING_PRODUCT, quantity(1))))
                .hasStatus(HttpStatus.NOT_FOUND).bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");
        assertThat(asCustomer(MINJI, putRequest(FOOD_COURT_PRODUCT, quantity(1))))
                .hasStatus(HttpStatus.NOT_FOUND).bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");

        assertCart(MINJI).isEmpty();
    }

    @Test
    void 로그인하지_않으면_401이고_쇼퍼는_403이며_쇼퍼가_담아도_저장되지_않는다() {
        assertThat(mvc.get().uri("/api/cart"))
                .hasStatus(HttpStatus.UNAUTHORIZED).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        assertThat(putRequest(ALMONDS, quantity(1)))
                .hasStatus(HttpStatus.UNAUTHORIZED).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        assertThat(mvc.delete().uri("/api/cart/" + ALMONDS))
                .hasStatus(HttpStatus.UNAUTHORIZED).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");

        assertThat(asShopper(mvc.get().uri("/api/cart")))
                .hasStatus(HttpStatus.FORBIDDEN).bodyJson().extractingPath("$.code").isEqualTo("FORBIDDEN");
        assertThat(asShopper(putRequest(ALMONDS, quantity(1))))
                .hasStatus(HttpStatus.FORBIDDEN).bodyJson().extractingPath("$.code").isEqualTo("FORBIDDEN");
        assertThat(asShopper(mvc.delete().uri("/api/cart/" + ALMONDS)))
                .hasStatus(HttpStatus.FORBIDDEN).bodyJson().extractingPath("$.code").isEqualTo("FORBIDDEN");

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cart_item WHERE user_id = ?", Integer.class, SHOPPER))
                .isZero();
    }

    // ---- 도우미 ----

    private void put(long userId, long productId, int quantity) {
        assertThat(asCustomer(userId, putRequest(productId, quantity(quantity)))).hasStatus(HttpStatus.NO_CONTENT);
    }

    private void remove(long userId, long productId) {
        assertThat(asCustomer(userId, mvc.delete().uri("/api/cart/" + productId))).hasStatus(HttpStatus.NO_CONTENT);
    }

    private MockMvcTester.MockMvcRequestBuilder putRequest(long productId, String body) {
        return mvc.put().uri("/api/cart/" + productId).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static String quantity(int quantity) {
        return "{\"quantity\": " + quantity + "}";
    }

    /** 장바구니를 (상품 id, 수량) 줄로 본다. */
    private ObjectArrayAssert<Object> assertCart(long userId) {
        return assertThat(asCustomer(userId, mvc.get().uri("/api/cart")))
                .hasStatusOk().bodyJson().extractingPath("$[*]['id', 'quantity']").asArray();
    }

    private static Map<String, Object> line(int productId, int quantity) {
        return Map.of("id", productId, "quantity", quantity);
    }

    /** 담은 순서대로 10분씩 벌려 과거로 돌린다. 요청 시각에 기대지 않고, 수량을 바꿀 때 시각이 지금으로 바뀌면 맨 뒤로 밀려 드러난다. */
    private void backdateAddedTimes(long userId, long... productIdsInAddOrder) {
        int count = productIdsInAddOrder.length;
        for (int i = 0; i < count; i++) {
            int updated = jdbc.update(
                    "UPDATE cart_item SET created_at = NOW(3) - INTERVAL ? MINUTE WHERE user_id = ? AND product_id = ?",
                    (count - i) * 10, userId, productIdsInAddOrder[i]);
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
