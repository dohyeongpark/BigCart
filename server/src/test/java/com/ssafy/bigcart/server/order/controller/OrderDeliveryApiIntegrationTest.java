package com.ssafy.bigcart.server.order.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.bigcart.server.MySqlTestcontainersConfig;
import com.ssafy.bigcart.server.TestClock;
import com.ssafy.bigcart.server.TestClockConfig;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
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
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 주문의 배송 날짜·시간대와 소분 주문을 확인하는 통합 테스트 (실제 MySQL, 시계 고정).
 * 시드: 매장 1 = 코스트코 대구점, 고객 2 = 민지, 고객 101·102 = 후기 작성자, 상품 124 = 신라면 24,990원(30개).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({MySqlTestcontainersConfig.class, TestClockConfig.class})
class OrderDeliveryApiIntegrationTest {

    static final long CUSTOMER = 2;
    static final long SECOND_CUSTOMER = 101;
    static final long THIRD_CUSTOMER = 102;
    static final LocalDate TODAY = LocalDate.of(2026, 12, 22);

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
    void stopClock() {
        clock.set(TODAY.atTime(10, 0));
    }

    // ---- 배송 날짜와 시간대 ----

    @Test
    void 배송_날짜는_오늘부터_2주_후까지이고_시간은_3시간_뒤부터_준다() {
        clock.set(TODAY.atTime(13, 0));
        List<Object> dates = TODAY.datesUntil(LocalDate.of(2027, 1, 6)).<Object>map(LocalDate::toString).toList();

        assertThat(get(CUSTOMER, "/api/delivery-slots")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[*].date").asArray().containsExactlyElementsOf(dates);
            json.assertThat().extractingPath("$[0].times").asArray()
                    .containsExactly("16:00", "17:00", "18:00", "19:00", "20:00");
            json.assertThat().extractingPath("$[1].times").asArray().containsExactly("11:00", "12:00", "13:00",
                    "14:00", "15:00", "16:00", "17:00", "18:00", "19:00", "20:00");
        });
    }

    @Test
    void 배송_시간은_고객만_볼_수_있다() {
        assertThat(mvc.get().uri("/api/delivery-slots").header("X-User-Id", 3).header("X-User-Role", "SHOPPER"))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void 고른_날짜와_시간이_주문에_저장되고_목록과_상세에_보인다() throws Exception {
        long orderId = orderIdOf(order("\"deliveryDate\":\"2026-12-26\",\"deliveryTime\":\"20:00\""));

        assertThat(jdbc.queryForMap("SELECT delivery_date, delivery_time FROM orders WHERE id = ?", orderId))
                .containsEntry("delivery_date", java.sql.Date.valueOf("2026-12-26"))
                .containsEntry("delivery_time", java.sql.Time.valueOf("20:00:00"));
        assertThat(get(CUSTOMER, "/api/orders/" + orderId)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.deliveryDate").isEqualTo("2026-12-26");
            json.assertThat().extractingPath("$.deliveryTime").isEqualTo("20:00");
            json.assertThat().extractingPath("$.splitRoom").isNull();
        });
        String row = "$[?(@.id == " + orderId + ")]";
        assertThat(get(CUSTOMER, "/api/orders")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath(row + ".deliveryDate").asArray().containsExactly("2026-12-26");
            json.assertThat().extractingPath(row + ".deliveryTime").asArray().containsExactly("20:00");
            json.assertThat().extractingPath(row + ".splitRoom").asArray().containsExactly((Object) null);
        });
    }

    @Test
    void 날짜와_시간을_안_보내면_지금처럼_주문되고_비어_있다() throws Exception {
        long orderId = orderIdOf(order("\"requestNote\":\"벨 눌러 주세요\""));

        assertThat(get(CUSTOMER, "/api/orders/" + orderId)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("PLACED");
            json.assertThat().extractingPath("$.deliveryDate").isNull();
            json.assertThat().extractingPath("$.deliveryTime").isNull();
            json.assertThat().extractingPath("$.splitRoom").isNull();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "\"deliveryDate\":\"2026-12-26\"",
            "\"deliveryTime\":\"14:00\"",
            "\"deliveryDate\":\"2026-12-26\",\"deliveryTime\":\"10:00\"",
            "\"deliveryDate\":\"2026-12-26\",\"deliveryTime\":\"21:00\"",
            "\"deliveryDate\":\"2026-12-26\",\"deliveryTime\":\"14:30\"",
            "\"deliveryDate\":\"2026-12-26\",\"deliveryTime\":\"14-16\"",
            "\"deliveryDate\":\"2026-12-26\",\"slotId\":\"14-16\"",
            "\"deliveryDate\":\"2027-01-06\",\"deliveryTime\":\"14:00\"",
            "\"deliveryDate\":\"12월 26일\",\"deliveryTime\":\"14:00\""})
    void 하나만_보내거나_고를_수_없는_날짜와_시간이면_INVALID_INPUT이고_주문이_없다(String delivery) {
        int before = orderCount();

        assertThat(order(delivery)).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");

        assertThat(orderCount()).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-12-22", "2026-12-25", "2026-12-27", "2027-01-05"})
    void 오늘부터_2주_후까지는_어느_요일이든_주문된다(String date) {
        assertThat(order("\"deliveryDate\":\"" + date + "\",\"deliveryTime\":\"14:00\"")).hasStatusOk();
    }

    @Test
    void 화면을_열어_둔_사이_3시간이_안_남게_된_시간은_DELIVERY_SLOT_CLOSED다() {
        String lastTimeToday = "\"deliveryDate\":\"2026-12-22\",\"deliveryTime\":\"20:00\"";

        clock.set(TODAY.atTime(16, 59));
        assertThat(order(lastTimeToday)).hasStatusOk();
        assertSlotClosed(order("\"deliveryDate\":\"2026-12-22\",\"deliveryTime\":\"19:00\""));

        // 17시가 지나면 오늘은 고를 수 있는 날짜에서 빠지지만, 날짜 오류가 아니라 시간을 다시 고르라고 답한다
        clock.set(TODAY.atTime(17, 1));
        assertSlotClosed(order(lastTimeToday));
        clock.set(TODAY.plusDays(1).atTime(9, 0));
        assertSlotClosed(order(lastTimeToday));
    }

    // ---- 소분 주문 ----

    @Test
    void 소분_주문은_접수_상태여도_취소할_수_없다() {
        long orderId = insertSplitOrder(insertRoom(), CUSTOMER, 3, "PLACED");

        assertThat(mvc.post().uri("/api/orders/" + orderId + "/cancel")
                .header("X-User-Id", CUSTOMER).header("X-User-Role", "CUSTOMER"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("ORDER_NOT_CANCELABLE");

        assertThat(jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, orderId))
                .isEqualTo("PLACED");
    }

    @Test
    void 소분_주문은_목록과_상세에_방과_취소되지_않은_수량_합을_보여_준다() {
        long roomId = insertRoom();
        long orderId = insertSplitOrder(roomId, CUSTOMER, 3, "PLACED");
        insertSplitOrder(roomId, SECOND_CUSTOMER, 6, "PLACED");
        insertSplitOrder(roomId, THIRD_CUSTOMER, 9, "CANCELED");
        insertSplitOrder(insertRoom(), SECOND_CUSTOMER, 12, "PLACED");

        Map<String, Object> room = Map.of("roomId", (int) roomId, "title", "라면 한 봉지도 좋아요", "status", "OPEN",
                "collectedCount", 9, "totalCount", 40, "closesAt", "2026-12-26T00:00:00");
        assertThat(get(CUSTOMER, "/api/orders/" + orderId)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.splitRoom").isEqualTo(room);
            json.assertThat().extractingPath("$.deliveryDate").isEqualTo("2026-12-26");
            json.assertThat().extractingPath("$.deliveryTime").isNull();
        });
        assertThat(get(CUSTOMER, "/api/orders")).hasStatusOk().bodyJson()
                .extractingPath("$[?(@.id == " + orderId + ")].splitRoom").asArray().containsExactly(room);
    }

    @Test
    void DB도_시간이_있거나_날짜가_없는_소분_주문을_막는다() {
        long orderId = insertSplitOrder(insertRoom(), CUSTOMER, 3, "PLACED");

        for (String change : List.of("delivery_time = '14:00'", "delivery_date = NULL")) {
            assertThatThrownBy(() -> jdbc.update("UPDATE orders SET " + change + " WHERE id = ?", orderId))
                    .hasMessageContaining("ck_orders_delivery");
        }
    }

    // ---- 도우미 ----

    private long insertRoom() {
        long roomId = insert("""
                INSERT INTO split_room (store_id, host_id, title, status, delivery_date, closes_at)
                VALUES (1, ?, '라면 한 봉지도 좋아요', 'OPEN', '2026-12-26', '2026-12-26 00:00:00')
                """, CUSTOMER);
        jdbc.update("""
                INSERT INTO split_room_product (split_room_id, product_id, bundle_price, bundle_count, unit_price)
                VALUES (?, 124, 24990, 30, 900), (?, 134, 23990, 10, 2400)
                """, roomId, roomId);
        return roomId;
    }

    private long insertSplitOrder(long roomId, long customerId, int quantity, String status) {
        long orderId = insert("""
                INSERT INTO orders (customer_id, store_id, split_room_id, status, address, address_lat, address_lng,
                                    delivery_date, fee_rate, item_amount, fee, delivery_fee, approved_amount)
                VALUES (?, 1, ?, ?, '대구광역시 북구 복현로 100', 35.8945, 128.6205,
                        '2026-12-26', 0.100, ?, 300, 3500, ?)
                """, customerId, roomId, status, 900 * quantity, 900 * quantity + 3800);
        insert("""
                INSERT INTO order_item (order_id, product_id, product_name, quantity, unit_price)
                VALUES (?, 124, '농심 신라면 120g x 30개', ?, 900)
                """, orderId, quantity);
        return orderId;
    }

    private long insert(String sql, Object... args) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) {
                ps.setObject(i + 1, args[i]);
            }
            return ps;
        }, key);
        return key.getKey().longValue();
    }

    private int orderCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM orders", Integer.class);
    }

    private void assertSlotClosed(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("DELIVERY_SLOT_CLOSED");
    }

    /** 신라면 1묶음 주문. extra 는 본문에 더할 필드다. */
    private MvcTestResult order(String extra) {
        return mvc.post().uri("/api/orders").header("X-User-Id", CUSTOMER).header("X-User-Role", "CUSTOMER")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"storeId\":1,\"items\":[{\"productId\":124,\"quantity\":1}],"
                        + "\"address\":\"대구광역시 북구 복현로 100\",\"latitude\":35.8945,\"longitude\":128.6205," + extra + "}")
                .exchange();
    }

    private long orderIdOf(MvcTestResult created) throws Exception {
        assertThat(created).hasStatusOk();
        return Long.parseLong(created.getResponse().getContentAsString().replaceAll("\\D+", ""));
    }

    private MvcTestResult get(long userId, String uri) {
        return mvc.get().uri(uri).header("X-User-Id", userId).header("X-User-Role", "CUSTOMER").exchange();
    }
}
