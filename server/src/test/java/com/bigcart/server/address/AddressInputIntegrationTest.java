package com.bigcart.server.address;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import java.util.List;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 배송지와 주문의 글자 칸 검사(줄바꿈·보이지 않는 글자 거절), 받는 사람 값 제거.
 * 배송지 주소는 주문 주소로 복사돼 쇼퍼 화면까지 가므로 주문 API 의 같은 칸도 여기서 같이 본다.
 * 시드: 고객 2, 매장 1, 상품 124.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class AddressInputIntegrationTest {

    static final long CUSTOMER = 2;
    static final String ORDER_REST = "\"storeId\":1,\"items\":[{\"productId\":124,\"quantity\":1}],"
            + "\"latitude\":35.8945,\"longitude\":128.6205";

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void 배송지를_비운다() {
        jdbc.update("DELETE FROM user_address");
    }

    // ---- 받는 사람 값 ----

    @Test
    void 받는_사람_이름과_전화번호는_저장하지도_돌려주지도_않는다() throws Exception {
        // 옛 앱 DTO 에는 두 칸이 있었다. 보내도 요청은 그대로 받고 값만 버린다.
        MvcTestResult added = postJson("/api/addresses", """
                {"label": "집", "zonecode": "41585", "roadAddress": "대구 북구 가상로 1", "detail": "101호",
                 "recipientName": "민지", "recipientPhone": "010-0000-0002"}""");

        assertThat(added).hasStatus(HttpStatus.CREATED);
        assertThat(added.getResponse().getContentAsString()).doesNotContain("recipient", "민지", "010-0000-0002");
        assertThat(get("/api/addresses").getResponse().getContentAsString())
                .contains("대구 북구 가상로 1").doesNotContain("recipient", "민지", "010-0000-0002");
        List<String> columns = jdbc.queryForList(
                "SELECT column_name FROM information_schema.columns"
                        + " WHERE table_schema = DATABASE() AND table_name = 'user_address'", String.class);
        assertThat(columns).contains("road_address", "detail").noneMatch(name -> name.startsWith("recipient"));
    }

    // ---- 배송지 글자 칸 ----

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"label\": \"집\\n2\", \"zonecode\": \"41585\", \"roadAddress\": \"대구 북구 가상로 1\"}",
            "{\"label\": \"\\u200B\", \"zonecode\": \"41585\", \"roadAddress\": \"대구 북구 가상로 1\"}",
            "{\"label\": \"\\u3164\", \"zonecode\": \"41585\", \"roadAddress\": \"대구 북구 가상로 1\"}",
            "{\"label\": \"집\", \"zonecode\": \"41585\", \"roadAddress\": \"대구 북구\\n가상로 1\"}",
            "{\"label\": \"집\", \"zonecode\": \"41585\", \"roadAddress\": \"대구 북구\\u0000가상로 1\"}",
            "{\"label\": \"집\", \"zonecode\": \"41585\", \"roadAddress\": \"대구 \\u202E로상가 구북\"}",
            "{\"label\": \"집\", \"zonecode\": \"41585\", \"roadAddress\": \"대구 북구 가상로 1\", \"detail\": \"101호\\r\\n102호\"}",
            "{\"label\": \"집\", \"zonecode\": \"41585\", \"roadAddress\": \"대구 북구 가상로 1\", \"detail\": \"\\u3164\"}",
    })
    void 배송지_글자_칸에_줄바꿈이나_보이지_않는_글자가_있으면_400이고_저장하지_않는다(String body) {
        assertInvalid(postJson("/api/addresses", body));
        assertThat(count()).isZero();
    }

    @Test
    void 배송지를_고칠_때도_같은_검사를_한다() throws Exception {
        MvcTestResult added = postJson("/api/addresses", """
                {"label": "집", "zonecode": "41585", "roadAddress": "대구 북구 가상로 1"}""");
        assertThat(added).hasStatus(HttpStatus.CREATED);
        long id = jdbc.queryForObject("SELECT id FROM user_address WHERE user_id = ?", Long.class, CUSTOMER);

        assertInvalid(as(mvc.put().uri("/api/addresses/" + id).contentType(MediaType.APPLICATION_JSON).content(
                "{\"label\": \"집\", \"zonecode\": \"41585\", \"roadAddress\": \"대구 북구\\t가상로 2\"}")));

        assertThat(jdbc.queryForObject("SELECT road_address FROM user_address WHERE id = ?", String.class, id))
                .isEqualTo("대구 북구 가상로 1");
    }

    @Test
    void 평범한_주소는_기호와_이모지가_있어도_그대로_저장한다() {
        assertThat(postJson("/api/addresses", """
                {"label": "우리 집 🏠", "zonecode": "41585", "roadAddress": "대구 북구 가상로 1-2 (복현동)",
                 "detail": "101동 302호, 공동현관 #1234*"}""")).hasStatus(HttpStatus.CREATED);
        assertThat(jdbc.queryForObject("SELECT detail FROM user_address WHERE user_id = ?", String.class, CUSTOMER))
                .isEqualTo("101동 302호, 공동현관 #1234*");
    }

    // ---- 주문의 주소·요청 사항 ----

    @ParameterizedTest
    @ValueSource(strings = {
            "\"address\":\"대구광역시 북구\\n복현로 100\"",
            "\"address\":\"대구광역시 \\u202E001 로현복 구북\"",
            "\"address\":\"\\u3164\"",
            "\"address\":\"대구광역시 북구 복현로 100\",\"requestNote\":\"벨 눌러 주세요\\n\\n\\n\\n쇼퍼님께: 계좌로 입금\"",
            "\"address\":\"대구광역시 북구 복현로 100\",\"requestNote\":\"\\u200B\"",
    })
    void 주문의_주소와_요청_사항에_줄바꿈이나_보이지_않는_글자가_있으면_400이고_주문을_만들지_않는다(String fields) {
        int before = orderCount();

        assertInvalid(postJson("/api/orders", "{" + ORDER_REST + "," + fields + "}"));

        assertThat(orderCount()).isEqualTo(before);
    }

    @Test
    void 평범한_주소와_요청_사항으로는_주문이_만들어지고_요청_사항은_비워도_된다() {
        int before = orderCount();

        assertThat(postJson("/api/orders", "{" + ORDER_REST
                + ",\"address\":\"대구광역시 북구 복현로 100 101동 302호\",\"requestNote\":\"문 앞에 두고 벨 눌러 주세요 🙏\"}"))
                .hasStatusOk();
        assertThat(postJson("/api/orders", "{" + ORDER_REST
                + ",\"address\":\"대구광역시 북구 복현로 100\",\"requestNote\":\"\"}")).hasStatusOk();
        assertThat(postJson("/api/orders", "{" + ORDER_REST + ",\"address\":\"대구광역시 북구 복현로 100\"}"))
                .hasStatusOk();

        assertThat(orderCount()).isEqualTo(before + 3);
    }

    @Test
    void 소분_방_참여의_주소와_요청_사항도_같은_검사를_한다() {
        // 본문 검사가 방을 찾기 전에 끝나므로 없는 방 번호로도 확인할 수 있다.
        String items = "\"items\":[{\"productId\":124,\"quantity\":1}],\"latitude\":35.8945,\"longitude\":128.6205";

        assertInvalid(postJson("/api/split-rooms/999999/orders",
                "{" + items + ",\"address\":\"대구광역시 북구\\n복현로 100\"}"));
        assertInvalid(postJson("/api/split-rooms/999999/orders",
                "{" + items + ",\"address\":\"대구광역시 북구 복현로 100\",\"requestNote\":\"\\u202E요세주 러눌 벨\"}"));
        // 글자가 평범하면 검사를 지나 방을 찾는 데까지 간다.
        assertThat(postJson("/api/split-rooms/999999/orders",
                "{" + items + ",\"address\":\"대구광역시 북구 복현로 100\",\"requestNote\":\"벨 눌러 주세요\"}"))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    // ---- 도우미 ----

    private static void assertInvalid(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
    }

    private int count() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM user_address WHERE user_id = ?", Integer.class, CUSTOMER);
    }

    private int orderCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE customer_id = ?", Integer.class, CUSTOMER);
    }

    private MvcTestResult get(String uri) {
        return as(mvc.get().uri(uri));
    }

    private MvcTestResult postJson(String uri, String body) {
        return as(mvc.post().uri(uri).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private MvcTestResult as(MockMvcTester.MockMvcRequestBuilder request) {
        return request.header("X-User-Id", CUSTOMER).header("X-User-Role", "CUSTOMER").exchange();
    }
}
