package com.bigcart.server.splitroom;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestClock;
import com.bigcart.server.TestClockConfig;
import com.bigcart.server.TestImages;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 고객 API 로 방을 채우고 쇼퍼 API 로 배달하는 흐름. 고객 쪽과 쇼퍼 쪽 테스트가 각자 DB 에 직접 넣어 확인하는
 * 이음매를 API 만으로 잇는다. 상품 134 = 참치캔 10개 23,990원(개당 2,400원), 쇼퍼 3 = 승인된 쇼퍼.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({MySqlTestcontainersConfig.class, TestClockConfig.class})
class SplitRoomFlowIntegrationTest {

    static final long HOST = 101;
    static final long MEMBER = 102;
    static final long SHOPPER = 3;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        Path uploads = Files.createTempDirectory("split-room-flow");
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
        registry.add("bigcart.upload-dir", uploads::toString);
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TestClock clock;

    @BeforeEach
    void 화요일_오전으로_맞춘다() {
        clock.set(LocalDateTime.of(2026, 12, 22, 10, 0));
    }

    @Test
    void 방을_만들어_채우면_쇼퍼가_한_번에_맡아_집집마다_배달한다() throws Exception {
        long roomId = createRoom();
        long hostOrder = join(HOST, roomId, 4);
        assertThat(availableOrderIds()).doesNotContain((int) hostOrder);

        long memberOrder = join(MEMBER, roomId, 6);
        assertThat(availableOrderIds()).contains((int) hostOrder).doesNotContain((int) memberOrder);

        assertThat(shopper("/" + memberOrder + "/accept", null)).hasStatusOk();
        assertThat(shopper("/" + memberOrder + "/arrive", "{\"latitude\":35.9063700,\"longitude\":128.6180920}")).hasStatusOk();
        long itemId = shopItemId(memberOrder);
        assertThat(shopper("/" + memberOrder + "/items/" + itemId + "/pick", null)).hasStatusOk();
        assertThat(shopper("/" + memberOrder + "/pay", null)).hasStatusOk();
        assertThat(statusOf(HOST, hostOrder)).isEqualTo("PAID");

        assertThat(shopper("/" + memberOrder + "/depart", null)).hasStatusOk();
        assertThat(statusOf(HOST, hostOrder)).isEqualTo("DELIVERING");
        doorDelivered(memberOrder);
        assertThat(statusOf(MEMBER, memberOrder)).isEqualTo("COMPLETED");
        assertThat(statusOf(HOST, hostOrder)).isEqualTo("DELIVERING");
        doorDelivered(hostOrder);
        assertThat(statusOf(HOST, hostOrder)).isEqualTo("COMPLETED");
    }

    @Test
    void 쇼퍼가_맡은_방은_배송일_낮_12시가_지나도_자동_취소되지_않고_품절이면_고객_주문이_전액_환불된다() throws Exception {
        long roomId = createRoom();
        long hostOrder = join(HOST, roomId, 4);
        long memberOrder = join(MEMBER, roomId, 6);
        assertThat(shopper("/" + hostOrder + "/accept", null)).hasStatusOk();

        clock.set(LocalDateTime.of(2026, 12, 26, 12, 1));
        assertThat(shopper("/" + hostOrder + "/arrive", "{\"latitude\":35.9063700,\"longitude\":128.6180920}")).hasStatusOk();
        long itemId = shopItemId(hostOrder);
        assertThat(shopper("/" + hostOrder + "/items/" + itemId + "/sold-out", null)).hasStatusOk();

        // 6개: 상품 14,400 + 수수료 1,500 + 배송비 3,500
        assertThat(customerGet(MEMBER, "/api/orders/" + memberOrder)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("CANCELED");
            json.assertThat().extractingPath("$.refundAmount").isEqualTo(19400);
            json.assertThat().extractingPath("$.totalAmount").isEqualTo(0);
            json.assertThat().extractingPath("$.splitRoom.status").isEqualTo("CANCELED");
        });
    }

    /** 쇼퍼 앱처럼 주문 상세에서 장 볼 품목의 id 를 읽는다. */
    private long shopItemId(long orderId) throws Exception {
        MvcTestResult detail = mvc.get().uri("/api/shopper/orders/" + orderId)
                .header("X-User-Id", SHOPPER).header("X-User-Role", "SHOPPER").exchange();
        return ((Number) JsonPath.read(detail.getResponse().getContentAsString(), "$.items[0].orderItemId")).longValue();
    }

    private long createRoom() throws Exception {
        MvcTestResult created = customerPost(HOST, "/api/split-rooms",
                "{\"title\":\"참치 나눠요\",\"storeId\":1,\"productIds\":[134]}");
        assertThat(created).hasStatusOk();
        return ((Number) JsonPath.read(created.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private long join(long userId, long roomId, int quantity) throws Exception {
        MvcTestResult joined = customerPost(userId, "/api/split-rooms/" + roomId + "/orders",
                "{\"items\":[{\"productId\":134,\"quantity\":" + quantity + "}],\"address\":\"대구광역시 북구 복현로 100\","
                        + "\"latitude\":35.8945,\"longitude\":128.6205}");
        assertThat(joined).hasStatusOk();
        return Long.parseLong(joined.getResponse().getContentAsString().replaceAll("\\D+", ""));
    }

    private List<Integer> availableOrderIds() throws Exception {
        MvcTestResult result = mvc.get().uri("/api/shopper/orders/available")
                .header("X-User-Id", SHOPPER).header("X-User-Role", "SHOPPER").exchange();
        assertThat(result).hasStatusOk();
        return JsonPath.read(result.getResponse().getContentAsString(), "$[*].id");
    }

    private void doorDelivered(long orderId) {
        assertThat(mvc.post().uri("/api/shopper/orders/" + orderId + "/door-delivered").multipart()
                .file(new MockMultipartFile("photo", "door.jpg", "image/jpeg", TestImages.jpeg()))
                .header("X-User-Id", SHOPPER).header("X-User-Role", "SHOPPER")).hasStatus(HttpStatus.OK);
    }

    private String statusOf(long userId, long orderId) throws Exception {
        MvcTestResult result = customerGet(userId, "/api/orders/" + orderId);
        assertThat(result).hasStatusOk();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.status");
    }

    private MvcTestResult shopper(String path, String body) {
        var request = mvc.post().uri("/api/shopper/orders" + path)
                .header("X-User-Id", SHOPPER).header("X-User-Role", "SHOPPER");
        return body == null ? request.exchange()
                : request.contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private MvcTestResult customerPost(long userId, String uri, String body) {
        return mvc.post().uri(uri).header("X-User-Id", userId).header("X-User-Role", "CUSTOMER")
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private MvcTestResult customerGet(long userId, String uri) {
        return mvc.get().uri(uri).header("X-User-Id", userId).header("X-User-Role", "CUSTOMER").exchange();
    }
}
