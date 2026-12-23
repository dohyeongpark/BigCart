package com.ssafy.bigcart.server.order.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.bigcart.server.MySqlTestcontainersConfig;
import com.ssafy.bigcart.server.TestClock;
import com.ssafy.bigcart.server.TestClockConfig;
import java.math.BigDecimal;
import java.math.RoundingMode;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 배송 중인 주문의 배달 현황(고객 주문 상세의 delivery)과 쇼퍼 위치 보내기 API 통합 테스트 (실제 MySQL).
 * 시드 매장 1 = 코스트코 대구점. 배송지는 매장에서 정북으로 놓아 거리 계산이 눈에 보이게 한다.
 * 출발·배달 완료 시각은 DB 시계, 쇼퍼 위치를 받은 시각은 서버 시계(TestClock)라서 위치의 나이는 시계를 돌려 만든다.
 * 테스트마다 새 쇼퍼와 고객을 만들어 서버 메모리의 위치와 시드 주문이 섞이지 않게 한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({MySqlTestcontainersConfig.class, TestClockConfig.class})
class OrderDeliveryProgressApiIntegrationTest {

    static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 23, 14, 0);
    static final double STORE_LAT = 35.9063700;
    static final String STORE_LNG = "128.6180920";
    /** 지구 평균 반지름 (km). DeliveryRangeChecker 와 같은 값. */
    static final double EARTH_RADIUS_KM = 6371.0;
    static final int QUARTER_HOUR = 15 * 60;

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
        clock.set(NOW);
    }

    // ---- 쇼퍼 위치를 받지 못했을 때 ----

    @Test
    void 배송_중이_아니면_배달_현황이_없다() {
        long shopper = insertShopper(null);
        long customer = insertCustomer("김민지", null, null);
        long paid = insertOrder(customer, shopper, null, "PAID", 10);
        long completed = insertOrder(customer, shopper, null, "DELIVERING", 10);
        depart(completed, QUARTER_HOUR);
        complete(completed, 60);

        assertThat(order(customer, paid)).hasStatusOk().bodyJson().extractingPath("$.delivery").isNull();
        assertThat(order(customer, completed)).hasStatusOk().bodyJson().extractingPath("$.delivery").isNull();
    }

    @Test
    void 방금_출발한_주문은_0퍼센트에서_시작하고_쇼퍼와_내_사진_주소만_준다() {
        long shopper = insertShopper("/uploads/profile/shopper.jpg");
        long customer = insertCustomer("김민지", null, "/uploads/profile/me.jpg");
        long orderId = insertOrder(customer, shopper, null, "DELIVERING", 10);
        depart(orderId, 0);

        // 쇼퍼 좌표나 주소 같은 다른 값은 없다.
        assertThat(order(customer, orderId)).hasStatusOk().bodyJson().extractingPath("$.delivery")
                .isEqualTo(Map.of("progressPercent", 0, "estimated", true,
                        "shopperProfileImageUrl", "/uploads/profile/shopper.jpg",
                        "myProfileImageUrl", "/uploads/profile/me.jpg", "stopsBeforeMe", List.of()));
    }

    @Test
    void 사진이_없으면_주소가_null_이다() {
        long shopper = insertShopper(null);
        long customer = insertCustomer("김민지", null, null);
        long orderId = insertOrder(customer, shopper, null, "DELIVERING", 10);
        depart(orderId, 0);

        assertThat(order(customer, orderId)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.delivery.shopperProfileImageUrl").isNull();
            json.assertThat().extractingPath("$.delivery.myProfileImageUrl").isNull();
        });
    }

    @Test
    void 위치를_받지_못하면_출발한_뒤_지난_시간으로_추정한다() {
        long shopper = insertShopper(null);
        long customer = insertCustomer("김민지", null, null);
        long orderId = insertOrder(customer, shopper, null, "DELIVERING", 10);
        depart(orderId, QUARTER_HOUR);

        // 시속 20km 로 15분 = 5km, 길은 10km
        assertProgress(customer, orderId, 50, true);
    }

    // ---- 쇼퍼 위치 보내기 ----

    @Test
    void 쇼퍼가_위치를_보내면_고객에게_그_위치로_보여_준다() {
        long shopper = insertShopper(null);
        long customer = insertCustomer("김민지", null, null);
        long orderId = insertOrder(customer, shopper, null, "DELIVERING", 10);
        depart(orderId, QUARTER_HOUR);

        assertThat(report(shopper, "SHOPPER", location(4))).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"delivering": true}
                """);
        assertProgress(customer, orderId, 40, false);

        assertThat(report(shopper, "SHOPPER", location(7))).hasStatusOk();
        assertProgress(customer, orderId, 70, false);
    }

    @Test
    void 위치가_1분_넘게_끊기면_마지막_위치에서_시간으로_추정한다() {
        long shopper = insertShopper(null);
        long customer = insertCustomer("김민지", null, null);
        long orderId = insertOrder(customer, shopper, null, "DELIVERING", 10);
        depart(orderId, QUARTER_HOUR);
        assertThat(report(shopper, "SHOPPER", location(4))).hasStatusOk();

        clock.set(NOW.plusSeconds(60));
        assertProgress(customer, orderId, 40, false);

        // 4km 지점에서 6분(2km) 더 왔다고 본다.
        clock.set(NOW.plusMinutes(6));
        assertProgress(customer, orderId, 60, true);
    }

    @Test
    void 위치를_못_얻어_좌표_없이_보내면_계속_보낼지만_답하고_추정은_그대로다() {
        long shopper = insertShopper(null);
        long customer = insertCustomer("김민지", null, null);
        long orderId = insertOrder(customer, shopper, null, "DELIVERING", 10);
        depart(orderId, QUARTER_HOUR);

        assertThat(report(shopper, "SHOPPER", "{}")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"delivering": true}
                """);
        assertThat(report(shopper, "SHOPPER", null)).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"delivering": true}
                """);
        assertProgress(customer, orderId, 50, true);
    }

    @Test
    void 배송_중인_주문이_없는_쇼퍼의_위치는_기억하지_않는다() {
        long shopper = insertShopper(null);
        long customer = insertCustomer("김민지", null, null);
        insertOrder(customer, shopper, null, "PAID", 10);

        assertThat(report(shopper, "SHOPPER", location(4))).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"delivering": false}
                """);

        long orderId = insertOrder(customer, shopper, null, "DELIVERING", 10);
        depart(orderId, QUARTER_HOUR);
        assertProgress(customer, orderId, 50, true);
    }

    @Test
    void 배달을_모두_마친_뒤에_온_위치는_버리고_기억한_위치도_지운다() {
        long shopper = insertShopper(null);
        long customer = insertCustomer("김민지", null, null);
        long first = insertOrder(customer, shopper, null, "DELIVERING", 10);
        depart(first, QUARTER_HOUR);
        assertThat(report(shopper, "SHOPPER", location(4))).hasStatusOk();
        complete(first, 0);

        assertThat(report(shopper, "SHOPPER", location(9))).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"delivering": false}
                """);

        // 앞선 배달의 위치가 남아 있었다면 40% 나 90% 로 보였을 것이다.
        long second = insertOrder(customer, shopper, null, "DELIVERING", 10);
        depart(second, QUARTER_HOUR);
        assertProgress(customer, second, 50, true);
    }

    @Test
    void 다른_쇼퍼의_위치는_쓰지_않는다() {
        long shopper = insertShopper(null);
        long other = insertShopper(null);
        long customer = insertCustomer("김민지", null, null);
        long orderId = insertOrder(customer, shopper, null, "DELIVERING", 10);
        depart(orderId, QUARTER_HOUR);
        depart(insertOrder(customer, other, null, "DELIVERING", 10), QUARTER_HOUR);

        assertThat(report(other, "SHOPPER", location(9))).hasStatusOk();

        assertProgress(customer, orderId, 50, true);
    }

    @Test
    void 위치는_쇼퍼만_보낼_수_있고_좌표가_하나뿐이거나_범위를_벗어나면_INVALID_INPUT_이다() {
        long shopper = insertShopper(null);
        long customer = insertCustomer("김민지", null, null);
        long orderId = insertOrder(customer, shopper, null, "DELIVERING", 10);
        depart(orderId, QUARTER_HOUR);

        assertThat(report(customer, "CUSTOMER", location(4))).hasStatus(HttpStatus.FORBIDDEN)
                .bodyJson().extractingPath("$.code").isEqualTo("FORBIDDEN");
        for (String body : List.of("{\"latitude\": 35.9}", "{\"longitude\": 128.6}",
                "{\"latitude\": 90.1, \"longitude\": 128.6}", "{\"latitude\": 35.9, \"longitude\": -180.1}")) {
            assertThat(report(shopper, "SHOPPER", body)).hasStatus(HttpStatus.BAD_REQUEST)
                    .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
        }
        assertProgress(customer, orderId, 50, true);
    }

    // ---- 소분 구매: 나보다 먼저 받는 고객 ----

    @Test
    void 소분_주문은_매장에서_가까운_순서로_나보다_먼저_받는_고객을_보여_준다() {
        long shopper = insertShopper(null);
        long far = insertCustomer("박하나", null, null);
        long middle = insertCustomer("이두리", nickname("둘째"), null);
        long near = insertCustomer("정하늘", null, "/uploads/profile/near.jpg");
        long room = insertRoom(far);
        // 먼 곳부터 주문해도 순서는 거리로 정한다.
        long farOrder = insertOrder(far, shopper, room, "DELIVERING", 10);
        long middleOrder = insertOrder(middle, shopper, room, "DELIVERING", 5);
        long nearOrder = insertOrder(near, shopper, room, "DELIVERING", 2);
        for (long orderId : List.of(farOrder, middleOrder, nearOrder)) {
            depart(orderId, 0);
        }
        String middleName = jdbc.queryForObject("SELECT nickname FROM users WHERE id = ?", String.class, middle);

        assertThat(order(near, nearOrder)).hasStatusOk().bodyJson()
                .extractingPath("$.delivery.stopsBeforeMe").asArray().isEmpty();
        assertThat(order(middle, middleOrder)).hasStatusOk().bodyJson()
                .extractingPath("$.delivery.stopsBeforeMe").asArray()
                .containsExactly(stop("정○○", "/uploads/profile/near.jpg", 40, false));
        // 실명은 가리고 닉네임은 그대로, 주소나 좌표는 없다.
        assertThat(order(far, farOrder)).hasStatusOk().bodyJson()
                .extractingPath("$.delivery.stopsBeforeMe").asArray()
                .containsExactly(stop("정○○", "/uploads/profile/near.jpg", 20, false), stop(middleName, null, 50, false));
    }

    @Test
    void 앞_배송지를_배달하면_그곳부터_다시_추정하고_배달_완료로_표시한다() {
        long shopper = insertShopper(null);
        long far = insertCustomer("박하나", null, null);
        long middle = insertCustomer("이두리", null, null);
        long near = insertCustomer("정하늘", null, null);
        long room = insertRoom(far);
        long nearOrder = insertOrder(near, shopper, room, "DELIVERING", 2);
        long middleOrder = insertOrder(middle, shopper, room, "DELIVERING", 5);
        long farOrder = insertOrder(far, shopper, room, "DELIVERING", 10);
        for (long orderId : List.of(nearOrder, middleOrder, farOrder)) {
            depart(orderId, 4 * QUARTER_HOUR);
        }

        // 첫 배송지(2km)를 배달하기 전에는 오래 지나도 그 구간의 90% 인 1.8km 에서 멈춘다.
        assertProgress(far, farOrder, 18, true);
        assertProgress(middle, middleOrder, 36, true);

        // 2km 지점에서 배달을 마친 지 6분(2km) → 4km 지점
        complete(nearOrder, 6 * 60);
        assertThat(order(far, farOrder)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.delivery.progressPercent").isEqualTo(40);
            json.assertThat().extractingPath("$.delivery.stopsBeforeMe").asArray()
                    .containsExactly(stop("정○○", null, 20, true), stop("이○○", null, 50, false));
        });
        assertProgress(middle, middleOrder, 80, true);
        assertThat(order(near, nearOrder)).hasStatusOk().bodyJson().extractingPath("$.delivery").isNull();
    }

    @Test
    void 소분_주문도_쇼퍼_위치가_오면_다음_배송지까지_남은_거리로_놓는다() {
        long shopper = insertShopper(null);
        long far = insertCustomer("박하나", null, null);
        long near = insertCustomer("정하늘", null, null);
        long room = insertRoom(far);
        long nearOrder = insertOrder(near, shopper, room, "DELIVERING", 2);
        long farOrder = insertOrder(far, shopper, room, "DELIVERING", 10);
        depart(nearOrder, QUARTER_HOUR);
        depart(farOrder, QUARTER_HOUR);

        // 첫 배송지(2km)까지 0.5km 남았다.
        assertThat(report(shopper, "SHOPPER", location(1.5))).hasStatusOk();
        assertProgress(far, farOrder, 15, false);
        assertProgress(near, nearOrder, 75, false);

        // 첫 배송지를 지나쳐 6km 지점에 있어도, 배달하기 전에는 그 배송지를 넘지 않는다(2km 에서 4km 떨어져 구간 시작).
        assertThat(report(shopper, "SHOPPER", location(6))).hasStatusOk();
        assertProgress(far, farOrder, 0, false);

        complete(nearOrder, 0);
        assertProgress(far, farOrder, 60, false);
    }

    @Test
    void 매장에서_거리가_같으면_먼저_주문한_고객이_먼저_받는다() {
        long shopper = insertShopper(null);
        long first = insertCustomer("정하늘", null, null);
        long second = insertCustomer("박하나", null, null);
        long room = insertRoom(first);
        long firstOrder = insertOrder(first, shopper, room, "DELIVERING", 5);
        long secondOrder = insertOrder(second, shopper, room, "DELIVERING", 5);
        depart(firstOrder, 0);
        depart(secondOrder, 0);

        assertThat(order(first, firstOrder)).hasStatusOk().bodyJson()
                .extractingPath("$.delivery.stopsBeforeMe").asArray().isEmpty();
        // 같은 곳이어도 막대에서 겹치지 않게 300m 떨어진 것으로 놓는다: 5 / 5.3
        assertThat(order(second, secondOrder)).hasStatusOk().bodyJson()
                .extractingPath("$.delivery.stopsBeforeMe").asArray().containsExactly(stop("정○○", null, 94, false));
    }

    @Test
    void 같은_방이어도_취소된_주문은_길에_넣지_않는다() {
        long shopper = insertShopper(null);
        long far = insertCustomer("박하나", null, null);
        long canceled = insertCustomer("정하늘", null, null);
        long room = insertRoom(far);
        insertOrder(canceled, shopper, room, "CANCELED", 2);
        long farOrder = insertOrder(far, shopper, room, "DELIVERING", 10);
        depart(farOrder, 0);

        assertThat(order(far, farOrder)).hasStatusOk().bodyJson()
                .extractingPath("$.delivery.stopsBeforeMe").asArray().isEmpty();
    }

    // ---- 도우미 ----

    private void assertProgress(long customerId, long orderId, int percent, boolean estimated) {
        assertThat(order(customerId, orderId)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.delivery.progressPercent").isEqualTo(percent);
            json.assertThat().extractingPath("$.delivery.estimated").isEqualTo(estimated);
        });
    }

    private static Map<String, Object> stop(String name, String profileImageUrl, int positionPercent, boolean delivered) {
        Map<String, Object> stop = new HashMap<>();
        stop.put("name", name);
        stop.put("profileImageUrl", profileImageUrl);
        stop.put("positionPercent", positionPercent);
        stop.put("delivered", delivered);
        return stop;
    }

    private MvcTestResult order(long customerId, long orderId) {
        return mvc.get().uri("/api/orders/" + orderId)
                .header("X-User-Id", customerId).header("X-User-Role", "CUSTOMER").exchange();
    }

    /** body 가 null 이면 본문 없이 보낸다. */
    private MvcTestResult report(long userId, String role, String body) {
        var request = mvc.post().uri("/api/shopper/location").header("X-User-Id", userId).header("X-User-Role", role);
        return body == null ? request.exchange() : request.contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    /** 매장에서 정북으로 km 떨어진 위치. */
    private static String location(double km) {
        return "{\"latitude\": " + north(km) + ", \"longitude\": " + STORE_LNG + "}";
    }

    private static BigDecimal north(double km) {
        return BigDecimal.valueOf(STORE_LAT + Math.toDegrees(km / EARTH_RADIUS_KM)).setScale(7, RoundingMode.HALF_UP);
    }

    /** 닉네임은 유일해야 해서 테스트마다 다르게 만든다. */
    private static String nickname(String prefix) {
        return prefix + (System.nanoTime() % 1_000_000_000L);
    }

    private long insertShopper(String profileImageUrl) {
        return insertUser("SHOPPER", "배달쇼퍼", null, profileImageUrl);
    }

    private long insertCustomer(String name, String nickname, String profileImageUrl) {
        return insertUser("CUSTOMER", name, nickname, profileImageUrl);
    }

    private long insertUser(String role, String name, String nickname, String profileImageUrl) {
        Map<String, Object> user = new HashMap<>();
        user.put("email", "delivery-" + System.nanoTime() + "@bigcart.test");
        user.put("password_hash", "x");
        user.put("name", name);
        user.put("nickname", nickname);
        user.put("profile_image_url", profileImageUrl);
        user.put("phone", "010-0000-9999");
        user.put("role", role);
        return insert("users", user);
    }

    /** 신라면(시드 상품 124) 한 묶음을 나누는 방. */
    private long insertRoom(long hostId) {
        long roomId = insert("split_room", Map.of("store_id", 1, "host_id", hostId, "title", "배달 현황 테스트 방",
                "status", "FULL", "delivery_date", "2026-12-26", "closes_at", "2026-12-26 00:00:00"));
        insert("split_room_product", Map.of("split_room_id", roomId, "product_id", 124,
                "bundle_price", 24990, "bundle_count", 30, "unit_price", 900));
        return roomId;
    }

    /** 배송지가 매장에서 정북으로 km 떨어진 주문. */
    private long insertOrder(long customerId, long shopperId, Long roomId, String status, double km) {
        Map<String, Object> order = new HashMap<>();
        order.put("customer_id", customerId);
        order.put("shopper_id", shopperId);
        order.put("store_id", 1);
        order.put("split_room_id", roomId);
        order.put("delivery_date", roomId == null ? null : "2026-12-26");
        order.put("status", status);
        order.put("address", "대구광역시 북구 가상로 " + (int) (km * 10));
        order.put("address_lat", north(km));
        order.put("address_lng", new BigDecimal(STORE_LNG));
        order.put("fee_rate", new BigDecimal("0.100"));
        order.put("item_amount", 24990);
        order.put("fee", 2500);
        order.put("delivery_fee", 3500);
        order.put("approved_amount", 30990);
        return insert("orders", order);
    }

    /** 배송 출발 이력을 DB 시계로 secondsAgo 초 전에 남긴다. */
    private void depart(long orderId, int secondsAgo) {
        jdbc.update("""
                INSERT INTO order_status_history (order_id, status, changed_at)
                VALUES (?, 'DELIVERING', NOW() - INTERVAL ? SECOND)
                """, orderId, secondsAgo);
    }

    /** 문 앞 배달을 DB 시계로 secondsAgo 초 전에 마쳤다. */
    private void complete(long orderId, int secondsAgo) {
        jdbc.update("UPDATE orders SET status = 'COMPLETED', completed_at = NOW() - INTERVAL ? SECOND WHERE id = ?",
                secondsAgo, orderId);
    }

    private long insert(String table, Map<String, Object> row) {
        return new SimpleJdbcInsert(jdbc).withTableName(table)
                .usingColumns(row.keySet().toArray(String[]::new))
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(row).longValue();
    }
}
