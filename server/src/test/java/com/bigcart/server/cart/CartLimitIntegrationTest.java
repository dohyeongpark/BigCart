package com.bigcart.server.cart;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.cart.service.CartService;
import java.util.List;
import java.util.stream.Collectors;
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

/**
 * 장바구니 가짓수 상한과, 한 번에 주문할 수 있는 한도를 넘은 견적·주문의 오류 코드.
 * 시드: 고객 2(민지), 매장 1(대구점). 상품 2 = 아몬드 21,990원, 푸드코트를 뺀 상품 401개.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class CartLimitIntegrationTest {

    static final long MINJI = 2;
    static final long ALMONDS = 2;
    /** 대구점에서 약 1.3km 떨어진 배송지 */
    static final String NEAR = "\"address\":\"대구광역시 북구 복현로 100\",\"latitude\":35.8945,\"longitude\":128.6205";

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
    void 장바구니는_100가지까지_담기고_101번째_새_상품은_400_CART_FULL이다() {
        List<Long> products = orderableProducts(CartService.MAX_KINDS + 2);
        for (Long product : products.subList(0, CartService.MAX_KINDS)) {
            assertThat(putCart(product, 1)).hasStatus(HttpStatus.NO_CONTENT);
        }
        long oneMore = products.get(CartService.MAX_KINDS);

        assertThat(putCart(oneMore, 1)).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.code").isEqualTo("CART_FULL");
            json.assertThat().extractingPath("$.message").asString().contains("100가지");
        });
        assertThat(kinds()).isEqualTo(CartService.MAX_KINDS);
    }

    @Test
    void 가득_찬_장바구니에서도_담은_상품의_수량은_바꿀_수_있고_하나를_빼면_새_상품이_담긴다() {
        List<Long> products = fillCart();
        long inCart = products.get(0);
        long oneMore = products.get(CartService.MAX_KINDS);

        assertThat(putCart(inCart, 7)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(jdbc.queryForObject("SELECT quantity FROM cart_item WHERE user_id = ? AND product_id = ?",
                Integer.class, MINJI, inCart)).isEqualTo(7);

        assertThat(asCustomer(mvc.delete().uri("/api/cart/" + inCart))).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(putCart(oneMore, 1)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(kinds()).isEqualTo(CartService.MAX_KINDS);
    }

    @Test
    void 이미_100가지를_넘은_장바구니도_조회와_수량_바꾸기와_빼기는_된다() {
        List<Long> products = orderableProducts(CartService.MAX_KINDS + 5);
        products.forEach(product -> jdbc.update(
                "INSERT INTO cart_item (user_id, product_id, quantity) VALUES (?, ?, 1)", MINJI, product));

        assertThat(asCustomer(mvc.get().uri("/api/cart"))).hasStatusOk()
                .bodyJson().extractingPath("$.length()").isEqualTo(CartService.MAX_KINDS + 5);
        assertThat(putCart(products.get(0), 3)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(asCustomer(mvc.delete().uri("/api/cart/" + products.get(1)))).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(kinds()).isEqualTo(CartService.MAX_KINDS + 4);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/orders/quote", "/api/orders"})
    void 품목이_101가지면_견적과_주문이_400_ORDER_ITEM_LIMIT_EXCEEDED이고_100가지는_된다(String uri) {
        List<Long> products = orderableProducts(CartService.MAX_KINDS + 1);
        int ordersBefore = orderCount();

        assertThat(postOrder(uri, items(products, 1))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.code").isEqualTo("ORDER_ITEM_LIMIT_EXCEEDED");
            json.assertThat().extractingPath("$.message").asString().contains("100가지");
        });
        assertThat(orderCount()).isEqualTo(ordersBefore);

        // 경계는 견적으로만 본다(주문을 만들면 다른 테스트가 보는 접수 주문이 늘어난다).
        assertThat(postOrder("/api/orders/quote", items(products.subList(0, CartService.MAX_KINDS), 1))).hasStatusOk();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/orders/quote", "/api/orders"})
    void 상품_금액이_1000만_원을_넘으면_견적과_주문이_400_ORDER_AMOUNT_LIMIT_EXCEEDED다(String uri) {
        int ordersBefore = orderCount();

        // 21,990원 × 455 = 10,005,450원
        assertThat(postOrder(uri, items(List.of(ALMONDS), 455))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.code").isEqualTo("ORDER_AMOUNT_LIMIT_EXCEEDED");
                    json.assertThat().extractingPath("$.message").asString().contains("1,000만 원");
                });
        assertThat(orderCount()).isEqualTo(ordersBefore);

        // 21,990원 × 454 = 9,983,460원
        assertThat(postOrder("/api/orders/quote", items(List.of(ALMONDS), 454))).hasStatusOk();
    }

    // ---- 도우미 ----

    /** 장바구니를 상한까지 채우고, 채운 상품 뒤에 담지 않은 상품 둘을 붙여 돌려준다. */
    private List<Long> fillCart() {
        List<Long> products = orderableProducts(CartService.MAX_KINDS + 2);
        products.subList(0, CartService.MAX_KINDS).forEach(product -> jdbc.update(
                "INSERT INTO cart_item (user_id, product_id, quantity) VALUES (?, ?, 1)", MINJI, product));
        return products;
    }

    private List<Long> orderableProducts(int count) {
        List<Long> ids = jdbc.queryForList(
                "SELECT id FROM product WHERE category <> '푸드코트' ORDER BY price, id LIMIT ?", Long.class, count);
        assertThat(ids).hasSize(count);
        return ids;
    }

    private int kinds() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM cart_item WHERE user_id = ?", Integer.class, MINJI);
    }

    private int orderCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM orders", Integer.class);
    }

    private static String items(List<Long> products, int quantity) {
        return products.stream().map(id -> "{\"productId\":" + id + ",\"quantity\":" + quantity + "}")
                .collect(Collectors.joining(",", "\"items\":[", "]"));
    }

    private MvcTestResult postOrder(String uri, String items) {
        return asCustomer(mvc.post().uri(uri).contentType(MediaType.APPLICATION_JSON)
                .content("{\"storeId\":1," + items + "," + NEAR + "}"));
    }

    private MvcTestResult putCart(long productId, int quantity) {
        return asCustomer(mvc.put().uri("/api/cart/" + productId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantity\":" + quantity + "}"));
    }

    private MvcTestResult asCustomer(MockMvcTester.MockMvcRequestBuilder request) {
        return request.header("X-User-Id", MINJI).header("X-User-Role", "CUSTOMER").exchange();
    }
}
