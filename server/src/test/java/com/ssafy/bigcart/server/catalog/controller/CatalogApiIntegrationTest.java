package com.ssafy.bigcart.server.catalog.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.bigcart.server.MySqlTestcontainersConfig;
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
class CatalogApiIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    long currentVersion() {
        return Long.parseLong(jdbc.queryForObject(
                "SELECT setting_value FROM app_setting WHERE setting_key = 'catalog_version'", String.class));
    }

    @Test
    void 앱_캐시가_없으면_현재_버전의_전체_스냅샷을_준다() {
        long version = currentVersion();
        int productCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM product WHERE category <> '푸드코트'", Integer.class);

        assertThat(mvc.get().uri("/api/catalog"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.version").isEqualTo((int) version);
                    json.assertThat().extractingPath("$.items.length()").isEqualTo(productCount);
                    json.assertThat().extractingPath("$.items[0].id").isEqualTo(1);
                    json.assertThat().extractingPath("$.items[0].name").asString().isNotBlank();
                    json.assertThat().extractingPath("$.items[0].price").asNumber().isNotNull();
                    json.assertThat().extractingPath("$.items[0].unitDesc").asString().isNotBlank();
                    json.assertThat().extractingPath("$.items[0].keywords").asArray().isNotEmpty();
                    json.assertThat().extractingPath("$.items[0].imageUrl").isEqualTo(
                            "https://www.costco.co.kr/medias/sys_master/images/h09/h49/9867687002142.jpg");
                });
    }

    @Test
    void 푸드코트_메뉴는_스냅샷에서_빠진다() {
        int foodCourt = jdbc.queryForObject(
                "SELECT COUNT(*) FROM product WHERE category = '푸드코트'", Integer.class);
        assertThat(foodCourt).as("시드에 뺄 푸드코트 메뉴가 있어야 한다").isPositive();

        assertThat(mvc.get().uri("/api/catalog"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.items[?(@.category == '푸드코트')]").asArray().isEmpty();
    }

    @Test
    void 앱_버전이_최신이면_304와_빈_본문을_준다() {
        assertThat(mvc.get().uri("/api/catalog?version=" + currentVersion()))
                .hasStatus(HttpStatus.NOT_MODIFIED)
                .body().isEmpty();
    }

    @Test
    void 앱_버전이_예전이면_새_스냅샷을_준다() {
        long version = currentVersion();
        assertThat(mvc.get().uri("/api/catalog?version=" + (version - 1)))
                .hasStatusOk()
                .bodyJson().extractingPath("$.version").isEqualTo((int) version);
    }
}
