package com.ssafy.bigcart.server.product.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.bigcart.server.MySqlTestcontainersConfig;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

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
    void 없는_상품은_404_NOT_FOUND다() {
        assertThat(mvc.get().uri("/api/products/999999"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");
    }
}
