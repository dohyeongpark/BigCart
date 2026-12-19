package com.ssafy.bigcart.server.catalog.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.bigcart.server.MySqlTestcontainersConfig;
import com.ssafy.bigcart.server.catalog.service.CatalogService;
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
class CatalogApiIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    CatalogService catalogService;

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

    /** 수령 완료 기록을 직접 넣고 하루 한 번 작업을 부른다. 끝나면 되돌려서 다른 테스트에 남기지 않는다. */
    @Test
    @Transactional
    void 버전을_정한_뒤_수령_완료된_주문이_있으면_버전을_올리고_없으면_그대로_둔다() {
        long version = currentVersion();
        jdbc.update("INSERT INTO order_status_history (order_id, status) VALUES (1, 'COMPLETED')");

        catalogService.bumpVersionIfPopularityChanged();
        assertThat(currentVersion()).isEqualTo(version + 1);

        catalogService.bumpVersionIfPopularityChanged();
        assertThat(currentVersion()).as("그 뒤로 수령 완료가 없으면 앱이 카탈로그를 다시 받지 않게 둔다").isEqualTo(version + 1);
    }

    @Test
    void 앱_버전이_예전이면_새_스냅샷을_준다() {
        long version = currentVersion();
        assertThat(mvc.get().uri("/api/catalog?version=" + (version - 1)))
                .hasStatusOk()
                .bodyJson().extractingPath("$.version").isEqualTo((int) version);
    }
}
