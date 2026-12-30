package com.bigcart.server.store.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class StoreApiIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    /** 시드: 매장 1 대구점, 2 대구혁신도시점. 로그인 없이 부른다. */
    @Test
    void 매장_두_곳을_id_순으로_준다() {
        assertThat(mvc.get().uri("/api/stores"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.length()").isEqualTo(2);
                    json.assertThat().extractingPath("$[0].id").isEqualTo(1);
                    json.assertThat().extractingPath("$[0].name").isEqualTo("코스트코 대구점");
                    json.assertThat().extractingPath("$[0].address").isEqualTo("대구광역시 북구 검단로 97 (산격동 1817)");
                    json.assertThat().extractingPath("$[0].latitude").isEqualTo(35.90637);
                    json.assertThat().extractingPath("$[0].longitude").isEqualTo(128.618092);
                    json.assertThat().extractingPath("$[0].tel").isEqualTo("1899-9900");
                    json.assertThat().extractingPath("$[1].id").isEqualTo(2);
                    json.assertThat().extractingPath("$[1].name").isEqualTo("코스트코 대구혁신도시점");
                });
    }

    /** 도착 반경·배달 반경은 서버가 판정에만 쓴다(NOT_AT_STORE, 견적의 deliveryAvailable). */
    @Test
    void 반경_값은_응답에_넣지_않는다() {
        assertThat(mvc.get().uri("/api/stores"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$[0]").asMap()
                            .containsOnlyKeys("id", "name", "address", "latitude", "longitude", "tel");
                    json.assertThat().extractingPath("$[1]").asMap()
                            .containsOnlyKeys("id", "name", "address", "latitude", "longitude", "tel");
                });
        assertThat(mvc.get().uri("/api/stores")).bodyText().doesNotContainIgnoringCase("radius");
    }
}
