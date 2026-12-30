package com.bigcart.server.splitroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.jayway.jsonpath.JsonPath;
import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestClock;
import com.bigcart.server.TestClockConfig;
import com.bigcart.server.notification.fcm.FcmSender;
import com.bigcart.server.splitroom.service.SplitRoomAutoCancelScheduler;
import com.bigcart.server.splitroom.service.SplitRoomService;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatcher;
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
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 소분 방 API 와 자동 취소 통합 테스트 (실제 MySQL).
 * 시드: 고객 101~103 은 모두 웰컴 등급, 쇼퍼 3 은 승인됨.
 * 상품 124 = 신라면 24,990원 30개 → 개당 900원, 상품 134 = 참치 10개 → 개당 2,400원.
 * 시계는 테스트마다 2026-12-22(화) 10시에서 시작한다. 그날 만든 방은 12-26(토)에 배송한다.
 * 매분 도는 자동 취소도 같은 시계를 보므로, 마감 뒤로 옮긴 시계에서는 테스트보다 먼저 취소할 수 있다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({MySqlTestcontainersConfig.class, TestClockConfig.class})
class SplitRoomApiIntegrationTest {

    static final long HOST = 101;
    static final long MINA = 102;
    static final long JUN = 103;
    /** 시드 고객 민지. 이 테스트의 어느 방에도 들어가지 않는다. */
    static final long OUTSIDER = 2;
    static final long SHOPPER = 3;
    static final long RAMEN = 124;
    static final long TUNA = 134;
    static final long SALMON = 190;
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

    @Autowired
    TransactionTemplate tx;

    @Autowired
    SplitRoomService service;

    @Autowired
    SplitRoomAutoCancelScheduler scheduler;

    @MockitoBean
    FcmSender fcmSender;

    @BeforeEach
    void stopClock() {
        clock.set(LocalDateTime.of(2026, 12, 22, 10, 0));
        jdbc.update("UPDATE users SET fcm_token = 'shopper-device' WHERE id = ?", SHOPPER);
    }

    // ---- 나눌 상품 · 방 만들기 · 목록 · 삭제 ----

    @Test
    void 나눌_상품은_낱개_수가_있는_상품만_많이_주문한_순으로_준다() {
        Integer before = jdbc.queryForObject("SELECT total_order_count FROM product WHERE id = 390", Integer.class);
        jdbc.update("UPDATE product SET total_order_count = 9999999 WHERE id = 390");
        try {
            assertThat(send(HttpMethod.GET, HOST, "/api/split-rooms/products", null))
                    .hasStatusOk().bodyJson().satisfies(json -> {
                        json.assertThat().extractingPath("$.length()").isEqualTo(36);
                        json.assertThat().extractingPath("$[0].id").isEqualTo(390);
                        json.assertThat().extractingPath("$[?(@.id == 190)]").asArray().isEmpty();
                        String ramen = "$[?(@.id == 124)]";
                        json.assertThat().extractingPath(ramen + ".name").asArray()
                                .containsExactly("농심 신라면 120g x 30개");
                        json.assertThat().extractingPath(ramen + ".spec").asArray().containsExactly("120g x 30개");
                        json.assertThat().extractingPath(ramen + ".bundlePrice").asArray().containsExactly(24990);
                        json.assertThat().extractingPath(ramen + ".bundleCount").asArray().containsExactly(30);
                        json.assertThat().extractingPath(ramen + ".unitPrice").asArray().containsExactly(900);
                    });
        } finally {
            jdbc.update("UPDATE product SET total_order_count = ? WHERE id = 390", before);
        }
    }

    @Test
    void 방을_만들면_0명인_방이_생기고_가격과_배송일과_마감이_정해진다() {
        MvcTestResult created = createRoom(HOST, "라면 한 봉지도 좋아요", RAMEN);
        assertThat(created).hasStatusOk();
        long roomId = idOf(created, "$.id");

        String room = """
                {"id": %d, "title": "라면 한 봉지도 좋아요", "status": "OPEN",
                 "store": {"id": 1, "name": "코스트코 대구점"},
                 "products": [{"product": {
                                   "id": 124, "name": "농심 신라면 120g x 30개", "spec": "120g x 30개",
                                   "imageUrl": "https://www.costco.co.kr/medias/sys_master/images/he9/h9a/9867844190238.jpg",
                                   "bundlePrice": 24990, "bundleCount": 30, "unitPrice": 900},
                               "collectedCount": 0, "myQuantity": 0}],
                 "memberCount": 0, "deliveryFee": 3500,
                 "deliveryDate": "2026-12-26", "closesAt": "2026-12-26T00:00:00",
                 "isHost": true, "myOrderId": null}""".formatted(roomId);
        assertThat(created).bodyJson().isStrictlyEqualTo(room);
        assertThat(getRoom(HOST, roomId)).hasStatusOk().bodyJson().isStrictlyEqualTo(room);
        assertThat(getRoom(MINA, roomId)).hasStatusOk().bodyJson().extractingPath("$.isHost").isEqualTo(false);
    }

    @Test
    void 금요일에_만든_방은_다음_주_토요일에_배송한다() {
        clock.set(LocalDateTime.of(2026, 12, 25, 9, 0));

        assertThat(createRoom(HOST, "금요일 방", RAMEN)).hasStatusOk().bodyJson()
                .extractingPath("$.deliveryDate").isEqualTo("2027-01-02");
    }

    @Test
    void 제목을_비우면_기본_제목이고_30자가_넘으면_거절한다() {
        assertThat(createRoom(HOST, "  ", RAMEN)).hasStatusOk().bodyJson()
                .extractingPath("$.title").isEqualTo("함께 나눠요");
        assertThat(createRoom(HOST, "가".repeat(30), RAMEN)).hasStatusOk();
        assertError(createRoom(HOST, "가".repeat(31), RAMEN), HttpStatus.BAD_REQUEST, "INVALID_INPUT");
    }

    @Test
    void 나눌_수_없는_상품이나_없는_매장으로는_방을_못_만들고_쇼퍼는_쓸_수_없다() {
        assertError(createRoom(HOST, "연어 나눠요", SALMON), HttpStatus.BAD_REQUEST, "INVALID_INPUT");
        assertError(createRoom(HOST, "없는 상품", 999999), HttpStatus.BAD_REQUEST, "INVALID_INPUT");
        assertError(send(HttpMethod.POST, HOST, "/api/split-rooms", "{\"storeId\":99,\"productIds\":[124]}"),
                HttpStatus.NOT_FOUND, "NOT_FOUND");
        assertError(mvc.get().uri("/api/split-rooms").header("X-User-Id", SHOPPER)
                .header("X-User-Role", "SHOPPER").exchange(), HttpStatus.FORBIDDEN, "FORBIDDEN");
    }

    @Test
    void 방_가격은_만든_때의_값으로_고정된다() {
        long roomId = newRoom();
        jdbc.update("UPDATE product SET price = 45000 WHERE id = ?", RAMEN);
        try {
            assertThat(getRoom(MINA, roomId)).hasStatusOk().bodyJson().satisfies(json -> {
                json.assertThat().extractingPath("$.products[0].product.bundlePrice").isEqualTo(24990);
                json.assertThat().extractingPath("$.products[0].product.unitPrice").isEqualTo(900);
            });
            assertThat(quote(MINA, roomId, 3, "")).hasStatusOk().bodyJson()
                    .extractingPath("$.itemsAmount").isEqualTo(2700);
        } finally {
            jdbc.update("UPDATE product SET price = 24990 WHERE id = ?", RAMEN);
        }
    }

    @Test
    void 목록은_모집_중인_방_다_찬_방_순서로_최신순이고_닫히거나_지난_방은_빠진다() {
        clock.set(LocalDateTime.of(2026, 12, 16, 10, 0));
        long expired = newRoom();
        long delivered = newRoom();
        long deliveredOrder = joined(MINA, delivered, 30);
        jdbc.update("UPDATE orders SET status = 'COMPLETED', shopper_id = 3 WHERE id = ?", deliveredOrder);
        clock.set(LocalDateTime.of(2026, 12, 22, 10, 0));
        long older = newRoom();
        long full = newRoom();
        joined(MINA, full, 30);
        long newer = newRoom();
        long deleted = newRoom();
        assertThat(deleteRoom(HOST, deleted)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(send(HttpMethod.GET, MINA, "/api/split-rooms", null)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[*].id").asArray()
                    .containsSubsequence((int) newer, (int) older, (int) full)
                    .doesNotContain((int) deleted, (int) expired, (int) delivered);
            json.assertThat().extractingPath("$[?(@.id == " + full + ")].products[0].myQuantity").asArray().containsExactly(30);
        });
        assertThat(getRoom(MINA, deleted)).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("CANCELED");
        assertError(getRoom(MINA, 999999), HttpStatus.NOT_FOUND, "NOT_FOUND");
    }

    @Test
    void 방은_방장만_다른_참여자가_없을_때만_지우고_방장의_주문은_전액_환불한다() {
        long roomId = newRoom();
        long hostOrder = joined(HOST, roomId, 2);
        joined(MINA, roomId, 3);

        assertError(deleteRoom(MINA, roomId), HttpStatus.FORBIDDEN, "FORBIDDEN");
        assertError(deleteRoom(HOST, roomId), HttpStatus.CONFLICT, "SPLIT_ROOM_HAS_MEMBERS");
        assertThat(leave(MINA, roomId)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(deleteRoom(HOST, roomId)).hasStatus(HttpStatus.NO_CONTENT);

        assertRefunded(hostOrder, "ROOM_DELETED", HOST);
        assertThat(roomStatus(roomId)).isEqualTo("CANCELED");
        assertError(join(MINA, roomId, 1), HttpStatus.CONFLICT, "SPLIT_ROOM_CLOSED");
        assertError(deleteRoom(HOST, roomId), HttpStatus.CONFLICT, "SPLIT_ROOM_CLOSED");
    }

    // ---- 상품이 여러 개인 방 ----

    @Test
    void 방에_상품을_5개까지_담고_고른_순서대로_보여_준다() {
        assertThat(createRoom(HOST, "같이 사요", TUNA, RAMEN)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.products[*].product.id").asArray().containsExactly(134, 124);
            json.assertThat().extractingPath("$.products[*].product.unitPrice").asArray().containsExactly(2400, 900);
        });

        List<Long> splittable = jdbc.queryForList(
                "SELECT id FROM product WHERE share_unit_count IS NOT NULL ORDER BY id LIMIT 6", Long.class);
        assertThat(createRoom(HOST, "다섯 개", ids(splittable.subList(0, 5)))).hasStatusOk();
        assertError(createRoom(HOST, "여섯 개", ids(splittable)), HttpStatus.BAD_REQUEST, "INVALID_INPUT");
        assertError(createRoom(HOST, "없음"), HttpStatus.BAD_REQUEST, "INVALID_INPUT");
        assertError(createRoom(HOST, "같은 상품", RAMEN, RAMEN), HttpStatus.BAD_REQUEST, "INVALID_INPUT");
        int before = roomCount();
        assertError(createRoom(HOST, "연어도", RAMEN, SALMON), HttpStatus.BAD_REQUEST, "INVALID_INPUT");
        assertThat(roomCount()).isEqualTo(before);
    }

    @Test
    void 참여자는_원하는_상품만_골라_한_번에_주문하고_상품마다_남은_수량을_센다() {
        long roomId = newRoom(RAMEN, TUNA);
        joinedWith(HOST, roomId, item(TUNA, 7));

        // 900 × 3 + 2,400 × 2 = 7,500, 수수료 750 → 800, 배달비는 상품 수와 상관없이 한 번
        String both = item(TUNA, 2) + "," + item(RAMEN, 3);
        assertThat(quoteItems(MINA, roomId, both, "")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"items": [{"productId": 124, "quantity": 3, "unitPrice": 900, "amount": 2700},
                           {"productId": 134, "quantity": 2, "unitPrice": 2400, "amount": 4800}],
                 "itemsAmount": 7500, "serviceFee": 800, "deliveryFee": 3500, "totalAmount": 11800,
                 "deliveryAvailable": true, "deliveryUnavailableReason": null}""");
        long orderId = joinedWith(MINA, roomId, both);

        assertThat(orderItems(orderId)).containsExactly("124 x3", "134 x2");
        assertThat(jdbc.queryForObject("SELECT approved_amount FROM orders WHERE id = ?", Integer.class, orderId))
                .isEqualTo(11800);
        assertThat(getRoom(MINA, roomId)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.memberCount").isEqualTo(2);
            json.assertThat().extractingPath("$.products[*].collectedCount").asArray().containsExactly(3, 9);
            json.assertThat().extractingPath("$.products[*].myQuantity").asArray().containsExactly(3, 2);
        });
        // 라면은 27개 남았어도 참치는 1개뿐이다
        assertError(joinItems(JUN, roomId, item(RAMEN, 1) + "," + item(TUNA, 2)),
                HttpStatus.CONFLICT, "SPLIT_QUANTITY_EXCEEDED");
        assertError(joinItems(JUN, roomId, ""), HttpStatus.BAD_REQUEST, "INVALID_INPUT");
        assertError(joinItems(JUN, roomId, item(354, 1)), HttpStatus.BAD_REQUEST, "INVALID_INPUT");
        assertError(joinItems(JUN, roomId, item(RAMEN, 1) + "," + item(RAMEN, 1)),
                HttpStatus.BAD_REQUEST, "INVALID_INPUT");
        assertThat(getRoom(MINA, roomId)).hasStatusOk().bodyJson().extractingPath("$.memberCount").isEqualTo(2);
    }

    @Test
    void 상품을_더하거나_빼서_고치면_품목과_금액이_함께_바뀐다() {
        long roomId = newRoom(RAMEN, TUNA);
        long orderId = joinedWith(MINA, roomId, item(RAMEN, 3));

        assertThat(changeItems(MINA, roomId, item(RAMEN, 1) + "," + item(TUNA, 4))).hasStatusOk().bodyJson()
                .extractingPath("$.products[*].myQuantity").asArray().containsExactly(1, 4);
        assertThat(orderItems(orderId)).containsExactly("124 x1", "134 x4");

        assertThat(changeItems(MINA, roomId, item(TUNA, 10))).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.products[*].collectedCount").asArray().containsExactly(0, 10);
            json.assertThat().extractingPath("$.status").isEqualTo("OPEN");
        });
        assertThat(orderItems(orderId)).containsExactly("134 x10");
        // 2,400 × 10 = 24,000, 수수료 2,400, 배달비 3,500
        assertThat(jdbc.queryForMap("SELECT item_amount, fee, approved_amount FROM orders WHERE id = ?", orderId))
                .containsEntry("item_amount", 24000).containsEntry("fee", 2400).containsEntry("approved_amount", 29900);

        assertError(changeItems(MINA, roomId, item(TUNA, 11)), HttpStatus.CONFLICT, "SPLIT_QUANTITY_EXCEEDED");
        assertError(changeItems(MINA, roomId, ""), HttpStatus.BAD_REQUEST, "INVALID_INPUT");
        assertThat(orderItems(orderId)).containsExactly("134 x10");
    }

    @Test
    void 모든_상품이_다_차야_모집이_끝나고_하나만_차면_계속_모집한다() {
        long roomId = newRoom(RAMEN, TUNA);
        long first = joinedWith(MINA, roomId, item(RAMEN, 30));
        assertThat(roomStatus(roomId)).isEqualTo("OPEN");
        assertThat(leave(MINA, roomId)).hasStatus(HttpStatus.NO_CONTENT);
        assertRefunded(first, "ROOM_LEFT", MINA);
        long second = joinedWith(MINA, roomId, item(RAMEN, 30));

        long last = joinedWith(JUN, roomId, item(TUNA, 10));

        assertThat(roomStatus(roomId)).isEqualTo("FULL");
        verify(fcmSender, timeout(2000)).send(eq("shopper-device"), argThat(data ->
                String.valueOf(second).equals(data.get("orderId")) && data.containsKey("body")
                        && data.get("body").contains("코스트코 대구점 · 상품 2개")));
        assertThat(notifications(last)).containsExactly("STATUS_CHANGED 소분 방이 다 찼어요");
        assertClosed(roomId);
    }

    @Test
    void 마감까지_한_상품이라도_안_차면_다_찬_상품만_산_사람도_전액_환불한다() {
        long roomId = newRoom(RAMEN, TUNA);
        long ramenOrder = joinedWith(MINA, roomId, item(RAMEN, 30));
        long tunaOrder = joinedWith(JUN, roomId, item(TUNA, 9));

        clock.set(LocalDateTime.of(2026, 12, 26, 0, 0));
        scheduler.cancelOverdueRooms();

        assertThat(roomStatus(roomId)).isEqualTo("CANCELED");
        assertRefunded(ramenOrder, "ROOM_NOT_FILLED", null);
        assertRefunded(tunaOrder, "ROOM_NOT_FILLED", null);
    }

    // ---- 참여 · 수량 수정 · 나가기 ----

    @Test
    void 참여하면_금액_확인과_같은_금액으로_주문되고_방의_인원과_수량이_늘어난다() {
        long roomId = newRoom();

        // 상품 900 × 3 = 2,700, 수수료 270 → 300, 배달비 3,500 → 6,500
        assertThat(quote(MINA, roomId, 3, "," + NEAR)).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"items": [{"productId": 124, "quantity": 3, "unitPrice": 900, "amount": 2700}],
                 "itemsAmount": 2700, "serviceFee": 300, "deliveryFee": 3500, "totalAmount": 6500,
                 "deliveryAvailable": true, "deliveryUnavailableReason": null}""");
        long orderId = joined(MINA, roomId, 3);

        Map<String, Object> order = jdbc.queryForMap("SELECT * FROM orders WHERE id = ?", orderId);
        assertThat(order).containsEntry("status", "PLACED").containsEntry("customer_id", MINA)
                .containsEntry("store_id", 1L).containsEntry("split_room_id", roomId)
                .containsEntry("item_amount", 2700).containsEntry("fee", 300)
                .containsEntry("delivery_fee", 3500).containsEntry("approved_amount", 6500)
                .containsEntry("delivery_time", null).containsEntry("request_note", "벨 눌러 주세요");
        assertThat(order.get("delivery_date")).hasToString("2026-12-26");
        assertThat(jdbc.queryForMap("SELECT product_id, product_name, quantity, unit_price FROM order_item"
                + " WHERE order_id = ?", orderId)).containsEntry("product_id", RAMEN)
                .containsEntry("product_name", "농심 신라면 120g x 30개")
                .containsEntry("quantity", 3).containsEntry("unit_price", 900);
        assertThat(getRoom(MINA, roomId)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.memberCount").isEqualTo(1);
            json.assertThat().extractingPath("$.products[0].collectedCount").isEqualTo(3);
            json.assertThat().extractingPath("$.myOrderId").isEqualTo((int) orderId);
            json.assertThat().extractingPath("$.products[0].myQuantity").isEqualTo(3);
        });
        assertThat(getRoom(JUN, roomId)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.memberCount").isEqualTo(1);
            json.assertThat().extractingPath("$.myOrderId").isNull();
        });
        assertError(join(MINA, roomId, 1), HttpStatus.CONFLICT, "SPLIT_ALREADY_JOINED");
    }

    @Test
    void 남은_수량이나_배송_범위를_어기면_참여할_수_없고_주문이_남지_않는다() {
        long roomId = newRoom();
        joined(HOST, roomId, 28);

        assertError(join(MINA, 999999, 1), HttpStatus.NOT_FOUND, "NOT_FOUND");
        assertError(join(MINA, roomId, 0), HttpStatus.BAD_REQUEST, "INVALID_INPUT");
        assertError(join(MINA, roomId, 3), HttpStatus.CONFLICT, "SPLIT_QUANTITY_EXCEEDED");
        assertError(quote(MINA, roomId, 3, ""), HttpStatus.CONFLICT, "SPLIT_QUANTITY_EXCEEDED");
        assertError(join(MINA, roomId, 1, FAR), HttpStatus.BAD_REQUEST, "OUT_OF_DELIVERY_RANGE");
        assertThat(quote(MINA, roomId, 2, "," + FAR)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.deliveryAvailable").isEqualTo(false);
            json.assertThat().extractingPath("$.deliveryUnavailableReason").asString().contains("20km");
        });

        assertThat(getRoom(MINA, roomId)).hasStatusOk().bodyJson().extractingPath("$.memberCount").isEqualTo(1);
    }

    @Test
    void 등급_할인은_방에_참여할_때의_수수료에도_들어간다() {
        long roomId = newRoom();
        jdbc.update("UPDATE users SET stamp_count = 3 WHERE id = ?", MINA);
        long orderId;
        try {
            // 900 × 20 = 18,000, 수수료 1,800에서 실버 10%를 할인한 1,620을 올려 1,700
            assertThat(quote(MINA, roomId, 20, "")).hasStatusOk().bodyJson()
                    .extractingPath("$.serviceFee").isEqualTo(1700);
            orderId = joined(MINA, roomId, 20);
        } finally {
            jdbc.update("UPDATE users SET stamp_count = 0 WHERE id = ?", MINA);
        }
        assertThat(jdbc.queryForObject("SELECT fee FROM orders WHERE id = ?", Integer.class, orderId)).isEqualTo(1700);
    }

    @Test
    void 수량을_고치면_주문할_때의_할인율과_배달비로_다시_계산하고_금액_확인도_같은_금액이다() {
        long roomId = newRoom();
        long orderId = joined(MINA, roomId, 3);
        joined(JUN, roomId, 5);
        // 참여한 뒤 미나는 실버(수수료 10% 할인)가 되고 배달비 할증이 켜졌다
        jdbc.update("UPDATE users SET stamp_count = 3 WHERE id = ?", MINA);
        jdbc.update("UPDATE app_setting SET setting_value = 'true' WHERE setting_key = 'surcharge_on'");
        try {
            // 900 × 20 = 18,000, 수수료 1,800(실버로 계산하면 1,700), 배달비 3,500(할증이면 4,500)
            assertThat(quote(MINA, roomId, 20, "")).hasStatusOk().bodyJson().satisfies(json -> {
                json.assertThat().extractingPath("$.serviceFee").isEqualTo(1800);
                json.assertThat().extractingPath("$.deliveryFee").isEqualTo(3500);
                json.assertThat().extractingPath("$.totalAmount").isEqualTo(23300);
            });
            // 아직 참여하지 않은 사람은 지금 배달비로 계산한다
            assertThat(quote(HOST, roomId, 1, "")).hasStatusOk().bodyJson()
                    .extractingPath("$.deliveryFee").isEqualTo(4500);

            assertThat(changeQuantity(MINA, roomId, 20)).hasStatusOk().bodyJson().satisfies(json -> {
                json.assertThat().extractingPath("$.products[0].myQuantity").isEqualTo(20);
                json.assertThat().extractingPath("$.products[0].collectedCount").isEqualTo(25);
                json.assertThat().extractingPath("$.status").isEqualTo("OPEN");
            });
        } finally {
            jdbc.update("UPDATE users SET stamp_count = 0 WHERE id = ?", MINA);
            jdbc.update("UPDATE app_setting SET setting_value = 'false' WHERE setting_key = 'surcharge_on'");
        }
        assertThat(jdbc.queryForMap("SELECT item_amount, fee, delivery_fee, approved_amount FROM orders WHERE id = ?",
                orderId)).containsEntry("item_amount", 18000).containsEntry("fee", 1800)
                .containsEntry("delivery_fee", 3500).containsEntry("approved_amount", 23300);

        // 남이 5개를 가져갔으니 내 수량까지 더해 25개까지 고를 수 있다
        assertError(quote(MINA, roomId, 26, ""), HttpStatus.CONFLICT, "SPLIT_QUANTITY_EXCEEDED");
        assertError(changeQuantity(MINA, roomId, 26), HttpStatus.CONFLICT, "SPLIT_QUANTITY_EXCEEDED");
        assertThat(quote(MINA, roomId, 25, "")).hasStatusOk();
        assertError(changeQuantity(HOST, roomId, 1), HttpStatus.NOT_FOUND, "NOT_FOUND");
        assertError(leave(HOST, roomId), HttpStatus.NOT_FOUND, "NOT_FOUND");
    }

    @Test
    void 방장은_참여한_뒤_나갈_수_없고_수량_수정과_방_삭제만_할_수_있다() {
        long roomId = newRoom();
        long orderId = joined(HOST, roomId, 3);

        assertError(leave(HOST, roomId), HttpStatus.FORBIDDEN, "FORBIDDEN");

        assertThat(getRoom(HOST, roomId)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.myOrderId").isEqualTo((int) orderId);
            json.assertThat().extractingPath("$.products[0].collectedCount").isEqualTo(3);
        });
        assertThat(changeQuantity(HOST, roomId, 2)).hasStatusOk();
        assertThat(deleteRoom(HOST, roomId)).hasStatus(HttpStatus.NO_CONTENT);
        assertRefunded(orderId, "ROOM_DELETED", HOST);
    }

    @Test
    void 나가면_전액_환불되고_남은_수량이_늘어나며_다시_참여할_수_있다() {
        long roomId = newRoom();
        long first = joined(MINA, roomId, 29);
        assertError(join(JUN, roomId, 2), HttpStatus.CONFLICT, "SPLIT_QUANTITY_EXCEEDED");

        assertThat(leave(MINA, roomId)).hasStatus(HttpStatus.NO_CONTENT);

        assertRefunded(first, "ROOM_LEFT", MINA);
        assertThat(notifications(first)).containsExactly("STATUS_CHANGED 주문이 취소됐어요");
        joined(JUN, roomId, 2);
        long second = joined(MINA, roomId, 4);
        assertThat(getRoom(MINA, roomId)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.memberCount").isEqualTo(2);
            json.assertThat().extractingPath("$.products[0].collectedCount").isEqualTo(6);
            json.assertThat().extractingPath("$.myOrderId").isEqualTo((int) second);
        });
    }

    @Test
    void 딱_맞게_차면_FULL이_되고_쇼퍼에게_한_번_참여자_모두에게_알린_뒤_아무것도_못_바꾼다() {
        long roomId = newRoom();
        long first = joined(MINA, roomId, 20);
        verify(fcmSender, after(500).never()).send(eq("shopper-device"), argThat(isNewOrder(first)));

        long last = joined(JUN, roomId, 10);

        assertThat(roomStatus(roomId)).isEqualTo("FULL");
        verify(fcmSender, timeout(2000)).send(eq("shopper-device"), argThat(isNewOrder(first)));
        verify(fcmSender, after(500).never()).send(eq("shopper-device"), argThat(isNewOrder(last)));
        assertThat(notifications(first)).containsExactly("STATUS_CHANGED 소분 방이 다 찼어요");
        assertThat(notifications(last)).containsExactly("STATUS_CHANGED 소분 방이 다 찼어요");
        assertClosed(roomId);
    }

    @Test
    void 수량을_고쳐서_딱_맞게_차도_FULL이_되고_쇼퍼에게_알린다() {
        long roomId = newRoom();
        long orderId = joined(MINA, roomId, 20);
        joined(JUN, roomId, 5);

        assertThat(changeQuantity(MINA, roomId, 25)).hasStatusOk().bodyJson()
                .extractingPath("$.status").isEqualTo("FULL");

        verify(fcmSender, timeout(2000)).send(eq("shopper-device"), argThat(isNewOrder(orderId)));
        assertError(leave(MINA, roomId), HttpStatus.CONFLICT, "SPLIT_ROOM_CLOSED");
    }

    @Test
    void 모집_마감이_지난_방은_자동_취소가_돌기_전이라도_모집이_끝난_방이다() {
        long roomId = newRoom();
        joined(MINA, roomId, 3);
        clock.set(LocalDateTime.of(2026, 12, 25, 23, 59, 59));
        assertThat(quote(MINA, roomId, 4, "")).hasStatusOk();

        clock.set(LocalDateTime.of(2026, 12, 26, 0, 0));

        assertClosed(roomId);
        assertThat(send(HttpMethod.GET, MINA, "/api/split-rooms", null)).hasStatusOk().bodyJson()
                .extractingPath("$[*].id").asArray().doesNotContain((int) roomId);
    }

    // ---- 방이 바뀌었다는 신호 ----

    @Test
    void 다른_고객이_참여하면_그_방에_있는_고객에게만_방이_바뀌었다고_알린다() {
        long roomId = newRoom();
        withDevices(() -> {
            joined(MINA, roomId, 3);
            // 방장은 참여하지 않았어도 자기 방이라 받는다. 제목이 없어 앱은 알림을 띄우지 않고 방 목록과 방 상세만 다시 불러온다
            verify(fcmSender, after(500).times(1)).sendSilent("host-device", roomChanged(roomId, HOST));

            joined(JUN, roomId, 3);

            verify(fcmSender, after(500).times(2)).sendSilent("host-device", roomChanged(roomId, HOST));
            verify(fcmSender, times(1)).sendSilent("mina-device", roomChanged(roomId, MINA));
            // 요청한 본인은 응답으로 알고, 방에 없는 고객은 소분 화면의 10초 갱신으로 안다
            verify(fcmSender, never()).sendSilent(eq("jun-device"), any());
            verify(fcmSender, never()).sendSilent(eq("outsider-device"), any());
            verify(fcmSender, never()).send(any(), argThat(data -> "SPLIT_ROOM_CHANGED".equals(data.get("type"))));
        });
    }

    @Test
    void 방을_만들거나_지울_때는_알릴_사람이_없어_신호를_보내지_않는다() {
        withDevices(() -> {
            long roomId = newRoom();
            joined(HOST, roomId, 3);
            assertThat(deleteRoom(HOST, roomId)).hasStatus2xxSuccessful();

            verify(fcmSender, after(500).never()).sendSilent(any(), any());
        });
    }

    @Test
    void 같은_수량으로_고치면_아무것도_바꾸지_않고_신호도_보내지_않는다() {
        long roomId = newRoom(RAMEN, TUNA);
        long orderId = idOf(joinItems(MINA, roomId, item(RAMEN, 3) + "," + item(TUNA, 2)), "$.orderId");
        List<Long> itemIds = jdbc.queryForList("SELECT id FROM order_item WHERE order_id = ? ORDER BY id", Long.class, orderId);
        withDevices(() -> {
            // 순서만 바꿔 보낸 같은 수량
            assertThat(changeItems(MINA, roomId, item(TUNA, 2) + "," + item(RAMEN, 3))).hasStatusOk().bodyJson()
                    .extractingPath("$.products[*].myQuantity").asArray().containsExactly(3, 2);

            verify(fcmSender, after(500).never()).sendSilent(any(), any());
            assertThat(jdbc.queryForList("SELECT id FROM order_item WHERE order_id = ? ORDER BY id", Long.class, orderId))
                    .isEqualTo(itemIds);

            // 상품을 하나 빼면 바뀐 것이라 방장에게 알린다
            assertThat(changeItems(MINA, roomId, item(RAMEN, 3))).hasStatusOk();
            verify(fcmSender, timeout(2000).times(1)).sendSilent("host-device", roomChanged(roomId, HOST));
        });
    }

    @Test
    void 나가면_방에_남은_고객에게만_알리고_나간_뒤로는_그_방_소식을_받지_않는다() {
        long roomId = newRoom();
        joined(MINA, roomId, 3);
        joined(JUN, roomId, 3);
        withDevices(() -> {
            assertThat(leave(JUN, roomId)).hasStatus2xxSuccessful();
            assertThat(changeQuantity(MINA, roomId, 5)).hasStatusOk();

            // 준이 나간 것은 방장과 미나가, 미나가 수량을 고친 것은 방장만 받는다
            verify(fcmSender, after(500).times(2)).sendSilent("host-device", roomChanged(roomId, HOST));
            verify(fcmSender, times(1)).sendSilent("mina-device", roomChanged(roomId, MINA));
            verify(fcmSender, never()).sendSilent(eq("jun-device"), any());
        });
    }

    @Test
    void 방이_다_차면_참여자는_알림으로_알고_참여하지_않은_방장만_신호를_받는다() {
        long roomId = newRoom();
        joined(MINA, roomId, 20);
        withDevices(() -> {
            joined(JUN, roomId, 10);

            verify(fcmSender, timeout(2000)).send(eq("mina-device"), argThat(data -> "소분 방이 다 찼어요".equals(data.get("title"))));
            verify(fcmSender, timeout(2000)).send(eq("jun-device"), argThat(data -> "소분 방이 다 찼어요".equals(data.get("title"))));
            verify(fcmSender, after(500).times(1)).sendSilent("host-device", roomChanged(roomId, HOST));
            verify(fcmSender, never()).sendSilent(eq("mina-device"), any());
            verify(fcmSender, never()).sendSilent(eq("jun-device"), any());
        });
    }

    @Test
    void 자동_취소되면_참여자는_취소_알림으로_알고_참여하지_않은_방장만_신호를_받는다() {
        long roomId = newRoom();
        long orderId = joined(MINA, roomId, 20);
        clock.set(LocalDateTime.of(2026, 12, 26, 0, 0));
        withDevices(() -> {
            // 다른 테스트가 남긴 방도 함께 취소되므로 이 방과 이 주문의 것만 센다
            scheduler.cancelOverdueRooms();

            assertThat(roomStatus(roomId)).isEqualTo("CANCELED");
            verify(fcmSender, timeout(2000).times(1)).send(eq("mina-device"), argThat(data ->
                    "주문이 취소됐어요".equals(data.get("title")) && String.valueOf(orderId).equals(data.get("orderId"))));
            verify(fcmSender, after(500).times(1)).sendSilent("host-device", roomChanged(roomId, HOST));
            verify(fcmSender, never()).sendSilent("mina-device", roomChanged(roomId, MINA));
        });
    }

    /** 방장·미나·준과 방에 없는 고객(민지)에게 토큰을 넣고 body 를 돌린다. 그 전에 보낸 것은 세지 않는다. */
    private void withDevices(Runnable body) {
        Map<Long, String> devices = Map.of(HOST, "host-device", MINA, "mina-device", JUN, "jun-device",
                OUTSIDER, "outsider-device");
        devices.forEach((userId, token) -> jdbc.update("UPDATE users SET fcm_token = ? WHERE id = ?", token, userId));
        clearInvocations(fcmSender);
        try {
            body.run();
        } finally {
            devices.keySet().forEach(userId -> jdbc.update("UPDATE users SET fcm_token = NULL WHERE id = ?", userId));
        }
    }

    private static Map<String, String> roomChanged(long roomId, long userId) {
        return Map.of("type", "SPLIT_ROOM_CHANGED", "roomId", String.valueOf(roomId), "userId", String.valueOf(userId));
    }

    // ---- 동시 요청 ----

    @Test
    void 한_개_남은_방에_두_명이_동시에_주문하면_한_명만_참여한다() throws Exception {
        long roomId = newRoom();
        joined(HOST, roomId, 29);

        List<MvcTestResult> results = atOnce(roomId, () -> join(MINA, roomId, 1), () -> join(JUN, roomId, 1));

        assertOnlyOneSucceeds(results, "SPLIT_ROOM_CLOSED");
        assertThat(collected(roomId)).isEqualTo(30);
        assertThat(roomStatus(roomId)).isEqualTo("FULL");
    }

    @Test
    void 세_개_남은_방에_두_명이_동시에_2개씩_주문하면_뒷사람은_앞사람의_주문을_센다() throws Exception {
        long roomId = newRoom();
        joined(HOST, roomId, 27);

        List<MvcTestResult> results = atOnce(roomId, () -> join(MINA, roomId, 2), () -> join(JUN, roomId, 2));

        assertOnlyOneSucceeds(results, "SPLIT_QUANTITY_EXCEEDED");
        assertThat(collected(roomId)).isEqualTo(29);
        assertThat(roomStatus(roomId)).isEqualTo("OPEN");
    }

    @Test
    void 자동_취소를_동시에_불러도_환불과_이력은_한_번만_남는다() throws Exception {
        long roomId = newRoom();
        long orderId = joined(MINA, roomId, 3);
        clock.set(LocalDateTime.of(2026, 12, 26, 0, 0));
        Callable<Boolean> autoCancel = () -> {
            service.autoCancel(roomId);
            return true;
        };

        atOnce(roomId, autoCancel, autoCancel);

        assertRefunded(orderId, "ROOM_NOT_FILLED", null);
        assertThat(notifications(orderId)).containsExactly("AUTO_CANCELED 주문이 취소됐어요");
    }

    @RepeatedTest(5)
    void 쇼퍼의_수락과_자동_취소가_겹쳐도_방_전체가_둘_중_하나로만_끝난다() throws Exception {
        long roomId = newRoom();
        long first = joined(MINA, roomId, 10);
        long second = joined(JUN, roomId, 20);
        clock.set(LocalDateTime.of(2026, 12, 26, 12, 0));

        boolean accepted = atOnce(roomId,
                () -> mvc.post().uri("/api/shopper/orders/" + second + "/accept")
                        .header("X-User-Id", SHOPPER).header("X-User-Role", "SHOPPER").exchange()
                        .getResponse().getStatus() == 200,
                () -> {
                    service.autoCancel(roomId);
                    return true;
                }).getFirst();

        assertThat(roomStatus(roomId)).isEqualTo(accepted ? "FULL" : "CANCELED");
        assertThat(jdbc.queryForList("SELECT status FROM orders WHERE split_room_id = ?", String.class, roomId))
                .hasSize(2).containsOnly(accepted ? "ASSIGNED" : "CANCELED");
        if (!accepted) {
            assertRefunded(first, "NO_SHOPPER", null);
            assertRefunded(second, "NO_SHOPPER", null);
        }
    }

    // ---- 자동 취소 ----

    @Test
    void 마감까지_안_찬_방은_주문을_모두_전액_환불하고_두_번_돌아도_결과가_같다() {
        long roomId = newRoom();
        long emptyRoom = newRoom();
        long first = joined(MINA, roomId, 20);
        long second = joined(JUN, roomId, 9);
        clock.set(LocalDateTime.of(2026, 12, 25, 23, 59, 59));
        scheduler.cancelOverdueRooms();
        assertThat(roomStatus(roomId)).isEqualTo("OPEN");

        clock.set(LocalDateTime.of(2026, 12, 26, 0, 0));
        scheduler.cancelOverdueRooms();
        scheduler.cancelOverdueRooms();

        assertThat(roomStatus(roomId)).isEqualTo("CANCELED");
        assertThat(roomStatus(emptyRoom)).isEqualTo("CANCELED");
        for (long orderId : List.of(first, second)) {
            assertRefunded(orderId, "ROOM_NOT_FILLED", null);
            assertThat(notifications(orderId)).containsExactly("AUTO_CANCELED 주문이 취소됐어요");
        }
        assertThat(jdbc.queryForObject("SELECT body FROM notification WHERE order_id = ?", String.class, first))
                .contains("마감까지", "전액 환불");
    }

    @Test
    void 다_찬_방은_배송일_낮_12시까지_수락이_없을_때만_취소된다() {
        long waiting = newRoom();
        long first = joined(MINA, waiting, 10);
        long second = joined(JUN, waiting, 20);
        long accepted = newRoom();
        long acceptedOrder = joined(MINA, accepted, 30);
        jdbc.update("UPDATE orders SET status = 'ASSIGNED', shopper_id = ? WHERE id = ?", SHOPPER, acceptedOrder);
        clock.set(LocalDateTime.of(2026, 12, 26, 11, 59, 59));
        scheduler.cancelOverdueRooms();
        assertThat(roomStatus(waiting)).isEqualTo("FULL");

        clock.set(LocalDateTime.of(2026, 12, 26, 12, 0));
        scheduler.cancelOverdueRooms();
        scheduler.cancelOverdueRooms();
        // 목록에서 고른 뒤 잠그는 사이에 쇼퍼가 수락한 경우와 같다
        service.autoCancel(accepted);

        assertThat(roomStatus(waiting)).isEqualTo("CANCELED");
        assertRefunded(first, "NO_SHOPPER", null);
        assertRefunded(second, "NO_SHOPPER", null);
        assertThat(jdbc.queryForObject("SELECT body FROM notification WHERE order_id = ? AND type = 'AUTO_CANCELED'",
                String.class, second)).contains("쇼퍼가 없어", "전액 환불");
        // 제목이 없는 신호라 쇼퍼 앱은 새 주문 목록만 다시 불러온다. 잠든 폰을 깨우지 않게 보통 우선순위로 보낸다
        verify(fcmSender, timeout(2000)).sendSilent(eq("shopper-device"), argThat(data ->
                "ORDER_STATUS_CHANGED".equals(data.get("type"))
                        && String.valueOf(first).equals(data.get("orderId"))
                        && !data.containsKey("title")));
        assertThat(roomStatus(accepted)).isEqualTo("FULL");
        assertThat(jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, acceptedOrder))
                .isEqualTo("ASSIGNED");
    }

    @Test
    void 방_하나를_취소하지_못해도_그_방만_그대로_두고_나머지는_취소한다() {
        long broken = newRoom();
        long untouched = joined(MINA, broken, 3);
        long brokenOrder = joined(JUN, broken, 3);
        // 쇼퍼가 있는데 PLACED 인 주문은 취소할 수 없다. 실제로는 생기지 않는 값으로 실패를 만든다
        jdbc.update("UPDATE orders SET shopper_id = ? WHERE id = ?", SHOPPER, brokenOrder);
        long next = newRoom();
        long nextOrder = joined(MINA, next, 3);
        clock.set(LocalDateTime.of(2026, 12, 26, 0, 0));
        try {
            scheduler.cancelOverdueRooms();

            assertRefunded(nextOrder, "ROOM_NOT_FILLED", null);
            assertThat(roomStatus(broken)).isEqualTo("OPEN");
            assertThat(jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, untouched))
                    .isEqualTo("PLACED");
        } finally {
            jdbc.update("UPDATE orders SET shopper_id = NULL WHERE id = ?", brokenOrder);
        }
    }

    // ---- 확인 ----

    private static void assertError(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }

    /** 미나가 참여한 방이 모집이 끝난 방으로 보이는지. 방장·참여자·새로 온 사람의 모든 요청이 거절돼야 한다. */
    private void assertClosed(long roomId) {
        for (MvcTestResult result : List.of(quote(MINA, roomId, 1, ""), join(HOST, roomId, 1),
                changeQuantity(MINA, roomId, 1), leave(MINA, roomId), deleteRoom(HOST, roomId))) {
            assertError(result, HttpStatus.CONFLICT, "SPLIT_ROOM_CLOSED");
        }
    }

    /** 전액 환불되고 취소 이력이 한 번만 남았는지. changedBy 가 null 이면 시스템이 취소한 것이다. */
    private void assertRefunded(long orderId, String reason, Long changedBy) {
        Map<String, Object> order = jdbc.queryForMap("SELECT * FROM orders WHERE id = ?", orderId);
        assertThat(order).containsEntry("status", "CANCELED").containsEntry("cancel_reason", reason)
                .containsEntry("refund_amount", order.get("approved_amount")).containsEntry("final_amount", 0);
        assertThat(order.get("canceled_at")).isNotNull();
        assertThat(jdbc.queryForList("SELECT changed_by FROM order_status_history WHERE order_id = ?"
                + " AND status = 'CANCELED'", Long.class, orderId)).containsExactly(changedBy);
    }

    private static void assertOnlyOneSucceeds(List<MvcTestResult> results, String loserCode) {
        assertThat(results).filteredOn(r -> r.getResponse().getStatus() == 200).hasSize(1);
        assertThat(results).filteredOn(r -> r.getResponse().getStatus() != 200).singleElement()
                .satisfies(r -> assertError(r, HttpStatus.CONFLICT, loserCode));
    }

    private static ArgumentMatcher<Map<String, String>> isNewOrder(long orderId) {
        return data -> "새 주문이 들어왔어요".equals(data.get("title"))
                && String.valueOf(orderId).equals(data.get("orderId"))
                && data.get("body").contains("코스트코 대구점 · 상품 1개");
    }

    /** 이 주문으로 고객 알림함에 쌓인 "종류 제목", 오래된 것부터. */
    private List<String> notifications(long orderId) {
        return jdbc.queryForList("SELECT CONCAT(type, ' ', title) FROM notification WHERE order_id = ? ORDER BY id",
                String.class, orderId);
    }

    private String roomStatus(long roomId) {
        return jdbc.queryForObject("SELECT status FROM split_room WHERE id = ?", String.class, roomId);
    }

    private int collected(long roomId) {
        return jdbc.queryForObject("SELECT SUM(oi.quantity) FROM orders o JOIN order_item oi ON oi.order_id = o.id"
                + " WHERE o.split_room_id = ? AND o.status != 'CANCELED'", Integer.class, roomId);
    }

    // ---- 요청 ----

    /** 방을 잠가 두고 요청을 모두 보내, 전부 기다리게 한 뒤 한꺼번에 푼다. 겹치는지를 운에 맡기지 않는다. */
    @SafeVarargs
    private <T> List<T> atOnce(long roomId, Callable<T>... calls) throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(calls.length)) {
            List<Future<T>> futures = new ArrayList<>();
            tx.executeWithoutResult(status -> {
                jdbc.queryForObject("SELECT id FROM split_room WHERE id = ? FOR UPDATE", Long.class, roomId);
                for (Callable<T> call : calls) {
                    futures.add(pool.submit(call));
                }
                waitForLockWaiters(calls.length);
            });
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get());
            }
            return results;
        }
    }

    /** 방 잠금을 기다리는 연결이 count 개가 될 때까지, 길어도 3초만 기다린다. */
    private void waitForLockWaiters(int count) {
        long deadline = System.nanoTime() + 3_000_000_000L;
        while (System.nanoTime() < deadline && jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.processlist"
                + " WHERE id != CONNECTION_ID() AND info LIKE '%FROM split_room%FOR UPDATE%'", Integer.class) < count) {
            Thread.onSpinWait();
        }
    }

    private long newRoom(long... productIds) {
        MvcTestResult created = createRoom(HOST, "라면 나눠요", productIds.length == 0 ? new long[] {RAMEN} : productIds);
        assertThat(created).hasStatusOk();
        return idOf(created, "$.id");
    }

    private int roomCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM split_room", Integer.class);
    }

    /** 주문의 품목을 "상품 x수량" 으로, 저장한 순서대로. */
    private List<String> orderItems(long orderId) {
        return jdbc.queryForList("SELECT CONCAT(product_id, ' x', quantity) FROM order_item WHERE order_id = ? ORDER BY id",
                String.class, orderId);
    }

    private static long[] ids(List<Long> productIds) {
        return productIds.stream().mapToLong(Long::longValue).toArray();
    }

    /** 요청의 items 한 줄. */
    private static String item(long productId, int quantity) {
        return "{\"productId\":" + productId + ",\"quantity\":" + quantity + "}";
    }

    private long joinedWith(long userId, long roomId, String items) {
        MvcTestResult result = joinItems(userId, roomId, items);
        assertThat(result).hasStatusOk();
        return idOf(result, "$.orderId");
    }

    private long joined(long userId, long roomId, int quantity) {
        MvcTestResult result = join(userId, roomId, quantity);
        assertThat(result).hasStatusOk();
        return idOf(result, "$.orderId");
    }

    private static long idOf(MvcTestResult result, String path) {
        String body = new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        return JsonPath.<Number>read(body, path).longValue();
    }

    private MvcTestResult createRoom(long userId, String title, long... productIds) {
        return send(HttpMethod.POST, userId, "/api/split-rooms",
                "{\"title\":\"" + title + "\",\"storeId\":1,\"productIds\":" + Arrays.toString(productIds) + "}");
    }

    private MvcTestResult getRoom(long userId, long roomId) {
        return send(HttpMethod.GET, userId, "/api/split-rooms/" + roomId, null);
    }

    private MvcTestResult deleteRoom(long userId, long roomId) {
        return send(HttpMethod.DELETE, userId, "/api/split-rooms/" + roomId, null);
    }

    /** 라면 quantity 개의 금액. */
    private MvcTestResult quote(long userId, long roomId, int quantity, String destination) {
        return quoteItems(userId, roomId, item(RAMEN, quantity), destination);
    }

    private MvcTestResult quoteItems(long userId, long roomId, String items, String destination) {
        return send(HttpMethod.POST, userId, "/api/split-rooms/" + roomId + "/quote",
                "{\"items\":[" + items + "]" + destination + "}");
    }

    private MvcTestResult join(long userId, long roomId, int quantity) {
        return join(userId, roomId, item(RAMEN, quantity), NEAR);
    }

    private MvcTestResult join(long userId, long roomId, int quantity, String destination) {
        return join(userId, roomId, item(RAMEN, quantity), destination);
    }

    private MvcTestResult joinItems(long userId, long roomId, String items) {
        return join(userId, roomId, items, NEAR);
    }

    private MvcTestResult join(long userId, long roomId, String items, String destination) {
        return send(HttpMethod.POST, userId, "/api/split-rooms/" + roomId + "/orders",
                "{\"items\":[" + items + "]," + destination + ",\"requestNote\":\"벨 눌러 주세요\"}");
    }

    private MvcTestResult changeQuantity(long userId, long roomId, int quantity) {
        return changeItems(userId, roomId, item(RAMEN, quantity));
    }

    private MvcTestResult changeItems(long userId, long roomId, String items) {
        return send(HttpMethod.PATCH, userId, "/api/split-rooms/" + roomId + "/orders/me",
                "{\"items\":[" + items + "]}");
    }

    private MvcTestResult leave(long userId, long roomId) {
        return send(HttpMethod.DELETE, userId, "/api/split-rooms/" + roomId + "/orders/me", null);
    }

    private MvcTestResult send(HttpMethod method, long userId, String uri, String body) {
        MockMvcTester.MockMvcRequestBuilder request = mvc.method(method).uri(uri)
                .header("X-User-Id", userId).header("X-User-Role", "CUSTOMER");
        return body == null ? request.exchange()
                : request.contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }
}
