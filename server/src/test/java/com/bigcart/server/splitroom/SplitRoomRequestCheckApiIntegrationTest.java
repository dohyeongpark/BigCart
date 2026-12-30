package com.bigcart.server.splitroom;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestClock;
import com.bigcart.server.TestClockConfig;
import com.bigcart.server.notification.fcm.FcmSender;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 소분 방 요청 확인 통합 테스트 (실제 MySQL): 참여할 때 고객이 본 금액(expectedAmount)과 품목(items) 개수 상한.
 * 시드: 고객 101~103 은 모두 웰컴 등급. 상품 124 = 신라면 24,990원 30개 → 개당 900원.
 * 수수료율 10%, 배달비 3,500원(할증이면 4,500원). 시계는 테스트마다 2026-12-22(화) 10시에서 시작한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({MySqlTestcontainersConfig.class, TestClockConfig.class})
class SplitRoomRequestCheckApiIntegrationTest {

    static final long HOST = 101;
    static final long MINA = 102;
    static final long JUN = 103;
    static final long RAMEN = 124;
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

    @Autowired
    TestClock clock;

    @MockitoBean
    FcmSender fcmSender;

    @BeforeEach
    void stopClock() {
        clock.set(LocalDateTime.of(2026, 12, 22, 10, 0));
    }

    // ---- 고객이 본 금액(expectedAmount) ----

    @Test
    void 금액_확인에서_본_금액과_서버_계산이_같으면_참여된다() {
        long roomId = newRoom(RAMEN);
        // 900 × 3 = 2,700, 수수료 270 → 300, 배달비 3,500
        int quoted = quotedTotal(MINA, roomId, item(RAMEN, 3));
        assertThat(quoted).isEqualTo(6500);

        MvcTestResult joined = join(MINA, roomId, item(RAMEN, 3), quoted);

        assertThat(joined).hasStatusOk();
        assertThat(approvedAmount(joined)).isEqualTo(6500);
        assertThat(memberCount(roomId)).isEqualTo(1);
    }

    @Test
    void 금액_확인_뒤에_배달비_설정이_바뀌면_409이고_주문도_방의_수량도_그대로다() {
        long roomId = newRoom(RAMEN);
        joined(HOST, roomId, item(RAMEN, 5));
        int quoted = quotedTotal(MINA, roomId, item(RAMEN, 3));
        assertThat(quoted).isEqualTo(6500);

        // 금액을 확인하는 사이 배달비 할증이 켜졌다: 3,500 → 4,500
        withSetting("surcharge_on", "true", () -> {
            assertThat(join(MINA, roomId, item(RAMEN, 3), quoted)).hasStatus(HttpStatus.CONFLICT).bodyJson()
                    .satisfies(json -> {
                        json.assertThat().extractingPath("$.code").isEqualTo("ORDER_AMOUNT_CHANGED");
                        json.assertThat().extractingPath("$.message")
                                .isEqualTo("상품 가격이나 배송비가 바뀌었어요. 금액을 다시 확인해 주세요.");
                    });
            assertThat(orderCount(MINA, roomId)).isZero();
            assertThat(getRoom(MINA, roomId)).hasStatusOk().bodyJson().satisfies(json -> {
                json.assertThat().extractingPath("$.status").isEqualTo("OPEN");
                json.assertThat().extractingPath("$.memberCount").isEqualTo(1);
                json.assertThat().extractingPath("$.products[0].collectedCount").isEqualTo(5);
                json.assertThat().extractingPath("$.myOrderId").isNull();
            });

            // 바뀐 금액을 다시 확인하고 그 금액으로 보내면 참여된다
            int requoted = quotedTotal(MINA, roomId, item(RAMEN, 3));
            assertThat(requoted).isEqualTo(7500);
            MvcTestResult joined = join(MINA, roomId, item(RAMEN, 3), requoted);
            assertThat(joined).hasStatusOk();
            assertThat(approvedAmount(joined)).isEqualTo(7500);
        });
        assertThat(getRoom(MINA, roomId)).hasStatusOk().bodyJson()
                .extractingPath("$.products[0].collectedCount").isEqualTo(8);
    }

    @Test
    void 금액_확인_뒤에_수수료율이나_등급이_바뀌어도_409다() {
        long roomId = newRoom(RAMEN);
        // 900 × 20 = 18,000, 수수료 1,800, 배달비 3,500
        int quoted = quotedTotal(MINA, roomId, item(RAMEN, 20));
        assertThat(quoted).isEqualTo(23300);

        // 수수료율 10% → 20%: 수수료 3,600
        withSetting("fee_rate", "0.20", () -> {
            assertError(join(MINA, roomId, item(RAMEN, 20), quoted), HttpStatus.CONFLICT, "ORDER_AMOUNT_CHANGED");
            assertThat(quotedTotal(MINA, roomId, item(RAMEN, 20))).isEqualTo(25100);
        });
        // 실버 등급(수수료 10% 할인): 수수료 1,620 → 1,700
        jdbc.update("UPDATE users SET stamp_count = 3 WHERE id = ?", MINA);
        try {
            assertError(join(MINA, roomId, item(RAMEN, 20), quoted), HttpStatus.CONFLICT, "ORDER_AMOUNT_CHANGED");
            assertThat(quotedTotal(MINA, roomId, item(RAMEN, 20))).isEqualTo(23200);
        } finally {
            jdbc.update("UPDATE users SET stamp_count = 0 WHERE id = ?", MINA);
        }

        assertThat(orderCount(MINA, roomId)).isZero();
        // 설정과 등급이 돌아오면 처음 본 금액으로 참여된다
        assertThat(join(MINA, roomId, item(RAMEN, 20), quoted)).hasStatusOk();
    }

    @Test
    void 금액_확인_때와_다른_수량을_보내도_409다() {
        long roomId = newRoom(RAMEN);
        int quoted = quotedTotal(MINA, roomId, item(RAMEN, 3));

        assertError(join(MINA, roomId, item(RAMEN, 4), quoted), HttpStatus.CONFLICT, "ORDER_AMOUNT_CHANGED");

        assertThat(orderCount(MINA, roomId)).isZero();
    }

    @Test
    void 본_금액을_보내지_않으면_비교하지_않고_지금_금액으로_참여된다() {
        long roomId = newRoom(RAMEN);
        assertThat(quotedTotal(MINA, roomId, item(RAMEN, 3))).isEqualTo(6500);

        withSetting("surcharge_on", "true", () -> {
            MvcTestResult joined = join(MINA, roomId, item(RAMEN, 3), null);

            assertThat(joined).hasStatusOk();
            assertThat(approvedAmount(joined)).isEqualTo(7500);
        });
    }

    @Test
    void 금액이_달라_거절된_참여는_방을_채우지도_잠가_두지도_않는다() {
        long roomId = newRoom(RAMEN);
        joined(HOST, roomId, item(RAMEN, 27));
        int quoted = quotedTotal(MINA, roomId, item(RAMEN, 3));

        // 마지막 3개를 본 금액과 다른 금액으로 보낸다
        assertError(join(MINA, roomId, item(RAMEN, 3), quoted + 100), HttpStatus.CONFLICT, "ORDER_AMOUNT_CHANGED");

        assertThat(roomStatus(roomId)).isEqualTo("OPEN");
        // 다른 고객이 바로 참여해 방을 채울 수 있다
        assertThat(join(JUN, roomId, item(RAMEN, 3), quoted)).hasStatusOk();
        assertThat(roomStatus(roomId)).isEqualTo("FULL");
    }

    // ---- 품목(items) 개수 상한 ----

    @Test
    void 금액_확인과_참여와_수량_수정의_품목은_방의_상품_수_상한인_5개까지만_받는다() {
        List<Long> products = jdbc.queryForList(
                "SELECT id FROM product WHERE share_unit_count IS NOT NULL ORDER BY id LIMIT 6", Long.class);
        long roomId = newRoom(products.subList(0, 5).stream().mapToLong(Long::longValue).toArray());
        String five = items(products.subList(0, 5));
        // 여섯째는 방에 없는 상품이다
        String six = items(products);

        assertThat(quote(MINA, roomId, five)).hasStatusOk();
        assertTooManyItems(quote(MINA, roomId, six));
        assertTooManyItems(join(MINA, roomId, six, null));
        assertThat(orderCount(MINA, roomId)).isZero();

        assertThat(join(MINA, roomId, five, null)).hasStatusOk();
        assertThat(changeItems(MINA, roomId, five)).hasStatusOk();
        assertTooManyItems(changeItems(MINA, roomId, six));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM order_item oi JOIN orders o ON o.id = oi.order_id"
                + " WHERE o.split_room_id = ? AND o.customer_id = ?", Integer.class, roomId, MINA)).isEqualTo(5);
    }

    @Test
    void 같은_상품을_되풀이해_품목을_늘려도_상한에서_거절한다() {
        long roomId = newRoom(RAMEN);
        String repeated = String.join(",", Collections.nCopies(6, item(RAMEN, 1)));

        assertTooManyItems(quote(MINA, roomId, repeated));
        assertTooManyItems(join(MINA, roomId, repeated, null));
        joined(MINA, roomId, item(RAMEN, 1));
        assertTooManyItems(changeItems(MINA, roomId, repeated));
    }

    @Test
    void 품목이_상한을_넘으면_방을_찾기_전에_거절한다() {
        String six = String.join(",", Collections.nCopies(6, item(RAMEN, 1)));

        // 품목 수를 먼저 보므로 없는 방이어도 404 가 아니라 400 이다. 방을 잠그는 것은 그 뒤다.
        assertTooManyItems(quote(MINA, 999999, six));
        assertTooManyItems(join(MINA, 999999, six, null));
        assertTooManyItems(changeItems(MINA, 999999, six));
        assertError(quote(MINA, 999999, item(RAMEN, 1)), HttpStatus.NOT_FOUND, "NOT_FOUND");
    }

    // ---- 확인 ----

    private static void assertError(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }

    /**
     * 요청 검증의 품목 수 제한에 걸렸는지. 방의 상품과 대조하다 거절한 것(같은 상품을 두 번, 방에 없는 상품)도
     * 400 INVALID_INPUT 이지만 문구가 "items: " 로 시작하지 않는다.
     */
    private static void assertTooManyItems(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.code").isEqualTo("INVALID_INPUT");
            json.assertThat().extractingPath("$.message").asString().startsWith("items: ");
        });
    }

    private int approvedAmount(MvcTestResult joined) {
        return jdbc.queryForObject("SELECT approved_amount FROM orders WHERE id = ?", Integer.class,
                idOf(joined, "$.orderId"));
    }

    /** 취소된 것까지 센 이 고객의 방 주문 수. 거절된 참여는 주문을 남기지 않는다. */
    private int orderCount(long userId, long roomId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE customer_id = ? AND split_room_id = ?",
                Integer.class, userId, roomId);
    }

    private int memberCount(long roomId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE split_room_id = ? AND status != 'CANCELED'",
                Integer.class, roomId);
    }

    private String roomStatus(long roomId) {
        return jdbc.queryForObject("SELECT status FROM split_room WHERE id = ?", String.class, roomId);
    }

    /** app_setting 값을 바꾼 채로 body 를 돌리고 원래 값으로 되돌린다. 다른 테스트 클래스도 같은 DB 를 쓴다. */
    private void withSetting(String key, String value, Runnable body) {
        String before = jdbc.queryForObject("SELECT setting_value FROM app_setting WHERE setting_key = ?",
                String.class, key);
        jdbc.update("UPDATE app_setting SET setting_value = ? WHERE setting_key = ?", value, key);
        try {
            body.run();
        } finally {
            jdbc.update("UPDATE app_setting SET setting_value = ? WHERE setting_key = ?", before, key);
        }
    }

    // ---- 방 제목 ----

    @Test
    void 방_제목에_줄바꿈이나_보이지_않는_글자가_있으면_방을_만들지_않는다() {
        int before = jdbc.queryForObject("SELECT COUNT(*) FROM split_room", Integer.class);

        // 제목은 방이 다 찼을 때 다른 참여자의 알림 본문에 들어간다. JSON 의 \\n 은 줄바꿈, \\u200B 는 폭 없는 공백, \\u202E 는 글자 방향을 뒤집는 문자다
        for (String title : List.of("빅카트 안내\\n환불은 여기로", "라면\\u200B나눠요", "\\u202E요눠나 면라", "\\u200B")) {
            assertThat(send(HttpMethod.POST, HOST, "/api/split-rooms",
                    "{\"title\":\"" + title + "\",\"storeId\":1,\"productIds\":[" + RAMEN + "]}"))
                    .as(title).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
        }

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM split_room", Integer.class)).isEqualTo(before);
        // 보통 글자와 이모지, 비었거나 빈칸뿐인 제목(기본 제목을 쓴다)은 그대로 된다
        for (String title : List.of("라면 🍜 같이 나눠요!", "", "   ")) {
            assertThat(send(HttpMethod.POST, HOST, "/api/split-rooms",
                    "{\"title\":\"" + title + "\",\"storeId\":1,\"productIds\":[" + RAMEN + "]}")).as(title).hasStatusOk();
        }
    }

    // ---- 요청 ----

    private long newRoom(long... productIds) {
        MvcTestResult created = send(HttpMethod.POST, HOST, "/api/split-rooms",
                "{\"title\":\"같이 나눠요\",\"storeId\":1,\"productIds\":" + Arrays.toString(productIds) + "}");
        assertThat(created).hasStatusOk();
        return idOf(created, "$.id");
    }

    /** 요청의 items 한 줄. */
    private static String item(long productId, int quantity) {
        return "{\"productId\":" + productId + ",\"quantity\":" + quantity + "}";
    }

    /** 상품마다 1개씩 고른 items. */
    private static String items(List<Long> productIds) {
        return productIds.stream().map(id -> item(id, 1)).collect(Collectors.joining(","));
    }

    private static long idOf(MvcTestResult result, String path) {
        return JsonPath.<Number>read(body(result), path).longValue();
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    private MvcTestResult getRoom(long userId, long roomId) {
        return send(HttpMethod.GET, userId, "/api/split-rooms/" + roomId, null);
    }

    private MvcTestResult quote(long userId, long roomId, String items) {
        return send(HttpMethod.POST, userId, "/api/split-rooms/" + roomId + "/quote",
                "{\"items\":[" + items + "]," + NEAR + "}");
    }

    /** 금액 확인의 결제 금액(totalAmount). 앱이 참여할 때 expectedAmount 로 보내는 값이다. */
    private int quotedTotal(long userId, long roomId, String items) {
        MvcTestResult quoted = quote(userId, roomId, items);
        assertThat(quoted).hasStatusOk();
        return JsonPath.<Integer>read(body(quoted), "$.totalAmount");
    }

    /** expectedAmount 가 null 이면 보내지 않는다(옛 앱). */
    private MvcTestResult join(long userId, long roomId, String items, Integer expectedAmount) {
        String expected = expectedAmount == null ? "" : ",\"expectedAmount\":" + expectedAmount;
        return send(HttpMethod.POST, userId, "/api/split-rooms/" + roomId + "/orders",
                "{\"items\":[" + items + "]," + NEAR + expected + "}");
    }

    private void joined(long userId, long roomId, String items) {
        assertThat(join(userId, roomId, items, null)).hasStatusOk();
    }

    private MvcTestResult changeItems(long userId, long roomId, String items) {
        return send(HttpMethod.PATCH, userId, "/api/split-rooms/" + roomId + "/orders/me",
                "{\"items\":[" + items + "]}");
    }

    private MvcTestResult send(HttpMethod method, long userId, String uri, String body) {
        MockMvcTester.MockMvcRequestBuilder request = mvc.method(method).uri(uri)
                .header("X-User-Id", userId).header("X-User-Role", "CUSTOMER");
        return body == null ? request.exchange()
                : request.contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }
}
