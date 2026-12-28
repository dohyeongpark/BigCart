package com.bigcart.server.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * 기본 설정(운영이 쓰는 application.properties)에서는 Swagger 화면과 OpenAPI 문서가 닫혀 있다.
 * 둘 다 로그인 없이 열리는 주소라, 켜져 있으면 누구나 API 전체를 본다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class SwaggerDisabledIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Test
    void 기본_설정에서는_Swagger_화면과_OpenAPI_문서가_모두_404다() {
        for (String uri : List.of("/swagger-ui.html", "/swagger-ui/index.html", "/swagger-ui/swagger-initializer.js",
                "/v3/api-docs", "/v3/api-docs.yaml", "/v3/api-docs/swagger-config")) {
            assertThat(mvc.get().uri(uri)).as(uri).hasStatus(HttpStatus.NOT_FOUND)
                    .bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");
        }
    }

    @Test
    void Swagger_를_꺼도_API_는_그대로_응답한다() {
        assertThat(mvc.get().uri("/api/stores")).hasStatusOk();
    }
}
