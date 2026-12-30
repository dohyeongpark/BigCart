package com.bigcart.server.order.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestClock;
import com.bigcart.server.TestClockConfig;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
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
 * 일반 주문을 저장하면 주문한 상품이 그 고객의 서버 장바구니에서 빠진다(같은 트랜잭션). 소분 주문은 빼지 않는다.
 * 시드: 매장 1(대구점), 고객 2(민지)·101·102. 상품 124 = 신라면(소분 가능), 2 = 아몬드, 18 = 원두.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({MySqlTestcontainersConfig.class, TestClockConfig.class})
class OrderClearsCartIntegrationTest {

    static final long MINJI = 2;
    static final long OTHER_CUSTOMER = 101;
    static final long SPLIT_HOST = 102;
    static final int RAMEN = 124;
    static final int ALMONDS = 2;
    static final int COFFEE_BEANS = 18;
    /** 대구점에서 약 1.3km 떨어진 배송지 */
    static final String NEAR = "\"address\":\"대구광역시 북구 복현로 100\",\"latitude\":35.8945,\"longitude\":128.6205";
    /** 서울시청: 대구점에서 200km 넘게 떨어진 배송지 */
    static final String FAR = "\"address\":\"서울특별시 중구 세종대로 110\",\"latitude\":37.5665,\"longitude\":126.9780";

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TestClock clock;

    @BeforeEach
    void 장바구니를_비운다() {
        // 소분 방의 배송일(토요일)을 정하는 기준 시각: 화요일 오전
        clock.set(LocalDateTime.of(2026, 12, 22, 10, 0));
        jdbc.update("DELETE FROM cart_item");
    }

    @Test
    void 주문한_상품만_장바구니에서_빠지고_주문하지_않은_상품과_다른_고객의_장바구니는_그대로다() {
        putCart(MINJI, RAMEN, 2);
        putCart(MINJI, ALMONDS, 1);
        putCart(MINJI, COFFEE_BEANS, 3);
        putCart(OTHER_CUSTOMER, RAMEN, 5);

        assertThat(order(MINJI, items(item(RAMEN, 2), item(ALMONDS, 1)), NEAR, null)).hasStatusOk();

        assertThat(cartOf(MINJI)).containsExactly(Map.of("product_id", (long) COFFEE_BEANS, "quantity", 3));
        assertThat(cartOf(OTHER_CUSTOMER)).containsExactly(Map.of("product_id", (long) RAMEN, "quantity", 5));
    }

    @Test
    void 담은_수량과_주문한_수량이_달라도_빠지고_담지_않은_상품을_주문해도_된다() {
        // 다른 기기에서 수량을 바꾼 뒤 이 기기의 옛 수량으로 주문한 경우
        putCart(MINJI, RAMEN, 9);

        assertThat(order(MINJI, items(item(RAMEN, 2), item(ALMONDS, 1)), NEAR, null)).hasStatusOk();

        assertThat(cartOf(MINJI)).isEmpty();
    }

    @Test
    void 주문이_거절되면_장바구니는_그대로다() {
        putCart(MINJI, RAMEN, 2);
        putCart(MINJI, ALMONDS, 1);
        String items = items(item(RAMEN, 2), item(ALMONDS, 1));

        assertThat(order(MINJI, items, FAR, null))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("OUT_OF_DELIVERY_RANGE");
        assertThat(order(MINJI, items, NEAR + ",\"expectedAmount\":1", null))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("ORDER_AMOUNT_CHANGED");

        assertThat(cartOf(MINJI)).hasSize(2);
    }

    @Test
    void 같은_주문_키로_다시_보내면_주문도_새로_만들지_않고_그사이_다시_담은_상품도_빼지_않는다() {
        putCart(MINJI, RAMEN, 2);
        String key = "cart-clear-" + System.nanoTime();
        long first = orderId(order(MINJI, items(item(RAMEN, 2)), NEAR, key));
        assertThat(cartOf(MINJI)).isEmpty();

        putCart(MINJI, RAMEN, 1);
        long again = orderId(order(MINJI, items(item(RAMEN, 2)), NEAR, key));

        assertThat(again).isEqualTo(first);
        assertThat(cartOf(MINJI)).containsExactly(Map.of("product_id", (long) RAMEN, "quantity", 1));
    }

    @Test
    void 소분_주문은_장바구니를_거치지_않으므로_같은_상품이_장바구니에_있어도_빼지_않는다() {
        putCart(MINJI, RAMEN, 2);
        MvcTestResult room = send(SPLIT_HOST, "/api/split-rooms",
                "{\"title\":\"장바구니 확인\",\"storeId\":1,\"productIds\":[" + RAMEN + "]}");
        assertThat(room).hasStatusOk();
        long roomId = JsonPath.<Number>read(text(room), "$.id").longValue();

        assertThat(send(MINJI, "/api/split-rooms/" + roomId + "/orders",
                "{" + items(item(RAMEN, 1)) + "," + NEAR + "}")).hasStatusOk();

        assertThat(cartOf(MINJI)).containsExactly(Map.of("product_id", (long) RAMEN, "quantity", 2));
    }

    // ---- 도우미 ----

    private List<Map<String, Object>> cartOf(long userId) {
        return jdbc.queryForList("SELECT product_id, quantity FROM cart_item WHERE user_id = ? ORDER BY product_id", userId);
    }

    private void putCart(long userId, long productId, int quantity) {
        assertThat(mvc.put().uri("/api/cart/" + productId).header("X-User-Id", userId).header("X-User-Role", "CUSTOMER")
                .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":" + quantity + "}"))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    private static String item(long productId, int quantity) {
        return "{\"productId\":" + productId + ",\"quantity\":" + quantity + "}";
    }

    private static String items(String... items) {
        return "\"items\":[" + String.join(",", items) + "]";
    }

    private MvcTestResult order(long userId, String items, String destination, String clientOrderKey) {
        return send(userId, "/api/orders", "{\"storeId\":1," + items + "," + destination
                + (clientOrderKey == null ? "" : ",\"clientOrderKey\":\"" + clientOrderKey + "\"") + "}");
    }

    private static long orderId(MvcTestResult result) {
        assertThat(result).hasStatusOk();
        return JsonPath.<Number>read(text(result), "$.orderId").longValue();
    }

    private MvcTestResult send(long userId, String uri, String body) {
        return mvc.post().uri(uri).header("X-User-Id", userId).header("X-User-Role", "CUSTOMER")
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private static String text(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
