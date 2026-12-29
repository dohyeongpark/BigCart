package com.bigcart.server.membership.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestImages;
import com.bigcart.server.admin.config.AdminSessionInterceptor;
import com.bigcart.server.membership.mapper.MembershipMapper;
import com.bigcart.server.notification.dto.PushDeviceDto;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 회원권 만료 전 갱신과 관리자의 승인 취소 통합 테스트 (실제 MySQL).
 * 날짜가 지나는 것은 DB 의 날짜 컬럼을 고쳐서 만든다(만료와 효력일을 DB 시계로 계산한다).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class MembershipRenewalRevokeIntegrationTest {

    static final String PASSWORD = "test-password-1";
    static Path uploadDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
        uploadDir = Files.createTempDirectory("bigcart-uploads-renewal");
        registry.add("bigcart.upload-dir", uploadDir::toString);
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    MembershipMapper membershipMapper;

    // ---- 만료 전 갱신 ----

    @Test
    void 만료_30일_전부터_갱신_사진을_낼_수_있고_심사하는_동안에도_주문을_받는다() {
        long shopper = insertUser("SHOPPER");
        long approval = insertApproved(shopper, "CURDATE() + INTERVAL 31 DAY");

        // 만료 31일 전: 아직 낼 수 없다
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("APPROVED");
            json.assertThat().extractingPath("$.canSubmit").isEqualTo(false);
            json.assertThat().extractingPath("$.renewableFrom").isEqualTo(dbDate("CURDATE() + INTERVAL 1 DAY"));
        });
        assertThat(submit(shopper)).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_STATUS");

        // 만료 30일 전: 낼 수 있고, 내도 지금 상태는 APPROVED 그대로다
        jdbc.update("UPDATE shopper_membership SET valid_until = CURDATE() + INTERVAL 30 DAY WHERE id = ?", approval);
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().extractingPath("$.canSubmit").isEqualTo(true);
        assertThat(submit(shopper)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("APPROVED");
            json.assertThat().extractingPath("$.renewal.status").isEqualTo("PENDING");
            json.assertThat().extractingPath("$.canSubmit").isEqualTo(false);
        });
        assertThat(availableOrders(shopper)).hasStatusOk();
        assertThat(loginApproved(shopper)).isTrue();

        // 갱신 심사 중에 또 낼 수는 없다
        assertThat(submit(shopper)).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("INVALID_STATUS");
    }

    @Test
    void 갱신을_승인하면_기존_만료일에서_1년이_이어지고_사진은_지워진다() {
        long shopper = insertUser("SHOPPER");
        jdbc.update("UPDATE users SET fcm_token = ? WHERE id = ?", "fcm-renewal-" + shopper, shopper);
        insertApproved(shopper, "CURDATE() + INTERVAL 10 DAY");
        submit(shopper);
        long renewal = latestMembershipId(shopper);
        Path photo = photoFile(renewal);
        assertThat(photo).exists();

        MockHttpSession admin = adminLogin();
        assertThat(post(admin, "/admin/memberships/" + renewal + "/approve")).hasStatus3xxRedirection();

        assertThat(photo).doesNotExist();
        String expected = dbDate("CURDATE() + INTERVAL 10 DAY + INTERVAL 1 YEAR");
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("APPROVED");
            json.assertThat().extractingPath("$.validUntil").isEqualTo(expected);
            json.assertThat().extractingPath("$.renewal").isNull();
            json.assertThat().extractingPath("$.canSubmit").isEqualTo(false);
        });
        assertThat(notificationTitles(shopper)).containsExactly("회원권 갱신이 승인됐어요");
        // 옛 승인 행도 아직 만료 전이지만 쇼퍼의 회원권은 하나다: 목록에도 푸시 대상에도 한 번만 나온다
        assertThat(membershipMapper.selectValidApprovals(0, 10_000)).filteredOn(row -> row.getUserId() == shopper)
                .singleElement().satisfies(row -> assertThat(row.getId()).isEqualTo(renewal));
        assertThat(pushTargets()).filteredOn(id -> id == shopper).hasSize(1);
    }

    @Test
    void valid_until이_비어_있는_옛_승인_행도_승인일_더하기_1년에서_이어_갱신한다() {
        long shopper = insertUser("SHOPPER");
        // 컬럼이 생기기 전에 승인된 행: 승인일 + 1년 = 오늘 + 5일
        jdbc.update("INSERT INTO shopper_membership (user_id, card_image_url, status, reviewed_at) "
                + "VALUES (?, '/uploads/membership/none.jpg', 'APPROVED', NOW() - INTERVAL 1 YEAR + INTERVAL 5 DAY)",
                shopper);
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.validUntil").isEqualTo(dbDate("CURDATE() + INTERVAL 5 DAY"));
            json.assertThat().extractingPath("$.canSubmit").isEqualTo(true);
        });

        submit(shopper);
        MockHttpSession admin = adminLogin();
        assertThat(post(admin, "/admin/memberships/" + latestMembershipId(shopper) + "/approve"))
                .hasStatus3xxRedirection();

        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().extractingPath("$.validUntil")
                .isEqualTo(dbDate("CURDATE() + INTERVAL 5 DAY + INTERVAL 1 YEAR"));
    }

    @Test
    void 갱신이_반려돼도_기존_승인은_만료일까지_유효하고_다시_낼_수_있다() {
        long shopper = insertUser("SHOPPER");
        insertApproved(shopper, "CURDATE() + INTERVAL 10 DAY");
        submit(shopper);
        long renewal = latestMembershipId(shopper);

        MockHttpSession admin = adminLogin();
        assertThat(mvc.post().uri("/admin/memberships/" + renewal + "/reject").session(admin)
                .param("_csrf", csrf(admin)).param("reason", "글자가 안 보여요"))
                .hasStatus3xxRedirection();

        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("APPROVED");
            json.assertThat().extractingPath("$.validUntil").isEqualTo(dbDate("CURDATE() + INTERVAL 10 DAY"));
            json.assertThat().extractingPath("$.rejectReason").isNull();
            json.assertThat().extractingPath("$.renewal.status").isEqualTo("REJECTED");
            json.assertThat().extractingPath("$.renewal.rejectReason").isEqualTo("글자가 안 보여요");
            json.assertThat().extractingPath("$.canSubmit").isEqualTo(true);
        });
        assertThat(availableOrders(shopper)).hasStatusOk();
        assertThat(notificationTitles(shopper)).containsExactly("회원권 갱신이 반려됐어요");
        assertThat(submit(shopper)).hasStatusOk().bodyJson().extractingPath("$.renewal.status").isEqualTo("PENDING");
    }

    @Test
    void 만료된_뒤에_다시_승인받으면_승인한_날부터_1년이다() {
        long shopper = insertUser("SHOPPER");
        insertApproved(shopper, "CURDATE() - INTERVAL 1 DAY");
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("EXPIRED");

        assertThat(submit(shopper)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("PENDING");
            json.assertThat().extractingPath("$.renewal").isNull();
        });
        assertThat(availableOrders(shopper)).hasStatus(HttpStatus.FORBIDDEN);
        MockHttpSession admin = adminLogin();
        assertThat(post(admin, "/admin/memberships/" + latestMembershipId(shopper) + "/approve"))
                .hasStatus3xxRedirection();

        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("APPROVED");
            json.assertThat().extractingPath("$.validUntil").isEqualTo(dbDate("CURDATE() + INTERVAL 1 YEAR"));
        });
        assertThat(notificationTitles(shopper)).containsExactly("회원권 인증이 승인됐어요");
    }

    // ---- 승인 취소 ----

    @Test
    void 승인을_취소하면_바로_알리고_대비_기간에는_주문을_받다가_효력일부터_새_주문을_못_받는다() {
        long shopper = insertUser("SHOPPER");
        jdbc.update("UPDATE users SET fcm_token = ? WHERE id = ?", "fcm-revoke-" + shopper, shopper);
        long approval = insertApproved(shopper, "CURDATE() + INTERVAL 200 DAY");
        long assigned = insertOrder("PAID", shopper);
        long open = insertOrder("PLACED", null);
        MockHttpSession admin = adminLogin();

        // 사유 없이는 취소하지 않는다
        assertThat(mvc.post().uri("/admin/memberships/" + approval + "/revoke").session(admin)
                .param("_csrf", csrf(admin)).param("reason", "  "))
                .hasStatus3xxRedirection().hasRedirectedUrl("/admin/memberships/approved")
                .flash().containsKey("error");
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().extractingPath("$.revocation").isNull();

        assertThat(mvc.post().uri("/admin/memberships/" + approval + "/revoke").session(admin)
                .param("_csrf", csrf(admin)).param("reason", "다른 사람 카드로 확인됐어요"))
                .hasStatus3xxRedirection().hasRedirectedUrl("/admin/memberships/approved")
                .flash().containsKey("message");

        // 대비 기간 7일: 오늘부터 7일 뒤까지는 그대로고, 그다음 날이 효력일이다
        String effectiveOn = dbDate("CURDATE() + INTERVAL 8 DAY");
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("APPROVED");
            json.assertThat().extractingPath("$.revocation.reason").isEqualTo("다른 사람 카드로 확인됐어요");
            json.assertThat().extractingPath("$.revocation.effectiveOn").isEqualTo(effectiveOn);
            json.assertThat().extractingPath("$.canSubmit").isEqualTo(true);
        });
        LocalDate effective = LocalDate.parse(effectiveOn);
        assertThat(jdbc.queryForMap("SELECT title, body FROM notification WHERE user_id = ?", shopper))
                .containsEntry("title", "회원권 승인이 취소될 예정이에요")
                .containsEntry("body", "사유: 다른 사람 카드로 확인됐어요 · " + effective.getMonthValue() + "월 "
                        + effective.getDayOfMonth() + "일부터 새 주문을 받을 수 없어요. 그 전에 사진을 다시 낼 수 있어요.");
        assertThat(availableOrders(shopper)).hasStatusOk();
        assertThat(loginApproved(shopper)).isTrue();
        assertThat(pushTargets()).contains(shopper);

        // 이미 취소한 회원권을 또 취소할 수는 없다
        assertThat(mvc.post().uri("/admin/memberships/" + approval + "/revoke").session(admin)
                .param("_csrf", csrf(admin)).param("reason", "한 번 더"))
                .hasStatus3xxRedirection().flash().containsKey("error");

        // 효력일 전날까지는 그대로다
        jdbc.update("UPDATE shopper_membership SET revoke_effective_on = CURDATE() + INTERVAL 1 DAY WHERE id = ?",
                approval);
        assertThat(availableOrders(shopper)).hasStatusOk();

        // 효력일이 되면 새 주문을 보거나 수락할 수 없다
        jdbc.update("UPDATE shopper_membership SET revoke_effective_on = CURDATE() WHERE id = ?", approval);
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("REVOKED");
            json.assertThat().extractingPath("$.revocation.reason").isEqualTo("다른 사람 카드로 확인됐어요");
            json.assertThat().extractingPath("$.canSubmit").isEqualTo(true);
        });
        assertThat(availableOrders(shopper)).hasStatus(HttpStatus.FORBIDDEN)
                .bodyJson().extractingPath("$.code").isEqualTo("MEMBERSHIP_NOT_APPROVED");
        assertThat(shopperPost(shopper, "/api/shopper/orders/" + open + "/accept")).hasStatus(HttpStatus.FORBIDDEN)
                .bodyJson().extractingPath("$.code").isEqualTo("MEMBERSHIP_NOT_APPROVED");
        assertThat(loginApproved(shopper)).isFalse();
        assertThat(pushTargets()).doesNotContain(shopper);

        // 이미 맡은 주문은 끝까지 배달한다
        assertThat(shopperGet(shopper, "/api/shopper/orders/" + assigned)).hasStatusOk();
        assertThat(shopperPost(shopper, "/api/shopper/orders/" + assigned + "/depart")).hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("DELIVERING");

        // 효력이 생긴 뒤에는 되돌릴 수 없고, 사진을 다시 내 새로 심사받는다
        assertThat(post(admin, "/admin/memberships/" + approval + "/revoke/undo"))
                .hasStatus3xxRedirection().flash().containsKey("error");
        assertThat(submit(shopper)).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("PENDING");
    }

    @Test
    void 사유가_200자여도_승인_취소_알림이_저장되고_201자는_받지_않는다() {
        long shopper = insertUser("SHOPPER");
        long approval = insertApproved(shopper, "CURDATE() + INTERVAL 200 DAY");
        MockHttpSession admin = adminLogin();

        assertThat(mvc.post().uri("/admin/memberships/" + approval + "/revoke").session(admin)
                .param("_csrf", csrf(admin)).param("reason", "가".repeat(201)))
                .hasStatus3xxRedirection().flash().containsKey("error");
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().extractingPath("$.revocation").isNull();

        String reason = "나".repeat(200);
        assertThat(mvc.post().uri("/admin/memberships/" + approval + "/revoke").session(admin)
                .param("_csrf", csrf(admin)).param("reason", reason))
                .hasStatus3xxRedirection().flash().containsKey("message");
        assertThat(jdbc.queryForObject("SELECT body FROM notification WHERE user_id = ?", String.class, shopper))
                .contains(reason);
    }

    @Test
    void 효력일_전에는_승인_취소를_되돌릴_수_있다() {
        long shopper = insertUser("SHOPPER");
        long approval = insertApproved(shopper, "CURDATE() + INTERVAL 200 DAY");
        MockHttpSession admin = adminLogin();

        // 취소하지 않은 회원권은 되돌릴 것이 없다
        assertThat(post(admin, "/admin/memberships/" + approval + "/revoke/undo"))
                .hasStatus3xxRedirection().flash().containsKey("error");

        revoke(admin, approval, "확인이 필요해요");
        assertThat(post(admin, "/admin/memberships/" + approval + "/revoke/undo"))
                .hasStatus3xxRedirection().hasRedirectedUrl("/admin/memberships/approved")
                .flash().containsKey("message");

        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("APPROVED");
            json.assertThat().extractingPath("$.revocation").isNull();
            json.assertThat().extractingPath("$.validUntil").isEqualTo(dbDate("CURDATE() + INTERVAL 200 DAY"));
            json.assertThat().extractingPath("$.canSubmit").isEqualTo(false);
        });
        assertThat(jdbc.queryForMap("SELECT revoke_reason, revoked_at, revoked_by, revoke_effective_on "
                + "FROM shopper_membership WHERE id = ?", approval)).allSatisfy((column, value) ->
                assertThat(value).as(column).isNull());
        assertThat(notificationTitles(shopper))
                .containsExactly("회원권 승인이 취소될 예정이에요", "회원권 승인 취소가 철회됐어요");
        // 되돌린 뒤에는 다시 취소할 수 있다
        assertThat(revoke(admin, approval, "다시 확인했어요")).flash().containsKey("message");
    }

    @Test
    void 취소_예정에_다시_낸_사진이_승인되면_취소_예정이_없는_새_회원권이_된다() {
        long shopper = insertUser("SHOPPER");
        long old = insertApproved(shopper, "CURDATE() + INTERVAL 200 DAY");
        MockHttpSession admin = adminLogin();
        revoke(admin, old, "사진을 다시 확인해야 해요");

        // 만료가 멀어도 취소 예정이면 다시 낼 수 있다
        assertThat(submit(shopper)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("APPROVED");
            json.assertThat().extractingPath("$.revocation.reason").isEqualTo("사진을 다시 확인해야 해요");
            json.assertThat().extractingPath("$.renewal.status").isEqualTo("PENDING");
        });
        long resubmitted = latestMembershipId(shopper);
        assertThat(post(admin, "/admin/memberships/" + resubmitted + "/approve")).hasStatus3xxRedirection();

        // 취소 예정이던 회원권의 남은 기간은 이어받지 않는다: 승인한 날부터 1년
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("APPROVED");
            json.assertThat().extractingPath("$.revocation").isNull();
            json.assertThat().extractingPath("$.renewal").isNull();
            json.assertThat().extractingPath("$.validUntil").isEqualTo(dbDate("CURDATE() + INTERVAL 1 YEAR"));
        });

        // 옛 회원권은 더는 지금 회원권이 아니라 취소도 되돌리기도 하지 않는다
        assertThat(post(admin, "/admin/memberships/" + old + "/revoke/undo"))
                .hasStatus3xxRedirection().flash().containsKey("error");
        // 옛 회원권의 효력일이 와도 새 회원권으로 주문을 받는다
        jdbc.update("UPDATE shopper_membership SET revoke_effective_on = CURDATE() WHERE id = ?", old);
        assertThat(availableOrders(shopper)).hasStatusOk();
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("APPROVED");
    }

    @Test
    void 취소_예정에_다시_낸_사진이_반려되면_취소는_예정대로_효력이_생긴다() {
        long shopper = insertUser("SHOPPER");
        long approval = insertApproved(shopper, "CURDATE() + INTERVAL 200 DAY");
        MockHttpSession admin = adminLogin();
        revoke(admin, approval, "카드 주인이 달라요");
        submit(shopper);
        assertThat(mvc.post().uri("/admin/memberships/" + latestMembershipId(shopper) + "/reject").session(admin)
                .param("_csrf", csrf(admin)).param("reason", "같은 사진이에요"))
                .hasStatus3xxRedirection();

        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("APPROVED");
            json.assertThat().extractingPath("$.revocation.reason").isEqualTo("카드 주인이 달라요");
            json.assertThat().extractingPath("$.renewal.status").isEqualTo("REJECTED");
            json.assertThat().extractingPath("$.canSubmit").isEqualTo(true);
        });

        jdbc.update("UPDATE shopper_membership SET revoke_effective_on = CURDATE() WHERE id = ?", approval);
        assertThat(availableOrders(shopper)).hasStatus(HttpStatus.FORBIDDEN);
        // 승인이 끝났으니 지금 상태는 마지막으로 낸 사진의 결과다
        assertThat(getStatus(shopper)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("REJECTED");
            json.assertThat().extractingPath("$.rejectReason").isEqualTo("같은 사진이에요");
        });
    }

    @Test
    void 승인된_회원권_목록은_유효한_것만_20건씩_나누고_취소_예정을_먼저_보여_준다() {
        MockHttpSession admin = adminLogin();
        long first = insertUser("SHOPPER");
        long firstApproval = insertApproved(first, "CURDATE() + INTERVAL 100 DAY");
        for (int i = 0; i < 24; i++) {
            insertApproved(insertUser("SHOPPER"), "CURDATE() + INTERVAL 100 DAY");
        }
        long expired = insertUser("SHOPPER");
        insertApproved(expired, "CURDATE() - INTERVAL 1 DAY");
        long gone = insertUser("SHOPPER");
        long goneApproval = insertApproved(gone, "CURDATE() + INTERVAL 100 DAY");
        jdbc.update("UPDATE shopper_membership SET revoke_reason = '끝', revoked_at = NOW(), "
                + "revoke_effective_on = CURDATE() WHERE id = ?", goneApproval);
        // 가장 먼저 승인한 건이라 맨 뒤쪽에 있어야 하지만, 취소 예정이라 첫 쪽 맨 위로 온다
        revoke(admin, firstApproval, "목록 맨 위로");

        String page1 = body(mvc.get().uri("/admin/memberships/approved").session(admin).exchange());
        assertThat(count(page1, "<tr>") - 1).as("첫 쪽의 행 수").isEqualTo(20);
        assertThat(page1).contains(email(first), "취소 예정", "목록 맨 위로", "/admin/memberships/approved?page=2")
                .doesNotContain("page=0");
        assertThat(page1.indexOf(email(first))).isLessThan(page1.indexOf("name=\"reason\""));

        // 모든 쪽을 넘겨 보면 유효한 회원권은 한 번씩만 나오고, 만료·취소된 것은 없다
        StringBuilder all = new StringBuilder(page1);
        int pages = 1;
        String page = page1;
        while (page.contains("/admin/memberships/approved?page=" + (pages + 1))) {
            pages++;
            assertThat(pages).as("다음 쪽이 끝나지 않는다").isLessThan(50);
            page = body(mvc.get().uri("/admin/memberships/approved?page=" + pages).session(admin).exchange());
            assertThat(page).contains("/admin/memberships/approved?page=" + (pages - 1));
            all.append(page);
        }
        assertThat(pages).isGreaterThanOrEqualTo(2);
        assertThat(count(all.toString(), email(first))).isEqualTo(1);
        assertThat(all.toString()).doesNotContain(email(expired), email(gone));

        // 쪽 번호가 0 이하이면 첫 쪽이다
        assertThat(body(mvc.get().uri("/admin/memberships/approved?page=-3").session(admin).exchange()))
                .contains(email(first));
    }

    // ---- 도우미 ----

    private MvcTestResult submit(long shopper) {
        MockMultipartFile image = new MockMultipartFile("image", "card.jpg", "image/jpeg", TestImages.jpeg());
        return mvc.post().uri("/api/shoppers/membership").multipart().file(image)
                .header("X-User-Id", shopper).header("X-User-Role", "SHOPPER").exchange();
    }

    private MvcTestResult getStatus(long shopper) {
        return shopperGet(shopper, "/api/shoppers/membership");
    }

    private MvcTestResult availableOrders(long shopper) {
        return shopperGet(shopper, "/api/shopper/orders/available");
    }

    private MvcTestResult shopperGet(long shopper, String uri) {
        return mvc.get().uri(uri).header("X-User-Id", shopper).header("X-User-Role", "SHOPPER").exchange();
    }

    private MvcTestResult shopperPost(long shopper, String uri) {
        return mvc.post().uri(uri).header("X-User-Id", shopper).header("X-User-Role", "SHOPPER").exchange();
    }

    private MvcTestResult post(MockHttpSession admin, String uri) {
        return mvc.post().uri(uri).session(admin).param("_csrf", csrf(admin)).exchange();
    }

    private MvcTestResult revoke(MockHttpSession admin, long membershipId, String reason) {
        MvcTestResult result = mvc.post().uri("/admin/memberships/" + membershipId + "/revoke").session(admin)
                .param("_csrf", csrf(admin)).param("reason", reason).exchange();
        assertThat(result).hasStatus3xxRedirection();
        return result;
    }

    /** 지금 새 주문 푸시를 받는 쇼퍼 id. */
    private List<Long> pushTargets() {
        return membershipMapper.selectApprovedShopperDevices().stream().map(PushDeviceDto::userId).toList();
    }

    /** 만료일을 직접 정한 승인 행을 넣는다. validUntil 은 DB 시계 기준 SQL 식이다. */
    private long insertApproved(long shopper, String validUntil) {
        jdbc.update("INSERT INTO shopper_membership (user_id, card_image_url, status, reviewed_at, valid_until) "
                + "VALUES (?, '/uploads/membership/none.jpg', 'APPROVED', NOW() - INTERVAL 30 DAY, " + validUntil + ")",
                shopper);
        return latestMembershipId(shopper);
    }

    private long insertOrder(String status, Long shopperId) {
        Map<String, Object> order = new HashMap<>();
        order.put("customer_id", 2);
        order.put("shopper_id", shopperId);
        order.put("store_id", 1);
        order.put("status", status);
        order.put("address", "대구광역시 북구 복현로 100 (가상 주소)");
        order.put("address_lat", new BigDecimal("35.8945000"));
        order.put("address_lng", new BigDecimal("128.6205000"));
        order.put("fee_rate", new BigDecimal("0.100"));
        order.put("item_amount", 24990);
        order.put("fee", 2500);
        order.put("delivery_fee", 3500);
        order.put("approved_amount", 30990);
        long orderId = new SimpleJdbcInsert(jdbc).withTableName("orders")
                .usingColumns(order.keySet().toArray(String[]::new)).usingGeneratedKeyColumns("id")
                .executeAndReturnKey(order).longValue();
        jdbc.update("INSERT INTO order_item (order_id, product_id, product_name, quantity, unit_price, status) "
                + "VALUES (?, 124, '테스트 상품', 1, 24990, ?)", orderId, "PAID".equals(status) ? "PICKED" : "PENDING");
        return orderId;
    }

    private String dbDate(String expression) {
        return jdbc.queryForObject("SELECT " + expression, LocalDate.class).toString();
    }

    private List<String> notificationTitles(long userId) {
        return jdbc.queryForList("SELECT title FROM notification WHERE user_id = ? ORDER BY id", String.class, userId);
    }

    private String email(long userId) {
        return jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, userId);
    }

    private static String body(MvcTestResult result) {
        assertThat(result).hasStatusOk();
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    private static int count(String text, String part) {
        return text.split(java.util.regex.Pattern.quote(part), -1).length - 1;
    }

    private Path photoFile(long membershipId) {
        String imageUrl = jdbc.queryForObject(
                "SELECT card_image_url FROM shopper_membership WHERE id = ?", String.class, membershipId);
        return uploadDir.resolve(imageUrl.substring("/uploads/".length()));
    }

    private MockHttpSession adminLogin() {
        long adminId = insertUser("ADMIN");
        MvcTestResult result = mvc.post().uri("/admin/login").param("email", email(adminId))
                .param("password", PASSWORD).exchange();
        assertThat(result).hasStatus3xxRedirection().hasRedirectedUrl("/admin/memberships");
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private static String csrf(MockHttpSession session) {
        return (String) session.getAttribute(AdminSessionInterceptor.CSRF_TOKEN);
    }

    private boolean loginApproved(long userId) {
        MvcTestResult result = mvc.post().uri("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email(userId) + "\",\"password\":\"" + PASSWORD + "\"}").exchange();
        assertThat(result).hasStatusOk();
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8)
                .contains("\"approved\":true");
    }

    private long latestMembershipId(long userId) {
        return jdbc.queryForObject("SELECT MAX(id) FROM shopper_membership WHERE user_id = ?", Long.class, userId);
    }

    private long insertUser(String role) {
        return new SimpleJdbcInsert(jdbc).withTableName("users")
                .usingColumns("email", "password_hash", "name", "phone", "role")
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(Map.of("email", role.toLowerCase() + "-" + System.nanoTime() + "@bigcart.test",
                        "password_hash", passwordEncoder.encode(PASSWORD), "name", "테스트" + role,
                        "phone", "010-0000-9999", "role", role))
                .longValue();
    }
}
