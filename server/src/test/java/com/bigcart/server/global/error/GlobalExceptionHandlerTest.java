package com.bigcart.server.global.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.global.auth.JwtProvider;
import com.bigcart.server.global.auth.TokenVersionReader;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.MultipartFile;

@WebMvcTest(controllers = GlobalExceptionHandlerTest.TestController.class)
@Import({GlobalExceptionHandlerTest.TestController.class, JwtProvider.class})
class GlobalExceptionHandlerTest {

    @Autowired
    MockMvcTester mvc;

    /** WebMvcConfig 가 등록하는 로그인 해석기가 필요로 한다. 이 테스트는 로그인 API 를 부르지 않는다. */
    @MockitoBean
    TokenVersionReader tokenVersionReader;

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

    @ParameterizedTest
    @ValueSource(strings = {"abc", ""})
    void 요청_파라미터가_제약을_어기면_400_INVALID_INPUT_과_파라미터_이름을_준다(String email) {
        assertThat(mvc.get().uri("/test/email").param("email", email))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.code").isEqualTo("INVALID_INPUT");
                    json.assertThat().extractingPath("$.message").asString().startsWith("email: ");
                });
    }

    @Test
    void JSON_자리에_다른_Content_Type_을_보내면_400_INVALID_INPUT_이다() {
        assertThat(mvc.post().uri("/test/valid").contentType(MediaType.TEXT_PLAIN).content("name=민지"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
    }

    @Test
    void multipart_가_아닌_요청으로_파일_API_를_부르면_400_INVALID_INPUT_이다() {
        assertThat(mvc.post().uri("/test/upload").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
    }

    @Test
    void multipart_본문을_읽지_못하면_400_INVALID_INPUT_이다() {
        assertThat(mvc.get().uri("/test/multipart-broken"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.code").isEqualTo("INVALID_INPUT");
                    json.assertThat().extractingPath("$.message").isEqualTo("요청 값이 올바르지 않아요.");
                });
    }

    @Test
    void 업로드_크기를_넘으면_400_INVALID_INPUT_과_크기_안내_문구를_준다() {
        assertThat(mvc.get().uri("/test/too-large"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.code").isEqualTo("INVALID_INPUT");
                    json.assertThat().extractingPath("$.message").isEqualTo("사진은 10MB 이하로 올려 주세요.");
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {MediaType.APPLICATION_XML_VALUE, MediaType.TEXT_HTML_VALUE})
    void Accept_가_JSON_을_받지_않아도_오류는_원래_상태와_JSON_본문으로_나간다(String accept) {
        assertThat(mvc.get().uri("/test/business").accept(accept))
                .hasStatus(HttpStatus.CONFLICT)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON)
                .bodyJson().extractingPath("$.code").isEqualTo("EMAIL_DUPLICATED");
        assertThat(mvc.post().uri("/test/valid").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}")
                .accept(accept))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
        assertThat(mvc.get().uri("/test/unexpected").accept(accept))
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON)
                .bodyJson().extractingPath("$.code").isEqualTo("INTERNAL_ERROR");
    }

    @Test
    void 성공_응답을_Accept_형식으로_만들_수_없으면_406_과_JSON_오류_본문을_준다() {
        assertThat(mvc.get().uri("/test/ok")).hasStatusOk().bodyJson().extractingPath("$.hello").isEqualTo("world");

        assertThat(mvc.get().uri("/test/ok").accept(MediaType.APPLICATION_XML))
                .hasStatus(HttpStatus.NOT_ACCEPTABLE)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON)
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

        @GetMapping("/test/ok")
        Map<String, String> ok() {
            return Map.of("hello", "world");
        }

        @GetMapping("/test/business")
        void business() {
            throw new BusinessException(ErrorCode.EMAIL_DUPLICATED);
        }

        @PostMapping("/test/valid")
        void valid(@Valid @RequestBody NameRequest request) {
        }

        @GetMapping("/test/email")
        String email(@RequestParam @NotBlank @Email String email) {
            return email;
        }

        @PostMapping("/test/upload")
        String upload(@RequestPart("image") MultipartFile image) {
            return image.getOriginalFilename();
        }

        /** 실제 서버에서 multipart 본문이 깨졌을 때 Spring 이 던지는 예외와 같다. */
        @GetMapping("/test/multipart-broken")
        void multipartBroken() {
            throw new MultipartException("Failed to parse multipart servlet request");
        }

        @GetMapping("/test/too-large")
        void tooLarge() {
            throw new MaxUploadSizeExceededException(10 * 1024 * 1024);
        }

        @GetMapping("/test/unexpected")
        void unexpected() {
            throw new IllegalStateException("DB 비밀번호가 틀림");
        }
    }
}
