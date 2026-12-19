package com.ssafy.bigcart.server.global.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.bigcart.server.global.auth.JwtProvider;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = GlobalExceptionHandlerTest.TestController.class)
@Import({GlobalExceptionHandlerTest.TestController.class, JwtProvider.class})
class GlobalExceptionHandlerTest {

    @Autowired
    MockMvcTester mvc;

    @Test
    void 업무_예외는_오류_코드의_HTTP_상태와_본문으로_바뀐다() {
        assertThat(mvc.get().uri("/test/business"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.code").isEqualTo("EMAIL_DUPLICATED");
                    json.assertThat().extractingPath("$.message").isEqualTo("이미 가입된 이메일이에요.");
                });
    }

    @Test
    void 검증에_실패하면_400_INVALID_INPUT_과_필드_이름을_준다() {
        assertThat(mvc.post().uri("/test/valid").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.code").isEqualTo("INVALID_INPUT");
                    json.assertThat().extractingPath("$.message").asString().startsWith("name");
                });
    }

    @Test
    void JSON_자리에_다른_Content_Type_을_보내면_400_INVALID_INPUT_이다() {
        assertThat(mvc.post().uri("/test/valid").contentType(MediaType.TEXT_PLAIN).content("name=민지"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
    }

    @Test
    void 예상하지_못한_오류는_500_이고_내부_내용을_보여주지_않는다() {
        assertThat(mvc.get().uri("/test/unexpected"))
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.code").isEqualTo("INTERNAL_ERROR");
                    json.assertThat().extractingPath("$.message").isEqualTo("잠시 후 다시 시도해 주세요.");
                });
    }

    record NameRequest(@NotBlank String name) {
    }

    @RestController
    static class TestController {

        @GetMapping("/test/business")
        void business() {
            throw new BusinessException(ErrorCode.EMAIL_DUPLICATED);
        }

        @PostMapping("/test/valid")
        void valid(@Valid @RequestBody NameRequest request) {
        }

        @GetMapping("/test/unexpected")
        void unexpected() {
            throw new IllegalStateException("DB 비밀번호가 틀림");
        }
    }
}
