package com.bigcart.server.product.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class ProductApiIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void 상위_탭으로_조회하면_묶인_하위_카테고리_상품이_모두_나온다() {
        int expected = jdbc.queryForObject(
                "SELECT COUNT(*) FROM product WHERE category IN ('채소', '과일')", Integer.class);

        assertThat(mvc.get().uri("/api/products?storeId=1&category=채소·과일&size=100"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.totalElements").isEqualTo(expected);
                    json.assertThat().extractingPath("$.content.length()").isEqualTo(expected);
                    json.assertThat().extractingPath("$.content[*].category").asArray()
                            .allMatch(c -> List.of("채소", "과일").contains(c));
                    json.assertThat().extractingPath("$.last").isEqualTo(true);
                });
    }

    @Test
    void 상품_목록은_누적_주문_수가_많은_순이다() {
        // 홈 "지금 많이 담는 상품"이 첫 페이지를 그대로 쓴다
        int top = jdbc.queryForObject(
                "SELECT MAX(total_order_count) FROM product WHERE category <> '푸드코트'", Integer.class);
        assertThat(top).as("시드 주문으로 누적 주문 수가 있는 상품이 있어야 한다").isPositive();

        assertThat(mvc.get().uri("/api/products?storeId=1&page=0&size=10"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.content[0].orderCount").isEqualTo(top);
                    json.assertThat().extractingPath("$.content[*].category").asArray().doesNotContain("푸드코트");
                });
    }

    @Test
    void 상품_상세는_가린_작성자_이름의_후기와_빈_AI_요약을_준다() {
        // 상품 2(아몬드)는 시드 후기가 있다
        assertThat(mvc.get().uri("/api/products/2"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.id").isEqualTo(2);
                    json.assertThat().extractingPath("$.unitPriceLabel").isEqualTo("100g당 1,617원");
                    json.assertThat().extractingPath("$.reviewSummary").isNull();
                    json.assertThat().extractingPath("$.reviews").asArray().isNotEmpty();
                    json.assertThat().extractingPath("$.reviews[0].authorNickname").asString().contains("○");
                });
    }

    @Test
    void 상품_상세는_코스트코_설명과_고시_항목을_표시_순서대로_준다() {
        // 상품 2(아몬드)는 06_seed_product_detail.sql 에 설명과 고시가 둘 다 있다
        List<String> names = jdbc.queryForList(
                "SELECT name FROM product_notice WHERE product_id = 2 ORDER BY seq", String.class);
        List<String> values = jdbc.queryForList(
                "SELECT value FROM product_notice WHERE product_id = 2 ORDER BY seq", String.class);
        assertThat(names).as("시드에 상품 2의 고시 항목이 있어야 한다").isNotEmpty();

        assertThat(mvc.get().uri("/api/products/2"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.description").asString()
                            .contains("로스팅 하지 않은 생아몬드")
                            .doesNotContain("<");
                    json.assertThat().extractingPath("$.notices[*].name").isEqualTo(names);
                    json.assertThat().extractingPath("$.notices[*].value").isEqualTo(values);
                });
    }

    @Test
    void 상세_정보가_없는_매장_전용_상품은_설명이_null이고_고시가_빈_목록이다() {
        // 상품 378(자연을 품은 계란 60구)은 온라인몰에 없는 매장 전용 상품이라 받아 온 상세가 없다
        assertThat(mvc.get().uri("/api/products/378"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.description").isNull();
                    json.assertThat().extractingPath("$.notices").asArray().isEmpty();
                });
    }

    // ---- 검색어 ----

    @Test
    void 평범한_검색은_이름이나_태그에_그_글자가_있는_상품을_준다() {
        int expected = containing("우유");
        assertThat(expected).as("시드에 우유 상품이 있어야 한다").isPositive();

        assertThat(search("우유")).hasStatusOk()
                .bodyJson().extractingPath("$.totalElements").isEqualTo(expected);
        assertThat(search("  우유  ")).as("앞뒤 공백은 뗀다").hasStatusOk()
                .bodyJson().extractingPath("$.totalElements").isEqualTo(expected);
        assertThat(search("   ")).as("공백뿐이면 전체").hasStatusOk()
                .bodyJson().extractingPath("$.totalElements").isEqualTo(visibleProducts());
    }

    @Test
    @Transactional
    void 검색어의_퍼센트와_밑줄은_글자_그대로_찾는다() {
        insertProduct("검색 시험 50% 세트", null);
        insertProduct("검색 시험 a_b 세트", null);
        insertProduct("검색 시험 태그 세트", "행사,1+1_묶음");
        int withPercent = containing("%");
        int withUnderscore = containing("_");
        assertThat(withPercent).isPositive().isLessThan(visibleProducts());
        assertThat(withUnderscore).isGreaterThanOrEqualTo(2).isLessThan(visibleProducts());

        assertThat(search("%")).hasStatusOk()
                .bodyJson().extractingPath("$.totalElements").isEqualTo(withPercent);
        assertThat(search("_")).hasStatusOk()
                .bodyJson().extractingPath("$.totalElements").isEqualTo(withUnderscore);
        assertThat(search("시험 50% 세")).hasStatusOk()
                .bodyJson().extractingPath("$.content[*].name").isEqualTo(List.of("검색 시험 50% 세트"));
        assertThat(search("a_b")).hasStatusOk()
                .bodyJson().extractingPath("$.content[*].name").isEqualTo(List.of("검색 시험 a_b 세트"));
        assertThat(search("1+1_묶음")).as("태그에서도 글자 그대로 찾는다").hasStatusOk()
                .bodyJson().extractingPath("$.content[*].name").isEqualTo(List.of("검색 시험 태그 세트"));
        // 전에는 % 가 "아무 글자나", _ 가 "아무 글자 하나"로 읽혀 아래 둘도 찾았다
        assertThat(search("검색%세트")).hasStatusOk()
                .bodyJson().extractingPath("$.totalElements").isEqualTo(0);
        assertThat(search("a_b_세트")).hasStatusOk()
                .bodyJson().extractingPath("$.totalElements").isEqualTo(0);
    }

    @Test
    @Transactional
    void 검색어의_역슬래시와_따옴표와_느낌표도_글자_그대로_찾는다() {
        insertProduct("검색 시험 a\\b 세트", null);
        insertProduct("검색 시험 it's 세트", null);
        insertProduct("검색 시험 와! 세트", null);
        insertProduct("검색 시험 ab 세트", null);

        assertThat(search("\\")).hasStatusOk()
                .bodyJson().extractingPath("$.totalElements").isEqualTo(containing("\\"));
        assertThat(search("a\\b")).hasStatusOk()
                .bodyJson().extractingPath("$.content[*].name").isEqualTo(List.of("검색 시험 a\\b 세트"));
        assertThat(search("'")).hasStatusOk()
                .bodyJson().extractingPath("$.totalElements").isEqualTo(containing("'"));
        assertThat(search("it's")).hasStatusOk()
                .bodyJson().extractingPath("$.content[*].name").isEqualTo(List.of("검색 시험 it's 세트"));
        assertThat(search("' OR '1'='1")).hasStatusOk()
                .bodyJson().extractingPath("$.totalElements").isEqualTo(0);
        // ! 는 매퍼가 정한 LIKE 이스케이프 글자다
        assertThat(search("!")).hasStatusOk()
                .bodyJson().extractingPath("$.totalElements").isEqualTo(containing("!"));
        assertThat(search("와! 세")).hasStatusOk()
                .bodyJson().extractingPath("$.content[*].name").isEqualTo(List.of("검색 시험 와! 세트"));
        assertThat(search("!%")).hasStatusOk()
                .bodyJson().extractingPath("$.totalElements").isEqualTo(0);
    }

    @Test
    void 다듬은_검색어는_50자까지_되고_51자부터_INVALID_INPUT이다() {
        assertThat(search("가".repeat(50))).hasStatusOk()
                .bodyJson().extractingPath("$.totalElements").isEqualTo(0);
        assertThat(search("   " + "가".repeat(50) + "   ")).as("앞뒤 공백은 세지 않는다").hasStatusOk();
        assertThat(search("%".repeat(50))).as("이스케이프로 늘어난 길이는 세지 않는다").hasStatusOk();

        assertThat(search("가".repeat(51)))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.code").isEqualTo("INVALID_INPUT");
                    json.assertThat().extractingPath("$.message").asString().contains("50자");
                });
    }

    @Test
    void 카테고리_이름은_30자까지_되고_31자부터_INVALID_INPUT이다() {
        assertThat(mvc.get().uri("/api/products").param("category", "가".repeat(30))).hasStatusOk()
                .bodyJson().extractingPath("$.totalElements").isEqualTo(0);

        assertThat(mvc.get().uri("/api/products").param("category", "가".repeat(31)))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
    }

    private MockMvcTester.MockMvcRequestBuilder search(String keyword) {
        return mvc.get().uri("/api/products").param("keyword", keyword).param("size", "100");
    }

    /** 이름이나 태그에 그 글자가 그대로 들어 있는 상품 수(푸드코트 제외). LIKE 를 쓰지 않고 센다. */
    private int containing(String text) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM product WHERE category <> '푸드코트' "
                + "AND (INSTR(name, ?) > 0 OR INSTR(IFNULL(tags, ''), ?) > 0)", Integer.class, text, text);
    }

    private int visibleProducts() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM product WHERE category <> '푸드코트'", Integer.class);
    }

    private void insertProduct(String name, String tags) {
        jdbc.update("INSERT INTO product (name, category, zone, price, unit_desc, tags) "
                + "VALUES (?, '검색시험', '상온', 1000, '1개', ?)", name, tags);
    }

    @Test
    void 없는_상품은_404_NOT_FOUND다() {
        assertThat(mvc.get().uri("/api/products/999999"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");
    }
}
