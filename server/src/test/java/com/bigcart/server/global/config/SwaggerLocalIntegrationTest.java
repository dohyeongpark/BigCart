package com.bigcart.server.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * local 프로필이 켜는 두 값으로 띄우면 Swagger 화면과 OpenAPI 문서가 전처럼 열린다.
 * local 프로필 자체는 로컬 DB 접속 값이 있어야 해서 쓰지 않고, 그 파일이 두 값을 켜는지는 따로 확인한다.
 */
@SpringBootTest(properties = {"springdoc.api-docs.enabled=true", "springdoc.swagger-ui.enabled=true"})
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class SwaggerLocalIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Test
    void 두_값을_켜면_Swagger_화면과_OpenAPI_문서가_열린다() {
        assertThat(mvc.get().uri("/v3/api-docs")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.openapi").isNotNull();
            json.assertThat().extractingPath("$.paths['/api/orders']").isNotNull();
        });
        assertThat(mvc.get().uri("/swagger-ui/index.html")).hasStatusOk();
        assertThat(mvc.get().uri("/swagger-ui.html")).hasStatus3xxRedirection();
    }

    @Test
    void local_프로필_설정이_두_값을_켠다() throws Exception {
        Properties local = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application-local.properties"));

        assertThat(local).containsEntry("springdoc.api-docs.enabled", "true")
                .containsEntry("springdoc.swagger-ui.enabled", "true");
    }
}
