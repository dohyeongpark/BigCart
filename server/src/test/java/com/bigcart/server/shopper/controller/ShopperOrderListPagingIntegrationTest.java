package com.bigcart.server.shopper.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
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

/**
 * 쇼퍼 주문 목록을 나눠 읽기 (실제 MySQL). 수락 대기 목록은 afterId, 내가 맡은 주문은 beforeId 로 이어 읽는다.
 * 시드: 매장 1 = 코스트코 대구점, 고객 2, 승인 쇼퍼 3.
 *
 * 수락 대기 목록에는 다른 테스트가 남긴 주문도 나온다. 그래서 이 테스트의 주문은 주문 시각을 2099년으로 넣어
 * 목록의 맨 뒤에 모으고, 그 앞에 둔 기준 주문(marker)의 번호를 afterId 로 줘서 이 테스트의 주문만 읽는다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class ShopperOrderListPagingIntegrationTest {

    static final long SHOPPER = 3;
    static final String FAR_FUTURE = "2099-01-01 00:00:00";
    static final String PAST = "2026-12-01 10:00:00";

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    // ---- 수락 대기 목록 ----

    @Test
    void 수락_대기_목록을_size와_afterId로_나눠_읽어_이으면_전체와_같다() throws Exception {
        List<Long> created = new ArrayList<>();
        try {
            long marker = insertOrder("PLACED", null, null, FAR_FUTURE, 0);
            created.add(marker);
            // 주문 번호 순서와 주문 시각 순서를 어긋나게 하고, 같은 시각도 섞는다(초 단위).
            int[] seconds = {5, 1, 5, 3, 2, 2, 2};
            List<Long> orders = new ArrayList<>();
            for (int second : seconds) {
                orders.add(insertOrder("PLACED", null, null, FAR_FUTURE, second));
            }
            created.addAll(orders);
            // 오래된 주문부터, 시각이 같으면 주문 번호가 작은 것부터
            List<Long> expected = IntStream.range(0, orders.size()).boxed()
                    .sorted(Comparator.<Integer>comparingInt(i -> seconds[i]).thenComparingLong(orders::get))
                    .map(orders::get).toList();

            assertThat(ids(get(SHOPPER, "/api/shopper/orders/available?afterId=" + marker))).isEqualTo(expected);
            // 최대(100)보다 큰 size 는 100 으로 본다
            assertThat(ids(get(SHOPPER, "/api/shopper/orders/available?size=1000&afterId=" + marker)))
                    .isEqualTo(expected);

            List<Long> paged = new ArrayList<>();
            List<Long> page = ids(get(SHOPPER, "/api/shopper/orders/available?size=3&afterId=" + marker));
            while (!page.isEmpty()) {
                assertThat(page).hasSizeLessThanOrEqualTo(3);
                paged.addAll(page);
                page = ids(get(SHOPPER, "/api/shopper/orders/available?size=3&afterId=" + paged.getLast()));
            }
            assertThat(paged).isEqualTo(expected);

            // 기준으로 준 주문이 그사이 수락돼 목록에서 빠져도 그 자리부터 이어 읽는다
            long accepted = expected.get(2);
            jdbc.update("UPDATE orders SET status = 'ASSIGNED', shopper_id = ? WHERE id = ?", SHOPPER, accepted);
            assertThat(ids(get(SHOPPER, "/api/shopper/orders/available?afterId=" + accepted)))
                    .isEqualTo(expected.subList(3, expected.size()));
        } finally {
            deleteOrders(created);
        }
    }

    @Test
    void 수락_대기_목록의_첫_묶음은_가장_오래된_주문부터다() throws Exception {
        List<Long> created = new ArrayList<>();
        try {
            // 다른 테스트가 남긴 주문보다도 앞에 오게 아주 오래된 시각을 넣는다
            long oldest = insertOrder("PLACED", null, null, "2000-01-01 00:00:00", 0);
            long next = insertOrder("PLACED", null, null, "2000-01-01 00:00:00", 1);
            created.addAll(List.of(oldest, next));

            assertThat(ids(get(SHOPPER, "/api/shopper/orders/available?size=2"))).containsExactly(oldest, next);
            assertThat(ids(get(SHOPPER, "/api/shopper/orders/available?size=1"))).containsExactly(oldest);
        } finally {
            deleteOrders(created);
        }
    }

    @Test
    void 수락_대기_목록은_size를_안_주면_50건까지만_준다() throws Exception {
        List<Long> created = new ArrayList<>();
        try {
            long marker = insertOrder("PLACED", null, null, FAR_FUTURE, 0);
            created.add(marker);
            for (int i = 1; i <= 51; i++) {
                created.add(insertOrder("PLACED", null, null, FAR_FUTURE, i));
            }

            List<Long> firstPage = ids(get(SHOPPER, "/api/shopper/orders/available?afterId=" + marker));
            assertThat(firstPage).hasSize(50);
            assertThat(ids(get(SHOPPER, "/api/shopper/orders/available?afterId=" + firstPage.getLast())))
                    .containsExactly(created.getLast());
            // 기준 없이 읽어도 50건을 넘지 않는다
            assertThat(ids(get(SHOPPER, "/api/shopper/orders/available"))).hasSizeLessThanOrEqualTo(50);
        } finally {
            deleteOrders(created);
        }
    }

    @Test
    void 수락_대기_목록을_나눠_읽어도_소분_방은_한_건만_나온다() throws Exception {
        List<Long> created = new ArrayList<>();
        long roomId = insertRoom();
        try {
            long marker = insertOrder("PLACED", null, null, FAR_FUTURE, 0);
            long before = insertOrder("PLACED", null, null, FAR_FUTURE, 1);
            long roomFirst = insertOrder("PLACED", null, roomId, FAR_FUTURE, 2);
            long between = insertOrder("PLACED", null, null, FAR_FUTURE, 3);
            long roomSecond = insertOrder("PLACED", null, roomId, FAR_FUTURE, 4);
            long after = insertOrder("PLACED", null, null, FAR_FUTURE, 5);
            long roomThird = insertOrder("PLACED", null, roomId, FAR_FUTURE, 6);
            created.addAll(List.of(marker, before, roomFirst, between, roomSecond, after, roomThird));

            List<Long> paged = new ArrayList<>();
            List<Long> page = ids(get(SHOPPER, "/api/shopper/orders/available?size=2&afterId=" + marker));
            while (!page.isEmpty()) {
                paged.addAll(page);
                page = ids(get(SHOPPER, "/api/shopper/orders/available?size=2&afterId=" + paged.getLast()));
            }
            // 방의 주문 셋 가운데 주문 번호가 가장 작은 하나만 나온다
            assertThat(paged).containsExactly(before, roomFirst, between, after);
        } finally {
            deleteOrders(created);
            jdbc.update("DELETE FROM split_room_product WHERE split_room_id = ?", roomId);
            jdbc.update("DELETE FROM split_room WHERE id = ?", roomId);
        }
    }

    @Test
    void 수락_대기_목록은_size가_0이면_400이고_없는_주문_번호를_기준으로_주면_빈_목록이다() throws Exception {
        assertThat(get(SHOPPER, "/api/shopper/orders/available?size=0"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
        assertThat(ids(get(SHOPPER, "/api/shopper/orders/available?afterId=999999999"))).isEmpty();
    }

    // ---- 내가 맡은 주문 ----

    @Test
    void 내_주문은_진행_중인_주문을_먼저_모두_주고_끝난_주문을_나눠_읽어_이으면_전체와_같다() throws Exception {
        long shopper = insertApprovedShopper();
        // 진행 중인 주문 넷은 끝난 주문보다 오래전에 수락해 멈춰 있다(주문 시각이 가장 이르다).
        List<Long> active = new ArrayList<>();
        for (String status : List.of("ASSIGNED", "SHOPPING", "PAID", "DELIVERING")) {
            active.add(insertOrder(status, shopper, null, "2026-11-01 09:00:00", active.size()));
        }
        // 끝난 주문은 주문 번호 순서와 주문 시각 순서를 어긋나게 하고, 같은 시각도 섞는다.
        int[] seconds = {5, 1, 5, 3, 2, 2, 2};
        List<Long> finished = new ArrayList<>();
        for (int i = 0; i < seconds.length; i++) {
            finished.add(insertOrder(i % 3 == 0 ? "CANCELED" : "COMPLETED", shopper, null, PAST, seconds[i]));
        }
        // 최근 주문부터, 시각이 같으면 주문 번호가 큰 것부터
        List<Long> expectedActive = active.reversed();
        List<Long> expectedFinished = IntStream.range(0, finished.size()).boxed()
                .sorted(Comparator.<Integer>comparingInt(i -> seconds[i]).thenComparingLong(finished::get).reversed())
                .map(finished::get).toList();
        List<Long> expected = new ArrayList<>(expectedActive);
        expected.addAll(expectedFinished);

        assertThat(ids(get(shopper, "/api/shopper/orders"))).isEqualTo(expected);
        assertThat(ids(get(shopper, "/api/shopper/orders?size=1000"))).isEqualTo(expected);

        // 첫 응답: 진행 중인 주문 넷 전부 + 끝난 주문 3건. size 는 끝난 주문에만 적용된다.
        List<Long> first = ids(get(shopper, "/api/shopper/orders?size=3"));
        assertThat(first).hasSize(7).startsWith(expectedActive.toArray(Long[]::new));

        List<Long> paged = new ArrayList<>(first);
        List<Long> page = ids(get(shopper, "/api/shopper/orders?size=3&beforeId=" + paged.getLast()));
        while (!page.isEmpty()) {
            assertThat(page).hasSizeLessThanOrEqualTo(3);
            // 진행 중인 주문은 다음 묶음에 다시 나오지 않는다
            assertThat(page).doesNotContainAnyElementsOf(active);
            paged.addAll(page);
            page = ids(get(shopper, "/api/shopper/orders?size=3&beforeId=" + paged.getLast()));
        }
        assertThat(paged).isEqualTo(expected);
    }

    @Test
    void 내_주문의_끝난_주문은_size를_안_주면_50건까지만_주고_진행_중인_주문은_그와_상관없이_나온다() throws Exception {
        long shopper = insertApprovedShopper();
        long stuck = insertOrder("ASSIGNED", shopper, null, "2026-11-01 09:00:00", 0);
        List<Long> finished = new ArrayList<>();
        for (int i = 0; i < 51; i++) {
            finished.add(insertOrder("COMPLETED", shopper, null, PAST, i));
        }

        List<Long> first = ids(get(shopper, "/api/shopper/orders"));
        assertThat(first).hasSize(51);
        assertThat(first.getFirst()).isEqualTo(stuck);
        // 51번째 끝난 주문(가장 오래된 것)은 다음 묶음에 온다
        assertThat(ids(get(shopper, "/api/shopper/orders?beforeId=" + first.getLast())))
                .containsExactly(finished.getFirst());
    }

    @Test
    void 내_주문은_진행_중인_주문을_기준으로_주면_빈_목록이다() throws Exception {
        long shopper = insertApprovedShopper();
        long finished = insertOrder("COMPLETED", shopper, null, PAST, 0);
        // 진행 중인 주문이 끝난 주문보다 나중 것이라, 기준으로 받아들이면 끝난 주문이 나온다
        long active = insertOrder("SHOPPING", shopper, null, PAST, 10);

        assertThat(ids(get(shopper, "/api/shopper/orders"))).containsExactly(active, finished);
        assertThat(ids(get(shopper, "/api/shopper/orders?beforeId=" + active))).isEmpty();
    }

    @Test
    void 내_주문은_size가_0이면_400이고_남의_주문_번호나_없는_번호를_기준으로_주면_빈_목록이다() throws Exception {
        long shopper = insertApprovedShopper();
        long other = insertApprovedShopper();
        insertOrder("COMPLETED", shopper, null, PAST, 0);
        // 다른 쇼퍼의 주문이 내 주문보다 나중 것이라, 기준으로 받아들이면 내 주문이 나온다
        long othersOrder = insertOrder("COMPLETED", other, null, PAST, 10);

        assertThat(get(shopper, "/api/shopper/orders?size=0"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
        assertThat(ids(get(shopper, "/api/shopper/orders?beforeId=" + othersOrder))).isEmpty();
        assertThat(ids(get(shopper, "/api/shopper/orders?beforeId=999999999"))).isEmpty();
    }

    private static List<Long> ids(MvcTestResult list) throws Exception {
        List<Number> ids = JsonPath.read(list.getResponse().getContentAsString(), "$[*].id");
        return ids.stream().map(Number::longValue).toList();
    }

    private MvcTestResult get(long userId, String uri) {
        return mvc.get().uri(uri).header("X-User-Id", userId).header("X-User-Role", "SHOPPER").exchange();
    }

    /** 고객 2 의 주문 한 건(품목 하나). 주문 시각은 base 에서 second 초 뒤다. roomId 가 있으면 소분 주문이다. */
    private long insertOrder(String status, Long shopperId, Long roomId, String base, int second) {
        Map<String, Object> order = new HashMap<>();
        order.put("customer_id", 2);
        order.put("shopper_id", shopperId);
        order.put("store_id", 1);
        order.put("split_room_id", roomId);
        order.put("status", status);
        order.put("address", "대구광역시 북구 복현로 100 (가상 주소)");
        order.put("address_lat", new BigDecimal("35.8945000"));
        order.put("address_lng", new BigDecimal("128.6205000"));
        order.put("delivery_date", roomId == null ? null : "2099-01-03");
        order.put("fee_rate", new BigDecimal("0.100"));
        order.put("item_amount", 24990);
        order.put("fee", 2500);
        order.put("delivery_fee", 3500);
        order.put("approved_amount", 30990);
        long orderId = insert("orders", order);
        jdbc.update("UPDATE orders SET created_at = TIMESTAMP(?) + INTERVAL ? SECOND WHERE id = ?",
                base, second, orderId);
        jdbc.update("INSERT INTO order_item (order_id, product_id, product_name, quantity, unit_price) "
                + "VALUES (?, 124, '테스트 상품', 1, 24990)", orderId);
        return orderId;
    }

    /** 다 찬(FULL) 소분 방. 상품은 신라면(124) 하나다. */
    private long insertRoom() {
        long roomId = insert("split_room", Map.of("store_id", 1, "host_id", 2, "title", "나눠 읽기 테스트 방",
                "status", "FULL", "delivery_date", "2099-01-03", "closes_at", "2099-01-03 00:00:00"));
        jdbc.update("INSERT INTO split_room_product (split_room_id, product_id, bundle_price, bundle_count, unit_price) "
                + "SELECT ?, id, price, share_unit_count, CEIL(price / share_unit_count / 100) * 100 "
                + "FROM product WHERE id = 124", roomId);
        return roomId;
    }

    /** 다른 테스트의 주문과 섞이지 않게 쓰는 새 쇼퍼. */
    private long insertApprovedShopper() {
        long id = insert("users", Map.of("email", "paging-" + System.nanoTime() + "@bigcart.test",
                "password_hash", "x", "name", "테스트쇼퍼", "phone", "010-0000-9999", "role", "SHOPPER"));
        jdbc.update("INSERT INTO shopper_membership (user_id, card_image_url, status) VALUES (?, '/x.jpg', 'APPROVED')",
                id);
        return id;
    }

    private long insert(String table, Map<String, Object> row) {
        return new SimpleJdbcInsert(jdbc).withTableName(table)
                .usingColumns(row.keySet().toArray(String[]::new))
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(row).longValue();
    }

    /** 수락 대기 목록은 모든 쇼퍼가 함께 보므로, 만든 주문을 다른 테스트에 남기지 않는다. */
    private void deleteOrders(List<Long> orderIds) {
        for (long orderId : orderIds) {
            jdbc.update("DELETE FROM orders WHERE id = ?", orderId);
        }
    }
}
