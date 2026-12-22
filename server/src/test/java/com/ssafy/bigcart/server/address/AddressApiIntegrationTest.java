package com.ssafy.bigcart.server.address;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jayway.jsonpath.JsonPath;
import com.ssafy.bigcart.server.MySqlTestcontainersConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.assertj.core.api.ObjectArrayAssert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 배송지 API 통합 테스트. 시드: 고객 2(민지)·101(가상 후기 작성자), 쇼퍼 3. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class AddressApiIntegrationTest {

    static final long MINJI = 2;
    static final long OTHER_CUSTOMER = 101;
    static final long SHOPPER = 3;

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

    @Test
    void 추가하면_앞뒤_공백을_지워_저장하고_저장한_배송지를_201로_돌려준다() {
        MvcTestResult result = as(MINJI, "CUSTOMER", post("""
                {"label": " 집 ", "zonecode": "41585", "roadAddress": " 대구 북구 가상로 1 ", "detail": " 101호 ",
                 "recipientName": "민지", "recipientPhone": "010-0000-0002"}"""));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().isLenientlyEqualTo("""
                {"label": "집", "zonecode": "41585", "roadAddress": "대구 북구 가상로 1", "detail": "101호",
                 "recipientName": "민지", "recipientPhone": "010-0000-0002", "isDefault": true}""");
        assertLabels(MINJI).containsExactly("집");
    }

    @Test
    void 선택_값이_없거나_비어_있으면_상세는_빈_문자열_받는_사람은_null이다() {
        assertThat(as(MINJI, "CUSTOMER", post("""
                {"label": "집", "zonecode": "41585", "roadAddress": "대구 북구 가상로 1", "recipientPhone": " "}""")))
                .hasStatus(HttpStatus.CREATED).bodyJson().isLenientlyEqualTo("""
                {"detail": "", "recipientName": null, "recipientPhone": null}""");
    }

    @Test
    void 첫_배송지만_기본이_되고_목록은_기본이_먼저_나머지는_추가한_순서다() {
        add(MINJI, "집");
        add(MINJI, "직장");
        long parents = add(MINJI, "본가");
        assertLabels(MINJI).containsExactly("집", "직장", "본가");
        assertDefault(MINJI, "집");

        setDefault(MINJI, parents);
        setDefault(MINJI, parents);

        assertLabels(MINJI).containsExactly("본가", "집", "직장");
        assertDefault(MINJI, "본가");
    }

    @Test
    void 열_개까지_저장되고_열한_번째는_409이며_하나_지우면_다시_추가된다() {
        long first = add(MINJI, "1");
        for (int i = 2; i <= 10; i++) {
            add(MINJI, String.valueOf(i));
        }

        assertThat(as(MINJI, "CUSTOMER", post(body("11"))))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("ADDRESS_LIMIT_EXCEEDED");
        assertThat(count(MINJI)).isEqualTo(10);

        add(OTHER_CUSTOMER, "다른 회원");
        delete(MINJI, first);
        add(MINJI, "11");
        assertThat(count(MINJI)).isEqualTo(10);
    }

    @Test
    void 동시에_추가해도_10개를_넘지_않고_기본은_하나다() throws Exception {
        int requests = 14;
        CountDownLatch start = new CountDownLatch(1);
        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(requests)) {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                String label = String.valueOf(i);
                futures.add(pool.submit(() -> {
                    start.await();
                    return as(MINJI, "CUSTOMER", post(body(label))).getResponse().getStatus();
                }));
            }
            start.countDown();
            for (Future<Integer> future : futures) {
                statuses.add(future.get());
            }
        }

        assertThat(statuses).filteredOn(s -> s == 201).hasSize(10);
        assertThat(statuses).filteredOn(s -> s == 409).hasSize(4);
        assertThat(count(MINJI)).isEqualTo(10);
        assertThat(defaultCount(MINJI)).isEqualTo(1);
    }

    @Test
    void 수정하면_보낸_값으로_바뀌고_기본_여부는_그대로이며_같은_값을_다시_보내도_200이다() {
        long home = add(MINJI, "집");
        add(MINJI, "직장");
        String changed = """
                {"label": "새 집", "zonecode": "41000", "roadAddress": "대구 동구 가상로 9", "detail": "202호"}""";

        for (int i = 0; i < 2; i++) {
            assertThat(as(MINJI, "CUSTOMER", put(home, changed))).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                    {"label": "새 집", "zonecode": "41000", "roadAddress": "대구 동구 가상로 9", "detail": "202호",
                     "recipientName": null, "recipientPhone": null, "isDefault": true}""");
        }
        assertLabels(MINJI).containsExactly("새 집", "직장");
    }

    @Test
    void 기본_배송지를_지우면_가장_먼저_추가한_것이_기본이_되고_마지막_하나도_지울_수_있다() {
        long home = add(MINJI, "집");
        long work = add(MINJI, "직장");
        long parents = add(MINJI, "본가");
        setDefault(MINJI, parents);

        delete(MINJI, parents);
        assertDefault(MINJI, "집");

        delete(MINJI, work);
        assertDefault(MINJI, "집");

        delete(MINJI, home);
        assertLabels(MINJI).isEmpty();
    }

    @Test
    void 남의_배송지나_없는_배송지를_수정_삭제_기본_지정하면_404이고_그대로_남는다() {
        long minjis = add(MINJI, "집");
        add(OTHER_CUSTOMER, "다른 집");

        for (long id : new long[] {minjis, 999999}) {
            assertCode(as(OTHER_CUSTOMER, "CUSTOMER", put(id, body("바꿈"))), HttpStatus.NOT_FOUND, "NOT_FOUND");
            assertCode(as(OTHER_CUSTOMER, "CUSTOMER", mvc.delete().uri("/api/addresses/" + id)), HttpStatus.NOT_FOUND, "NOT_FOUND");
            assertCode(as(OTHER_CUSTOMER, "CUSTOMER", mvc.put().uri("/api/addresses/" + id + "/default")), HttpStatus.NOT_FOUND, "NOT_FOUND");
        }

        assertLabels(MINJI).containsExactly("집");
        assertLabels(OTHER_CUSTOMER).containsExactly("다른 집");
        assertDefault(OTHER_CUSTOMER, "다른 집");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"label\": \" \", \"zonecode\": \"41585\", \"roadAddress\": \"대구\"}",
            "{\"label\": \"집\", \"zonecode\": \"4158\", \"roadAddress\": \"대구\"}",
            "{\"label\": \"집\", \"zonecode\": \"4158a\", \"roadAddress\": \"대구\"}",
            "{\"label\": \"집\", \"roadAddress\": \"대구\"}",
            "{\"label\": \"집\", \"zonecode\": \"41585\", \"roadAddress\": \"\"}",
            "{\"label\": \"가나다라마바사아자차카타파하가나다라마바사\", \"zonecode\": \"41585\", \"roadAddress\": \"대구\"}"
    })
    void 필수_값이_없거나_형식이_틀리면_400이고_저장되지_않는다(String body) {
        assertCode(as(MINJI, "CUSTOMER", post(body)), HttpStatus.BAD_REQUEST, "INVALID_INPUT");
        assertThat(count(MINJI)).isZero();
    }

    @Test
    void 가장_긴_주소도_저장되고_이어_붙이면_주문_주소_255자에_들어간다() {
        String road = "가".repeat(150);
        String detail = "나".repeat(100);
        assertThat(as(MINJI, "CUSTOMER", post(
                "{\"label\": \"집\", \"zonecode\": \"41585\", \"roadAddress\": \"" + road + "\", \"detail\": \"" + detail + "\"}")))
                .hasStatus(HttpStatus.CREATED);
        assertThat((road + " " + detail).length()).isLessThanOrEqualTo(255);
    }

    @Test
    void 로그인하지_않으면_401이고_쇼퍼는_403이다() {
        assertCode(mvc.get().uri("/api/addresses").exchange(), HttpStatus.UNAUTHORIZED, "UNAUTHORIZED");
        assertCode(post(body("집")).exchange(), HttpStatus.UNAUTHORIZED, "UNAUTHORIZED");

        assertCode(as(SHOPPER, "SHOPPER", mvc.get().uri("/api/addresses")), HttpStatus.FORBIDDEN, "FORBIDDEN");
        assertCode(as(SHOPPER, "SHOPPER", post(body("집"))), HttpStatus.FORBIDDEN, "FORBIDDEN");
        assertCode(as(SHOPPER, "SHOPPER", put(1, body("집"))), HttpStatus.FORBIDDEN, "FORBIDDEN");
        assertCode(as(SHOPPER, "SHOPPER", mvc.delete().uri("/api/addresses/1")), HttpStatus.FORBIDDEN, "FORBIDDEN");
        assertCode(as(SHOPPER, "SHOPPER", mvc.put().uri("/api/addresses/1/default")), HttpStatus.FORBIDDEN, "FORBIDDEN");
        assertThat(count(SHOPPER)).isZero();
    }

    @Test
    void DB도_한_회원의_기본_배송지_두_개를_막는다() {
        add(MINJI, "집");
        add(MINJI, "직장");
        assertThatThrownBy(() -> jdbc.update("UPDATE user_address SET is_default = TRUE WHERE user_id = ?", MINJI))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---- 도우미 ----

    private long add(long userId, String label) {
        MvcTestResult result = as(userId, "CUSTOMER", post(body(label)));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        try {
            return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private void delete(long userId, long id) {
        assertThat(as(userId, "CUSTOMER", mvc.delete().uri("/api/addresses/" + id))).hasStatus(HttpStatus.NO_CONTENT);
    }

    private void setDefault(long userId, long id) {
        assertThat(as(userId, "CUSTOMER", mvc.put().uri("/api/addresses/" + id + "/default")))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    private static String body(String label) {
        return "{\"label\": \"" + label + "\", \"zonecode\": \"41585\", \"roadAddress\": \"대구 북구 가상로 1\"}";
    }

    private MockMvcTester.MockMvcRequestBuilder post(String body) {
        return mvc.post().uri("/api/addresses").contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private MockMvcTester.MockMvcRequestBuilder put(long id, String body) {
        return mvc.put().uri("/api/addresses/" + id).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private ObjectArrayAssert<Object> assertLabels(long userId) {
        return assertThat(as(userId, "CUSTOMER", mvc.get().uri("/api/addresses")))
                .hasStatusOk().bodyJson().extractingPath("$[*].label").asArray();
    }

    private void assertDefault(long userId, String label) {
        assertThat(as(userId, "CUSTOMER", mvc.get().uri("/api/addresses")))
                .hasStatusOk().bodyJson().extractingPath("$[?(@.isDefault == true)].label").asArray().containsExactly(label);
    }

    private static void assertCode(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }

    private int count(long userId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM user_address WHERE user_id = ?", Integer.class, userId);
    }

    private int defaultCount(long userId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM user_address WHERE user_id = ? AND is_default", Integer.class, userId);
    }

    private MvcTestResult as(long userId, String role, MockMvcTester.MockMvcRequestBuilder request) {
        return request.header("X-User-Id", userId).header("X-User-Role", role).exchange();
    }
}
