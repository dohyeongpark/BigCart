package com.bigcart.server.wishlist;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 찜 목록은 찜할 때와 같은 기준으로 고객에게 안 보이는 분류(푸드코트)의 상품을 뺀다. 시드: 고객 2(민지), 상품 2·18. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class WishlistVisibilityIntegrationTest {

    static final long MINJI = 2;
    static final int ALMONDS = 2;
    static final int COFFEE_BEANS = 18;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void 찜을_비운다() {
        jdbc.update("DELETE FROM wishlist");
    }

    @Test
    void 찜한_뒤에_푸드코트로_바뀐_상품은_목록에서_빠지고_분류가_돌아오면_다시_보인다() {
        assertThat(asCustomer(mvc.put().uri("/api/wishlist/" + ALMONDS))).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(asCustomer(mvc.put().uri("/api/wishlist/" + COFFEE_BEANS))).hasStatus(HttpStatus.NO_CONTENT);
        String category = jdbc.queryForObject("SELECT category FROM product WHERE id = ?", String.class, ALMONDS);

        jdbc.update("UPDATE product SET category = '푸드코트' WHERE id = ?", ALMONDS);
        try {
            assertThat(asCustomer(mvc.get().uri("/api/wishlist"))).hasStatusOk()
                    .bodyJson().extractingPath("$[*].id").asArray().containsExactly(COFFEE_BEANS);
            // 행은 지우지 않는다
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wishlist WHERE user_id = ?", Integer.class, MINJI))
                    .isEqualTo(2);
        } finally {
            jdbc.update("UPDATE product SET category = ? WHERE id = ?", category, ALMONDS);
        }

        assertThat(asCustomer(mvc.get().uri("/api/wishlist"))).hasStatusOk()
                .bodyJson().extractingPath("$[*].id").asArray().containsExactly(COFFEE_BEANS, ALMONDS);
    }

    private MvcTestResult asCustomer(MockMvcTester.MockMvcRequestBuilder request) {
        return request.header("X-User-Id", MINJI).header("X-User-Role", "CUSTOMER").exchange();
    }
}
