package com.ssafy.bigcart.server.global.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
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

        @Test
        void Bearer_토큰으로_로그인_사용자를_만든다() {
            String token = jwtProvider.issue(5, Role.SHOPPER);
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

        @Test
        void 헤더를_보내도_401_UNAUTHORIZED_이다() {
            assertThat(mvc.get().uri("/test/me").header("X-User-Id", "1"))
                    .hasStatus(HttpStatus.UNAUTHORIZED)
                    .bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        }
    }
}
