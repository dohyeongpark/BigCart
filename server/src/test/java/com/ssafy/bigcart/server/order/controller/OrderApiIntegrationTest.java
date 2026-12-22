package com.ssafy.bigcart.server.order.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.bigcart.server.MySqlTestcontainersConfig;
import java.math.BigDecimal;
import java.util.Map;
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
 * 고객 주문 API 통합 테스트 (실제 MySQL). 핵심 흐름과 주요 예외만 확인한다.
 * 시드: 매장 1 = 코스트코 대구점, 고객 2 = 민지(주문 #1~#3 보유), 고객 101 = 후기 작성자, 쇼퍼 3.
 * 상품 124 = 신라면 24,990원, 상품 2 = 아몬드 21,990원. 수수료 10%, 배송비 3,500원(할증 꺼짐).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class OrderApiIntegrationTest {

    static final long CUSTOMER = 2;
    static final long OTHER_CUSTOMER = 101;
    /** 대구점에서 약 1.3km 떨어진 배송지 */
    static final String NEAR = "\"address\":\"대구광역시 북구 복현로 100\",\"latitude\":35.8945,\"longitude\":128.6205";
    /** 서울시청: 대구점에서 200km 넘게 떨어진 배송지 */
    static final String FAR = "\"address\":\"서울특별시 중구 세종대로 110\",\"latitude\":37.5665,\"longitude\":126.9780";
    static final String ITEMS = "\"items\":[{\"productId\":124,\"quantity\":2},{\"productId\":2,\"quantity\":1}]";

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void 견적과_주문_금액이_같고_주문이_PLACED로_저장된다() throws Exception {
        // 상품 24,990×2 + 21,990 = 71,970, 수수료 7,197 → 7,200, 배송비 3,500 → 82,670
        assertThat(postJson(CUSTOMER, "/api/orders/quote",
                "{\"storeId\":1,\"receiveType\":\"DELIVERY\"," + ITEMS + "," + NEAR + "}"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.itemsAmount").isEqualTo(71970);
                    json.assertThat().extractingPath("$.serviceFee").isEqualTo(7200);
                    json.assertThat().extractingPath("$.deliveryFee").isEqualTo(3500);
                    json.assertThat().extractingPath("$.totalAmount").isEqualTo(82670);
                    json.assertThat().extractingPath("$.deliveryAvailable").isEqualTo(true);
                });

        long orderId = createOrder(NEAR);

        Map<String, Object> order = jdbc.queryForMap(
                "SELECT status, approved_amount, request_note FROM orders WHERE id = ?", orderId);
        assertThat(order.get("status")).isEqualTo("PLACED");
        assertThat(order.get("approved_amount")).isEqualTo(82670);
        assertThat(order.get("request_note")).isEqualTo("벨 눌러 주세요");
        assertThat(get(CUSTOMER, "/api/orders/" + orderId))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("PLACED");
                    json.assertThat().extractingPath("$.items.length()").isEqualTo(2);
                    json.assertThat().extractingPath("$.items[0].price").isEqualTo(24990);
                    // 시드 상품 124(신라면)의 사진 주소를 그대로 준다
                    json.assertThat().extractingPath("$.items[0].imageUrl").isEqualTo(
                            "https://www.costco.co.kr/medias/sys_master/images/he9/h9a/9867844190238.jpg");
                    json.assertThat().extractingPath("$.totalAmount").isEqualTo(82670);
                    json.assertThat().extractingPath("$.history[0].status").isEqualTo("PLACED");
                });
    }

    @Test
    void 접수_상태면_취소되고_배정_후에는_ORDER_NOT_CANCELABLE이다() throws Exception {
        long placed = createOrder(NEAR);
        assertThat(post(CUSTOMER, "/api/orders/" + placed + "/cancel"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("CANCELED");
                    json.assertThat().extractingPath("$.refundAmount").isEqualTo(82670);
                    json.assertThat().extractingPath("$.totalAmount").isEqualTo(0);
                });

        long assigned = createOrder(NEAR);
        jdbc.update("UPDATE orders SET status = 'ASSIGNED', shopper_id = 3 WHERE id = ?", assigned);
        assertThat(post(CUSTOMER, "/api/orders/" + assigned + "/cancel"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("ORDER_NOT_CANCELABLE");
    }

    @Test
    void 고객이_취소한_주문은_목록에서_결제_금액_0_환불액은_승인_금액으로_보인다() throws Exception {
        long canceled = createOrder(NEAR);
        assertThat(post(CUSTOMER, "/api/orders/" + canceled + "/cancel")).hasStatusOk();

        String row = "$[?(@.id == " + canceled + ")]";
        assertThat(get(CUSTOMER, "/api/orders"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath(row + ".status").asArray().containsExactly("CANCELED");
                    json.assertThat().extractingPath(row + ".totalAmount").asArray().containsExactly(0);
                    json.assertThat().extractingPath(row + ".refundAmount").asArray().containsExactly(82670);
                });
    }

    @Test
    void 배송지가_20km_밖이면_견적은_배송_불가이고_주문은_OUT_OF_DELIVERY_RANGE다() {
        assertThat(postJson(CUSTOMER, "/api/orders/quote", "{\"storeId\":1," + ITEMS + "," + FAR + "}"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.deliveryAvailable").isEqualTo(false);
                    json.assertThat().extractingPath("$.deliveryUnavailableReason").asString().contains("20km");
                });
        assertThat(postJson(CUSTOMER, "/api/orders", "{\"storeId\":1," + ITEMS + "," + FAR + "}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("OUT_OF_DELIVERY_RANGE");
    }

    @Test
    void 실버_등급이면_대행_수수료를_10퍼센트_할인하고_주문에_할인율을_남긴다() throws Exception {
        // Stamp 3개 = 실버. 수수료 71,970 × 10% × 0.9 = 6,477.3 → 6,500, 결제 예정 71,970 + 6,500 + 3,500 = 81,970
        jdbc.update("UPDATE users SET stamp_count = 3 WHERE id = ?", OTHER_CUSTOMER);
        try {
            assertThat(postJson(OTHER_CUSTOMER, "/api/orders/quote", "{\"storeId\":1," + ITEMS + "," + NEAR + "}"))
                    .hasStatusOk().bodyJson().satisfies(json -> {
                        json.assertThat().extractingPath("$.serviceFee").isEqualTo(6500);
                        json.assertThat().extractingPath("$.totalAmount").isEqualTo(81970);
                        json.assertThat().extractingPath("$.grade").isEqualTo("SILVER");
                        json.assertThat().extractingPath("$.feeDiscountPercent").isEqualTo(10);
                    });

            MvcTestResult created = postJson(OTHER_CUSTOMER, "/api/orders",
                    "{\"storeId\":1," + ITEMS + "," + NEAR + "}");
            assertThat(created).hasStatusOk();
            long orderId = Long.parseLong(created.getResponse().getContentAsString().replaceAll("\\D+", ""));
            Map<String, Object> order = jdbc.queryForMap(
                    "SELECT approved_amount, discount_rate FROM orders WHERE id = ?", orderId);
            assertThat(order.get("approved_amount")).isEqualTo(81970);
            assertThat((BigDecimal) order.get("discount_rate")).isEqualByComparingTo("0.10");
        } finally {
            jdbc.update("UPDATE users SET stamp_count = 0 WHERE id = ?", OTHER_CUSTOMER);
        }
    }

    @Test
    void 남의_주문은_404_NOT_FOUND다() {
        // 시드 주문 #1 은 고객 2 의 주문이다
        assertThat(get(OTHER_CUSTOMER, "/api/orders/1"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");
    }

    private long createOrder(String destination) throws Exception {
        MvcTestResult result = postJson(CUSTOMER, "/api/orders",
                "{\"storeId\":1,\"receiveType\":\"DELIVERY\"," + ITEMS + "," + destination
                        + ",\"requestNote\":\"벨 눌러 주세요\"}");
        assertThat(result).hasStatusOk();
        return Long.parseLong(result.getResponse().getContentAsString().replaceAll("\\D+", ""));
    }

    private MvcTestResult get(long userId, String uri) {
        return mvc.get().uri(uri).header("X-User-Id", userId).header("X-User-Role", "CUSTOMER").exchange();
    }

    private MvcTestResult post(long userId, String uri) {
        return mvc.post().uri(uri).header("X-User-Id", userId).header("X-User-Role", "CUSTOMER").exchange();
    }

    private MvcTestResult postJson(long userId, String uri, String body) {
        return mvc.post().uri(uri).header("X-User-Id", userId).header("X-User-Role", "CUSTOMER")
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }
}
