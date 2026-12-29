package com.bigcart.server.member.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestImages;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * 프로필 사진 API 통합 테스트 (실제 MySQL, 임시 업로드 폴더). 핵심 흐름과 주요 예외만 확인한다.
 * 시드: 고객 2 = 김민지, 쇼퍼 3 = 이쇼퍼. 상품 124 후기 최신순 작성자는 정하늘(101) → 송예린(107).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class ProfileImageApiIntegrationTest {

    static final String PROFILE_IMAGE = "/api/members/me/profile-image";
    static Path uploadDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
        uploadDir = Files.createTempDirectory("bigcart-uploads");
        registry.add("bigcart.upload-dir", uploadDir::toString);
    }

    @Autowired
    MockMvcTester mvc;

    @Test
    void 올린_사진은_내_정보에_보이고_로그인_없이_열리며_바꾸거나_지우면_옛_파일이_없어진다() throws Exception {
        String first = uploadedUrl(upload(2, "image/jpeg", TestImages.jpeg()));
        assertThat(first).matches("/uploads/profile/[0-9a-f-]{36}\\.jpg");
        assertThat(myProfileImageUrl(2)).isEqualTo(first);
        assertThat(mvc.get().uri(first)).hasStatusOk().hasContentType("image/jpeg");

        String second = uploadedUrl(upload(2, "image/png", TestImages.png()));
        assertThat(myProfileImageUrl(2)).isEqualTo(second);
        assertThat(mvc.get().uri(second)).hasStatusOk().hasContentType("image/jpeg");
        assertThat(file(first)).doesNotExist();

        assertThat(delete(2)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(myProfileImageUrl(2)).isNull();
        assertThat(file(second)).doesNotExist();
        // 사진이 없을 때 또 지워도 성공이다
        assertThat(delete(2)).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void JPG_PNG가_아니면_INVALID_INPUT이고_쓰던_사진은_그대로다() throws Exception {
        String current = uploadedUrl(upload(3, "image/jpeg", TestImages.jpeg()));

        assertThat(upload(3, "image/svg+xml", new byte[] {2}))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");

        assertThat(myProfileImageUrl(3)).isEqualTo(current);
        assertThat(file(current)).exists();
    }

    @Test
    void 후기_목록과_상품_상세는_작성자의_프로필_사진_주소를_주고_없으면_null이다() throws Exception {
        String url = uploadedUrl(upload(101, "image/jpeg", TestImages.jpeg()));

        assertThat(mvc.get().uri("/api/products/124/reviews")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.content[0].authorNickname").isEqualTo("정○○");
            json.assertThat().extractingPath("$.content[0].authorProfileImageUrl").isEqualTo(url);
            json.assertThat().extractingPath("$.content[1].authorProfileImageUrl").isNull();
        });
        assertThat(mvc.get().uri("/api/products/124"))
                .hasStatusOk().bodyJson().extractingPath("$.reviews[0].authorProfileImageUrl").isEqualTo(url);
    }

    // ---- 도우미 ----

    private MvcTestResult upload(long userId, String contentType, byte[] content) {
        MockMultipartFile image = new MockMultipartFile("image", "me", contentType, content);
        return mvc.perform(MockMvcRequestBuilders
                .multipart(HttpMethod.PUT, PROFILE_IMAGE).file(image).header("X-User-Id", userId));
    }

    private MvcTestResult delete(long userId) {
        return mvc.delete().uri(PROFILE_IMAGE).header("X-User-Id", userId).exchange();
    }

    private static String uploadedUrl(MvcTestResult uploaded) throws Exception {
        assertThat(uploaded).hasStatusOk();
        return JsonPath.read(uploaded.getResponse().getContentAsString(), "$.profileImageUrl");
    }

    private String myProfileImageUrl(long userId) throws Exception {
        MvcTestResult me = mvc.get().uri("/api/members/me").header("X-User-Id", userId).exchange();
        assertThat(me).hasStatusOk();
        return JsonPath.read(me.getResponse().getContentAsString(), "$.profileImageUrl");
    }

    /** /uploads/profile/파일명 이 실제로 저장된 파일. */
    private static Path file(String imageUrl) {
        return uploadDir.resolve(imageUrl.substring("/uploads/".length()));
    }
}
