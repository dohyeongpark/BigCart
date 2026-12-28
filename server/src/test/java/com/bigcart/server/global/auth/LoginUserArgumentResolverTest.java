package com.bigcart.server.global.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

class LoginUserArgumentResolverTest {

    @RestController
    static class TestController {

        @GetMapping("/test/me")
        String me(@LoginUser AuthUser user) {
            return user.id() + ":" + user.role();
        }

        @GetMapping("/test/shopper-only")
        String shopperOnly(@LoginUser AuthUser user) {
            user.requireRole(Role.SHOPPER);
            return "ok";
        }

        /** @LoginUser 를 빠뜨린 컨트롤러 메서드. */
        @GetMapping("/test/no-annotation")
        String noAnnotation(AuthUser user) {
            return user.id() + ":" + user.role();
        }
    }

    @Nested
    @WebMvcTest(controllers = TestController.class)
    @Import(JwtProvider.class)
    @TestPropertySource(properties = "bigcart.auth.dev-header-enabled=true")
    class 개발용_헤더가_켜져_있으면 {

        @Autowired
        MockMvcTester mvc;

        @Autowired
        JwtProvider jwtProvider;

        /** 회원의 지금 토큰 버전. 정해 주지 않으면 0 이다. */
        @MockitoBean
        TokenVersionReader tokenVersionReader;

        @Test
        void Bearer_토큰으로_로그인_사용자를_만든다() {
            String token = jwtProvider.issue(5, Role.SHOPPER, 0);
            assertThat(mvc.get().uri("/test/me").header("Authorization", "Bearer " + token))
                    .hasStatusOk()
                    .hasBodyTextEqualTo("5:SHOPPER");
        }

        @Test
        void 헤더의_id_와_역할로_로그인_사용자를_만든다() {
            assertThat(mvc.get().uri("/test/me").header("X-User-Id", "7").header("X-User-Role", "shopper"))
                    .hasStatusOk()
                    .hasBodyTextEqualTo("7:SHOPPER");
        }

        @Test
        void id_헤더가_없으면_401_UNAUTHORIZED_이다() {
            assertThat(mvc.get().uri("/test/me"))
                    .hasStatus(HttpStatus.UNAUTHORIZED)
                    .bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        }

        @Test
        void 역할이_다르면_403_FORBIDDEN_이다() {
            assertThat(mvc.get().uri("/test/shopper-only").header("X-User-Id", "1"))
                    .hasStatus(HttpStatus.FORBIDDEN)
                    .bodyJson().extractingPath("$.code").isEqualTo("FORBIDDEN");
        }
    }

    @Nested
    @WebMvcTest(controllers = TestController.class)
    @Import(JwtProvider.class)
    class 개발용_헤더가_꺼져_있으면 {

        @Autowired
        MockMvcTester mvc;

        @Autowired
        JwtProvider jwtProvider;

        /** 회원의 지금 토큰 버전. 정해 주지 않으면 0 이다. */
        @MockitoBean
        TokenVersionReader tokenVersionReader;

        @Test
        void 헤더를_보내도_401_UNAUTHORIZED_이다() {
            assertThat(mvc.get().uri("/test/me").header("X-User-Id", "1"))
                    .hasStatus(HttpStatus.UNAUTHORIZED)
                    .bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        }

        @Test
        void 토큰을_발급한_뒤_비밀번호를_바꿔_버전이_올라갔으면_401_UNAUTHORIZED_이다() {
            String oldToken = jwtProvider.issue(5, Role.CUSTOMER, 0);
            String newToken = jwtProvider.issue(5, Role.CUSTOMER, 1);
            given(tokenVersionReader.currentTokenVersion(5)).willReturn(1);

            assertThat(mvc.get().uri("/test/me").header("Authorization", "Bearer " + oldToken))
                    .hasStatus(HttpStatus.UNAUTHORIZED)
                    .bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
            assertThat(mvc.get().uri("/test/me").header("Authorization", "Bearer " + newToken))
                    .as("바꾼 뒤에 로그인해 받은 토큰은 통과한다")
                    .hasStatusOk()
                    .hasBodyTextEqualTo("5:CUSTOMER");
        }

        @Test
        void 토큰의_회원이_없으면_401_UNAUTHORIZED_이다() {
            String token = jwtProvider.issue(5, Role.CUSTOMER, 0);
            given(tokenVersionReader.currentTokenVersion(5)).willReturn(null);

            assertThat(mvc.get().uri("/test/me").header("Authorization", "Bearer " + token))
                    .hasStatus(HttpStatus.UNAUTHORIZED)
                    .bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        }

        @Test
        void LoginUser_를_빠뜨린_AuthUser_파라미터도_요청_파라미터로_채워지지_않고_401_UNAUTHORIZED_이다() {
            // 해석기가 애너테이션이 있을 때만 처리하면 Spring 이 id·role 요청 파라미터로 AuthUser 를 만들어 관리자로 통과시킨다
            assertThat(mvc.get().uri("/test/no-annotation?id=1&role=ADMIN"))
                    .hasStatus(HttpStatus.UNAUTHORIZED)
                    .bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        }

        @Test
        void LoginUser_를_빠뜨린_AuthUser_파라미터도_토큰의_사용자로_채운다() {
            String token = jwtProvider.issue(5, Role.SHOPPER, 0);

            assertThat(mvc.get().uri("/test/no-annotation?id=1&role=ADMIN").header("Authorization", "Bearer " + token))
                    .hasStatusOk()
                    .hasBodyTextEqualTo("5:SHOPPER");
        }
    }

    /** 경고는 해석기를 만들 때(서버가 뜰 때) 한 번 남긴다. Spring 없이 해석기만 만들어 본다. */
    @Nested
    @ExtendWith(OutputCaptureExtension.class)
    class 서버가_뜰_때 {

        @Test
        void 개발용_헤더가_켜져_있으면_경고_로그를_남긴다(CapturedOutput output) {
            new LoginUserArgumentResolver(null, memberId -> 0, true);

            assertThat(output).contains("bigcart.auth.dev-header-enabled=true");
        }

        @Test
        void 개발용_헤더가_꺼져_있으면_경고_로그를_남기지_않는다(CapturedOutput output) {
            new LoginUserArgumentResolver(null, memberId -> 0, false);

            assertThat(output).doesNotContain("bigcart.auth.dev-header-enabled");
        }
    }
}
