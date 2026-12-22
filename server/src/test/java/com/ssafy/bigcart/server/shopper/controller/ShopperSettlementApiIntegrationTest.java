package com.ssafy.bigcart.server.shopper.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.bigcart.server.MySqlTestcontainersConfig;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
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
@Import(MySqlTestcontainersConfig.class)
class ShopperSettlementApiIntegrationTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void 완료한_배달만_한_건마다_3500원으로_정산하고_할증도_같은_금액이다() {
        long shopper = insertShopper();
        long first = insertOrder(shopper, "COMPLETED", 3500, null, "2026-12-20 12:00:00");
        long surcharged = insertOrder(shopper, "COMPLETED", 4500, null, "2026-12-21 12:00:00");
        insertOrder(shopper, "DELIVERING", 3500, null, null);
        insertOrder(shopper, "CANCELED", 3500, null, null);
        insertOrder(insertShopper(), "COMPLETED", 3500, null, "2026-12-21 13:00:00");

        assertThat(settlement(shopper, "SHOPPER")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"amountPerDelivery": 3500, "deliveryCount": 2, "totalAmount": 7000, "deliveries": [
                  {"orderId": %d, "amount": 3500, "completedAt": "2026-12-21T12:00:00",
                   "destination": "대구광역시 북구", "splitRoomTitle": null},
                  {"orderId": %d, "amount": 3500, "completedAt": "2026-12-20T12:00:00",
                   "destination": "대구광역시 북구", "splitRoomTitle": null}]}
                """.formatted(surcharged, first));
    }

    @Test
    void 소분_구매는_배송지_한_곳마다_정산한다() {
        long shopper = insertShopper();
        long room = insertRoom();
        insertOrder(shopper, "COMPLETED", 3500, room, "2026-12-26 12:00:00");
        insertOrder(shopper, "COMPLETED", 3500, room, "2026-12-26 12:30:00");
        insertOrder(shopper, "DELIVERING", 3500, room, null);

        assertThat(settlement(shopper, "SHOPPER")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.deliveryCount").isEqualTo(2);
            json.assertThat().extractingPath("$.totalAmount").isEqualTo(7000);
            json.assertThat().extractingPath("$.deliveries[0].splitRoomTitle").isEqualTo("정산 테스트 방");
        });
    }

    @Test
    void 완료한_배달이_없으면_0원이고_고객은_볼_수_없다() {
        assertThat(settlement(insertShopper(), "SHOPPER")).hasStatusOk().bodyJson().isStrictlyEqualTo(
                "{\"amountPerDelivery\": 3500, \"deliveryCount\": 0, \"totalAmount\": 0, \"deliveries\": []}");
        assertThat(settlement(2, "CUSTOMER")).hasStatus(HttpStatus.FORBIDDEN);
    }

    private MvcTestResult settlement(long userId, String role) {
        return mvc.get().uri("/api/shopper/settlements").header("X-User-Id", userId).header("X-User-Role", role)
                .exchange();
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
