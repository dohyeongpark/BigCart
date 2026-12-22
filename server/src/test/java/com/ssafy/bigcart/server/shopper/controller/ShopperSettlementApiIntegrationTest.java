package com.ssafy.bigcart.server.shopper.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.bigcart.server.MySqlTestcontainersConfig;
import com.ssafy.bigcart.server.TestClock;
import com.ssafy.bigcart.server.TestClockConfig;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 쇼퍼 배달비 정산 API 통합 테스트 (실제 MySQL). 테스트마다 새 쇼퍼를 만들어 시드 주문과 섞이지 않게 한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({MySqlTestcontainersConfig.class, TestClockConfig.class})
class ShopperSettlementApiIntegrationTest {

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

    /** 2026-12-19(토) 낮. 이번 주는 12-14(월)~12-20(일), 이번 달은 12-01(화)~12-31(목)이다. */
    @BeforeEach
    void 시계를_멈춘다() {
        clock.set(LocalDateTime.of(2026, 12, 19, 17, 46));
    }

    @Test
    void 하루는_오늘_완료한_배달만_한_건마다_3500원이고_할증도_같은_금액이다() {
        long shopper = insertShopper();
        long first = insertOrder(shopper, "COMPLETED", 3500, null, "2026-12-19 00:00:00");
        long surcharged = insertOrder(shopper, "COMPLETED", 4500, null, "2026-12-19 23:59:59");
        insertOrder(shopper, "COMPLETED", 3500, null, "2026-12-18 23:59:59");
        insertOrder(shopper, "COMPLETED", 3500, null, "2026-12-20 00:00:00");
        insertOrder(shopper, "DELIVERING", 3500, null, null);
        insertOrder(shopper, "CANCELED", 3500, null, null);
        insertOrder(insertShopper(), "COMPLETED", 3500, null, "2026-12-19 13:00:00");

        String expected = """
                {"period": "DAY", "startDate": "2026-12-19", "endDate": "2026-12-19",
                 "deliveryCount": 2, "totalAmount": 7000, "groups": [], "deliveries": [
                  {"orderId": %d, "storeName": "코스트코 대구점", "completedAt": "2026-12-19T23:59:59", "amount": 3500},
                  {"orderId": %d, "storeName": "코스트코 대구점", "completedAt": "2026-12-19T00:00:00", "amount": 3500}]}
                """.formatted(surcharged, first);
        assertThat(settlement(shopper, "SHOPPER", "?period=DAY")).hasStatusOk().bodyJson().isStrictlyEqualTo(expected);
        assertThat(settlement(shopper, "SHOPPER", "")).hasStatusOk().bodyJson().isStrictlyEqualTo(expected);
    }

    @Test
    void 일주일은_월요일부터_일요일까지_날짜별로_묶는다() {
        long shopper = insertShopper();
        for (String at : List.of("2026-12-13 23:59:59", "2026-12-14 00:00:00", "2026-12-19 13:20:00",
                "2026-12-19 18:00:00", "2026-12-20 23:59:59", "2026-12-21 00:00:00")) {
            insertOrder(shopper, "COMPLETED", 3500, null, at);
        }

        assertThat(settlement(shopper, "SHOPPER", "?period=WEEK")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"period": "WEEK", "startDate": "2026-12-14", "endDate": "2026-12-20",
                 "deliveryCount": 4, "totalAmount": 14000, "deliveries": [], "groups": [
                  {"startDate": "2026-12-20", "endDate": "2026-12-20", "deliveryCount": 1, "amount": 3500},
                  {"startDate": "2026-12-19", "endDate": "2026-12-19", "deliveryCount": 2, "amount": 7000},
                  {"startDate": "2026-12-14", "endDate": "2026-12-14", "deliveryCount": 1, "amount": 3500}]}
                """);
    }

    @Test
    void 한_달은_주별로_묶고_첫_주와_마지막_주는_이번_달_날짜로_자른다() {
        long shopper = insertShopper();
        for (String at : List.of("2026-11-30 23:59:59", "2026-12-01 00:00:00", "2026-12-07 10:00:00",
                "2026-12-13 10:00:00", "2026-12-31 23:59:59", "2027-01-01 00:00:00")) {
            insertOrder(shopper, "COMPLETED", 3500, null, at);
        }

        assertThat(settlement(shopper, "SHOPPER", "?period=MONTH")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"period": "MONTH", "startDate": "2026-12-01", "endDate": "2026-12-31",
                 "deliveryCount": 4, "totalAmount": 14000, "deliveries": [], "groups": [
                  {"startDate": "2026-12-28", "endDate": "2026-12-31", "deliveryCount": 1, "amount": 3500},
                  {"startDate": "2026-12-07", "endDate": "2026-12-13", "deliveryCount": 2, "amount": 7000},
                  {"startDate": "2026-12-01", "endDate": "2026-12-06", "deliveryCount": 1, "amount": 3500}]}
                """);
    }

    @Test
    void 소분_구매는_배송지_한_곳마다_정산한다() {
        long shopper = insertShopper();
        long room = insertRoom();
        insertOrder(shopper, "COMPLETED", 3500, room, "2026-12-19 12:00:00");
        insertOrder(shopper, "COMPLETED", 3500, room, "2026-12-19 12:30:00");
        insertOrder(shopper, "DELIVERING", 3500, room, null);

        assertThat(settlement(shopper, "SHOPPER", "")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.deliveryCount").isEqualTo(2);
            json.assertThat().extractingPath("$.totalAmount").isEqualTo(7000);
        });
    }

    @Test
    void 배달이_없으면_0원이고_고객은_볼_수_없고_모르는_기간은_거절한다() {
        long shopper = insertShopper();
        assertThat(settlement(shopper, "SHOPPER", "?period=MONTH")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"period": "MONTH", "startDate": "2026-12-01", "endDate": "2026-12-31",
                 "deliveryCount": 0, "totalAmount": 0, "deliveries": [], "groups": []}
                """);
        assertThat(settlement(2, "CUSTOMER", "")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(settlement(shopper, "SHOPPER", "?period=YEAR")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    private MvcTestResult settlement(long userId, String role, String query) {
        return mvc.get().uri("/api/shopper/settlements" + query).header("X-User-Id", userId)
                .header("X-User-Role", role).exchange();
    }

    private long insertShopper() {
        return insert("users", Map.of("email", "settle-" + System.nanoTime() + "@bigcart.test",
                "password_hash", "x", "name", "정산쇼퍼", "phone", "010-0000-9999", "role", "SHOPPER"));
    }

    private long insertRoom() {
        return insert("split_room", Map.of("store_id", 1, "product_id", 124, "host_id", 2, "title", "정산 테스트 방",
                "bundle_price", 24990, "total_count", 30, "unit_price", 900, "status", "FULL",
                "delivery_date", "2026-12-26", "closes_at", "2026-12-26 00:00:00"));
    }

    private long insertOrder(long shopperId, String status, int deliveryFee, Long roomId, String completedAt) {
        Map<String, Object> order = new HashMap<>();
        order.put("customer_id", 2);
        order.put("shopper_id", shopperId);
        order.put("store_id", 1);
        order.put("split_room_id", roomId);
        order.put("delivery_date", roomId == null ? null : "2026-12-26");
        order.put("status", status);
        order.put("address", "대구광역시 북구 복현로 100 (가상 주소)");
        order.put("address_lat", new BigDecimal("35.8945000"));
        order.put("address_lng", new BigDecimal("128.6205000"));
        order.put("fee_rate", new BigDecimal("0.100"));
        order.put("surcharge_applied", deliveryFee > 3500);
        order.put("item_amount", 24990);
        order.put("fee", 2500);
        order.put("delivery_fee", deliveryFee);
        order.put("approved_amount", 24990 + 2500 + deliveryFee);
        order.put("completed_at", completedAt);
        return insert("orders", order);
    }

    private long insert(String table, Map<String, Object> row) {
        return new SimpleJdbcInsert(jdbc).withTableName(table)
                .usingColumns(row.keySet().toArray(String[]::new))
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(row).longValue();
    }
}
