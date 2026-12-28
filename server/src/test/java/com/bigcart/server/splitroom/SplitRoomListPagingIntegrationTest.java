package com.bigcart.server.splitroom;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestClock;
import com.bigcart.server.TestClockConfig;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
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

/**
 * 소분 방 목록을 나눠 읽기 (실제 MySQL). 내 방(방장이거나 참여한 방)은 첫 응답에 모두 오고,
 * 그 밖의 방은 size 건씩 afterStatus·afterId 로 이어 읽는다.
 *
 * 시계를 2099-06-02(화) 10시에 두고 방의 마감·배송일을 2099-06-06(토)로 넣는다. 다른 테스트가 남긴 방은
 * 모두 마감·배송일이 지난 방이 되어 목록에 나오지 않는다. 테스트마다 앞 테스트의 방은 닫는다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({MySqlTestcontainersConfig.class, TestClockConfig.class})
class SplitRoomListPagingIntegrationTest {

    /** 다른 방의 방장. 시드 고객. */
    static final long HOST = 101;
    static final long RAMEN = 124;
    static final String DELIVERY_DATE = "2099-06-06";
    static final String CLOSES_AT = "2099-06-06 00:00:00";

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

    /** 목록을 읽는 고객. 테스트마다 새로 만든다. */
    long me;
    final List<Long> created = new ArrayList<>();

    @BeforeEach
    void setUp() {
        clock.set(LocalDateTime.of(2099, 6, 2, 10, 0));
        me = insertCustomer();
    }

    /** 만든 방을 닫아 다음 테스트의 목록에 나오지 않게 하고, 시계를 다른 테스트가 쓰는 날로 되돌린다. */
    @AfterEach
    void tearDown() {
        for (long roomId : created) {
            jdbc.update("UPDATE split_room SET status = 'CANCELED' WHERE id = ?", roomId);
        }
        clock.set(LocalDateTime.of(2026, 12, 22, 10, 0));
    }

    @Test
    void 작은_size로_나눠_읽어_이으면_전체와_같고_모집_중인_방이_먼저_각각_최신순이다() {
        // 방 번호 순서와 목록 순서가 다르게 상태를 섞는다.
        long open1 = insertRoom(HOST, "OPEN");
        long full1 = insertRoom(HOST, "FULL");
        long open2 = insertRoom(HOST, "OPEN");
        long open3 = insertRoom(HOST, "OPEN");
        long full2 = insertRoom(HOST, "FULL");
        long open4 = insertRoom(HOST, "OPEN");
        long full3 = insertRoom(HOST, "FULL");
        List<Long> expected = List.of(open4, open3, open2, open1, full3, full2, full1);

        assertThat(ids(list(""))).isEqualTo(expected);
        // 최대(100)보다 큰 size 는 100 으로 본다
        assertThat(ids(list("?size=1000"))).isEqualTo(expected);

        List<Long> paged = new ArrayList<>();
        MvcTestResult page = list("?size=3");
        while (!ids(page).isEmpty()) {
            assertThat(ids(page)).hasSizeLessThanOrEqualTo(3);
            paged.addAll(ids(page));
            assertThat(paged).as("자리가 나아가지 않아 같은 방을 되풀이해 준다").hasSizeLessThan(100);
            page = list("?size=3&" + after(page));
        }
        assertThat(paged).isEqualTo(expected);
        // 마지막 방 뒤에는 아무것도 없다
        assertThat(ids(list("?afterStatus=FULL&afterId=" + full1))).isEmpty();
    }

    @Test
    void 내_방은_개수와_상관없이_첫_응답에_모두_있고_다음_묶음에는_다시_나오지_않는다() {
        // 내 방 셋이 가장 오래됐다. 최신순으로 한 묶음만 받으면 목록 밖으로 밀린다.
        long hosted = insertRoom(me, "OPEN");
        long hostedFull = insertRoom(me, "FULL");
        long joinedRoom = insertRoom(HOST, "OPEN");
        long myOrder = insertOrder(me, joinedRoom, "PLACED");
        // 내 주문이 취소된 방은 내 방이 아니다
        long left = insertRoom(HOST, "OPEN");
        insertOrder(me, left, "CANCELED");
        List<Long> others = new ArrayList<>(List.of(left));
        for (int i = 0; i < 5; i++) {
            others.add(insertRoom(HOST, i == 2 ? "FULL" : "OPEN"));
        }
        long otherFull = others.get(3);
        // 내 방이 아닌 방의 순서: 모집 중인 방 최신순, 다 찬 방
        List<Long> otherOrder = List.of(others.get(5), others.get(4), others.get(2), others.get(1), left, otherFull);

        MvcTestResult first = list("?size=2");
        // 내 방 셋 + 그 밖의 방 2건을 목록 순서로 섞어서 준다
        assertThat(ids(first)).containsExactly(otherOrder.get(0), otherOrder.get(1), joinedRoom, hosted, hostedFull);
        assertThat(first).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[?(@.id == " + hosted + ")].isHost").asArray().containsExactly(true);
            json.assertThat().extractingPath("$[?(@.id == " + joinedRoom + ")].myOrderId").asArray()
                    .containsExactly((int) myOrder);
            json.assertThat().extractingPath("$[?(@.id == " + joinedRoom + ")].isHost").asArray().containsExactly(false);
        });

        // 이어 읽는 자리는 내 방을 뺀 마지막 방이다
        List<Long> paged = new ArrayList<>(otherOrder.subList(0, 2));
        MvcTestResult page = list("?size=2&afterStatus=OPEN&afterId=" + otherOrder.get(1));
        while (!ids(page).isEmpty()) {
            assertThat(ids(page)).doesNotContain(hosted, hostedFull, joinedRoom);
            paged.addAll(ids(page));
            assertThat(paged).as("자리가 나아가지 않아 같은 방을 되풀이해 준다").hasSizeLessThan(100);
            page = list("?size=2&" + after(page));
        }
        assertThat(paged).isEqualTo(otherOrder);
        assertThat(first).bodyJson().extractingPath("$[?(@.id == " + left + ")]").asArray().isEmpty();
    }

    @Test
    void size를_안_주면_내_방이_아닌_방은_50건까지만_주고_내_방은_그와_상관없이_나온다() {
        long mine = insertRoom(me, "FULL");
        long oldest = insertRoom(HOST, "OPEN");
        for (int i = 0; i < 50; i++) {
            insertRoom(HOST, "OPEN");
        }

        MvcTestResult first = list("");
        assertThat(ids(first)).hasSize(51).doesNotContain(oldest);
        // 다 찬 내 방은 모집 중인 방 50건 뒤에 온다
        assertThat(ids(first).getLast()).isEqualTo(mine);
        List<Long> firstOthers = ids(first).subList(0, 50);
        assertThat(ids(list("?afterStatus=OPEN&afterId=" + firstOthers.getLast()))).containsExactly(oldest);
    }

    @Test
    void 읽는_사이에_방이_다_차도_남은_모집_중인_방을_건너뛰지_않는다() {
        long full = insertRoom(HOST, "FULL");
        long open1 = insertRoom(HOST, "OPEN");
        long open2 = insertRoom(HOST, "OPEN");
        long open3 = insertRoom(HOST, "OPEN");
        long open4 = insertRoom(HOST, "OPEN");

        MvcTestResult first = list("?size=2");
        assertThat(ids(first)).containsExactly(open4, open3);
        // 첫 묶음의 마지막 방이 다 찼다. 자리는 받았을 때의 상태(OPEN)로 보낸다.
        jdbc.update("UPDATE split_room SET status = 'FULL' WHERE id = ?", open3);

        List<Long> rest = new ArrayList<>();
        MvcTestResult page = list("?size=2&" + after(first));
        assertThat(ids(page)).containsExactly(open2, open1);
        while (!ids(page).isEmpty()) {
            rest.addAll(ids(page));
            assertThat(rest).as("자리가 나아가지 않아 같은 방을 되풀이해 준다").hasSizeLessThan(100);
            page = list("?size=2&" + after(page));
        }
        // 다 찬 방은 다 찬 방 자리에서 한 번 더 나온다(앱이 방 번호로 겹친 것을 뺀다). 빠지는 방은 없다.
        assertThat(rest).containsExactly(open2, open1, open3, full);
    }

    @Test
    void 닫혔거나_모집_마감_배송일이_지난_방은_내_방이어도_빠진다() {
        long today = insertRoom(me, "FULL", "2099-06-02", "2099-06-02 00:00:00");
        long open = insertRoom(HOST, "OPEN");
        insertRoom(me, "CANCELED");
        insertRoom(HOST, "CANCELED");
        // 모집 마감이 지난 방, 배송일이 지난 다 찬 방
        insertRoom(me, "OPEN", "2099-06-02", "2099-06-02 00:00:00");
        insertRoom(HOST, "OPEN", "2099-06-02", "2099-06-02 00:00:00");
        insertRoom(me, "FULL", "2099-06-01", "2099-06-01 00:00:00");
        insertRoom(HOST, "FULL", "2099-06-01", "2099-06-01 00:00:00");

        // 배송일이 오늘인 다 찬 방까지는 보인다
        assertThat(ids(list(""))).containsExactly(open, today);
        assertThat(ids(list("?afterStatus=OPEN&afterId=" + open))).isEmpty();
    }

    @Test
    void size가_0이면_400이고_afterStatus와_afterId는_OPEN이나_FULL로_함께_보내야_한다() {
        for (String query : List.of("?size=0", "?size=-1", "?afterId=10", "?afterStatus=OPEN",
                "?afterStatus=CANCELED&afterId=10", "?afterStatus=DONE&afterId=10", "?size=abc")) {
            assertThat(list(query)).as(query)
                    .hasStatus(HttpStatus.BAD_REQUEST)
                    .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
        }
        // 없는 방 번호여도 자리로만 쓴다
        long open = insertRoom(HOST, "OPEN");
        assertThat(ids(list("?afterStatus=OPEN&afterId=999999999"))).containsExactly(open);
        assertThat(ids(list("?afterStatus=OPEN&afterId=1"))).isEmpty();
    }

    /** 다음 묶음을 읽을 자리: 이 응답에서 내 방을 뺀 마지막 방의 상태와 번호. */
    private static String after(MvcTestResult page) {
        List<Map<String, Object>> others = JsonPath.read(body(page), "$[?(@.isHost == false && @.myOrderId == null)]");
        Map<String, Object> last = others.getLast();
        return "afterStatus=" + last.get("status") + "&afterId=" + last.get("id");
    }

    private static List<Long> ids(MvcTestResult page) {
        assertThat(page).hasStatusOk();
        List<Number> ids = JsonPath.read(body(page), "$[*].id");
        return ids.stream().map(Number::longValue).toList();
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    private MvcTestResult list(String query) {
        return mvc.get().uri("/api/split-rooms" + query)
                .header("X-User-Id", me).header("X-User-Role", "CUSTOMER").exchange();
    }

    private long insertRoom(long hostId, String status) {
        return insertRoom(hostId, status, DELIVERY_DATE, CLOSES_AT);
    }

    /** 신라면을 나누는 방. */
    private long insertRoom(long hostId, String status, String deliveryDate, String closesAt) {
        long roomId = insert("split_room", Map.of("store_id", 1, "host_id", hostId, "title", "나눠 읽기 테스트 방",
                "status", status, "delivery_date", deliveryDate, "closes_at", closesAt));
        jdbc.update("INSERT INTO split_room_product (split_room_id, product_id, bundle_price, bundle_count, unit_price) "
                + "SELECT ?, id, price, share_unit_count, CEIL(price / share_unit_count / 100) * 100 "
                + "FROM product WHERE id = ?", roomId, RAMEN);
        created.add(roomId);
        return roomId;
    }

    /** 방에 낸 소분 주문 한 건(신라면 1개). */
    private long insertOrder(long customerId, long roomId, String status) {
        Map<String, Object> order = new HashMap<>();
        order.put("customer_id", customerId);
        order.put("store_id", 1);
        order.put("split_room_id", roomId);
        order.put("status", status);
        order.put("address", "대구광역시 북구 복현로 100 (가상 주소)");
        order.put("address_lat", new BigDecimal("35.8945000"));
        order.put("address_lng", new BigDecimal("128.6205000"));
        order.put("delivery_date", DELIVERY_DATE);
        order.put("fee_rate", new BigDecimal("0.100"));
        order.put("item_amount", 900);
        order.put("fee", 100);
        order.put("delivery_fee", 3500);
        order.put("approved_amount", 4500);
        long orderId = insert("orders", order);
        jdbc.update("INSERT INTO order_item (order_id, product_id, product_name, quantity, unit_price) "
                + "SELECT ?, id, name, 1, 900 FROM product WHERE id = ?", orderId, RAMEN);
        return orderId;
    }

    private long insertCustomer() {
        return insert("users", Map.of("email", "rooms-" + System.nanoTime() + "@bigcart.test",
                "password_hash", "x", "name", "김목록", "phone", "010-0000-9999", "role", "CUSTOMER"));
    }

    private long insert(String table, Map<String, Object> row) {
        return new SimpleJdbcInsert(jdbc).withTableName(table)
                .usingColumns(row.keySet().toArray(String[]::new))
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(row).longValue();
    }
}
