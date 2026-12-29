package com.bigcart.server.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.TestImages;
import com.bigcart.server.auth.service.VerificationCodeSender;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 회원 탈퇴 API 통합 테스트 (실제 MySQL, 임시 업로드 폴더).
 * 탈퇴하는 회원은 테스트마다 새로 가입시키고 로그인 토큰으로 요청한다. 다른 사람의 화면은 개발용 헤더로 본다.
 * 시드: 매장 1 = 코스트코 대구점, 고객 2 = 김민지, 승인 쇼퍼 3 = 이쇼퍼, 상품 124 = 신라면.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlTestcontainersConfig.class)
class WithdrawalApiIntegrationTest {

    static final String PASSWORD = "password123";
    static final long SEED_CUSTOMER = 2;
    static final long SEED_SHOPPER = 3;
    static final String ORDER_BODY = "{\"storeId\":1,\"receiveType\":\"DELIVERY\","
            + "\"items\":[{\"productId\":124,\"quantity\":1}],"
            + "\"address\":\"대구광역시 북구 복현로 100\",\"latitude\":35.8945,\"longitude\":128.6205}";
    static final AtomicInteger SEQUENCE = new AtomicInteger();
    static Path uploadDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        registry.add("bigcart.auth.dev-header-enabled", () -> "true");
        uploadDir = Files.createTempDirectory("bigcart-uploads");
        registry.add("bigcart.upload-dir", uploadDir::toString);
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    @Autowired
    MySQLContainer mysql;

    /** 메일 대신 인증번호를 가로챈다. */
    @MockitoBean
    VerificationCodeSender verificationCodeSender;

    /** 방금 가입해 로그인한 회원. */
    record Member(long id, String email, String name, String phone, String nickname, String token) {
    }

    // ---- 지워지는 것과 남는 것 ----

    @Test
    void 탈퇴하면_개인정보와_배송지_장바구니_찜_알림이_지워지고_로그인_토큰을_더는_쓸_수_없다() throws Exception {
        Member member = signUpAndLogin("CUSTOMER");
        String imageUrl = uploadProfileImage(member);
        jdbc.update("UPDATE users SET fcm_token = 'fcm-of-the-leaving-phone' WHERE id = ?", member.id());
        jdbc.update("INSERT INTO user_address (user_id, label, zonecode, road_address, is_default) "
                + "VALUES (?, '집', '41566', '대구광역시 북구 복현로 100', TRUE)", member.id());
        jdbc.update("INSERT INTO cart_item (user_id, product_id, quantity) VALUES (?, 124, 2)", member.id());
        jdbc.update("INSERT INTO wishlist (user_id, product_id) VALUES (?, 124)", member.id());
        jdbc.update("INSERT INTO notification (user_id, type, title, body) "
                + "VALUES (?, 'STATUS_CHANGED', '주문 알림', '배달이 끝났어요')", member.id());
        assertThat(file(imageUrl)).exists();

        assertThat(withdraw(member, PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);

        Map<String, Object> row = jdbc.queryForMap("SELECT email, name, nickname, phone, password_hash, "
                + "profile_image_url, fcm_token, token_version, role, withdrawn_at FROM users WHERE id = ?", member.id());
        assertThat(row).containsEntry("email", "withdrawn-" + member.id()).containsEntry("name", "탈퇴한 회원")
                .containsEntry("nickname", null).containsEntry("phone", "").containsEntry("password_hash", "WITHDRAWN")
                .containsEntry("profile_image_url", null).containsEntry("fcm_token", null)
                .containsEntry("token_version", 1).containsEntry("role", "CUSTOMER");
        assertThat(row.get("withdrawn_at")).isNotNull();
        for (String table : List.of("user_address", "cart_item", "wishlist", "notification")) {
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE user_id = ?", Integer.class,
                    member.id())).as(table).isZero();
        }
        assertThat(file(imageUrl)).doesNotExist();

        // 탈퇴 전에 받은 로그인 토큰으로는 아무것도 할 수 없다. 탈퇴를 다시 보내도 같다
        assertThat(me(member)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(withdraw(member, PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void 탈퇴한_계정은_로그인_아이디_찾기_비밀번호_재설정에서_없는_계정과_같고_같은_이메일로_다시_가입할_수_있다() throws Exception {
        Member member = signUpAndLogin("CUSTOMER");
        assertThat(withdraw(member, PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(login(member.email(), PASSWORD))
                .hasStatus(HttpStatus.UNAUTHORIZED).bodyJson().extractingPath("$.code").isEqualTo("INVALID_CREDENTIALS");
        // 탈퇴한 행에 남긴 이메일·비밀번호 자리 값으로도 들어올 수 없다
        assertThat(login("withdrawn-" + member.id(), "WITHDRAWN"))
                .hasStatus(HttpStatus.UNAUTHORIZED).bodyJson().extractingPath("$.code").isEqualTo("INVALID_CREDENTIALS");
        assertThat(postFrom("203.0.113.31", "/api/auth/find-email",
                "{\"name\":\"" + member.name() + "\",\"phone\":\"" + member.phone() + "\"}"))
                .hasStatus(HttpStatus.NOT_FOUND).bodyJson().extractingPath("$.code").isEqualTo("MEMBER_NOT_FOUND");
        assertThat(requestResetCode(member.email(), member.name()))
                .hasStatus(HttpStatus.NOT_FOUND).bodyJson().extractingPath("$.code").isEqualTo("MEMBER_NOT_FOUND");
        assertThat(requestResetCode("withdrawn-" + member.id(), "탈퇴한 회원"))
                .hasStatus(HttpStatus.NOT_FOUND).bodyJson().extractingPath("$.code").isEqualTo("MEMBER_NOT_FOUND");
        verify(verificationCodeSender, never()).send(anyString(), anyString());

        // 같은 이메일로 다시 가입하면 새 회원이다. 탈퇴한 행은 그대로 남는다
        assertThat(signUp(member.email(), "다시가입", "010-4444-0001", "CUSTOMER", null)).hasStatus(HttpStatus.CREATED);
        assertThat(login(member.email(), PASSWORD)).hasStatusOk();
        assertThat(jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, member.email()))
                .isNotEqualTo(member.id());
        assertThat(withdrawnAt(member)).isNotNull();
    }

    @Test
    void 재설정_토큰을_받은_뒤에_탈퇴하면_그_토큰으로_비밀번호를_바꿀_수_없다() throws Exception {
        Member member = signUpAndLogin("CUSTOMER");
        assertThat(requestResetCode(member.email(), member.name())).hasStatusOk();
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(verificationCodeSender).send(eq(member.email()), code.capture());
        MvcTestResult verified = post("/api/auth/password-reset/verify",
                "{\"email\":\"" + member.email() + "\",\"code\":\"" + code.getValue() + "\"}");
        assertThat(verified).hasStatusOk();
        String resetToken = JsonPath.read(body(verified), "$.resetToken");

        assertThat(withdraw(member, PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(post("/api/auth/password-reset",
                "{\"resetToken\":\"" + resetToken + "\",\"newPassword\":\"newpassword456\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("VERIFICATION_CODE_EXPIRED");
        assertThat(jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, member.id()))
                .isEqualTo("WITHDRAWN");
    }

    // ---- 비밀번호 확인 ----

    @Test
    void 비밀번호가_틀리면_INVALID_PASSWORD이고_로그인은_그대로이며_로그인_시도와_합쳐_5번_넘게_틀리면_TOO_MANY_REQUESTS다()
            throws Exception {
        Member member = signUpAndLogin("CUSTOMER");
        String home = "203.0.113.21";

        for (int i = 0; i < 3; i++) {
            assertThat(postFrom(home, "/api/auth/login",
                    "{\"email\":\"" + member.email() + "\",\"password\":\"wrong-password\"}"))
                    .hasStatus(HttpStatus.UNAUTHORIZED);
        }
        for (int i = 0; i < 2; i++) {
            assertThat(withdrawFrom(home, member, "wrong-password"))
                    .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("INVALID_PASSWORD");
        }
        // 앱은 토큰을 붙인 요청의 401 을 로그인 만료로 본다. 비밀번호를 틀렸다고 로그인이 풀리지 않는다
        assertThat(me(member)).hasStatusOk();

        // 같은 주소에서는 맞는 비밀번호로도 10분 동안 탈퇴할 수 없다
        assertThat(withdrawFrom(home, member, PASSWORD))
                .hasStatus(HttpStatus.TOO_MANY_REQUESTS).bodyJson().extractingPath("$.code").isEqualTo("TOO_MANY_REQUESTS");
        assertThat(withdrawnAt(member)).isNull();

        assertThat(withdrawFrom("203.0.113.22", member, PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void 비밀번호를_보내지_않으면_INVALID_INPUT이고_로그인하지_않으면_UNAUTHORIZED다() throws Exception {
        Member member = signUpAndLogin("CUSTOMER");

        assertThat(mvc.post().uri("/api/auth/withdraw").header("Authorization", "Bearer " + member.token())
                .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\" \"}"))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT");
        assertThat(post("/api/auth/withdraw", "{\"password\":\"" + PASSWORD + "\"}"))
                .hasStatus(HttpStatus.UNAUTHORIZED).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        assertThat(withdrawnAt(member)).isNull();
    }

    @Test
    void 관리자_계정은_이_API로_탈퇴할_수_없다() {
        jdbc.update("INSERT INTO users (email, password_hash, name, phone, role) "
                + "VALUES ('withdraw-admin@bigcart.test', 'x', '관리자', '010-0000-0000', 'ADMIN')");
        long admin = jdbc.queryForObject("SELECT id FROM users WHERE email = 'withdraw-admin@bigcart.test'", Long.class);

        assertThat(mvc.post().uri("/api/auth/withdraw").header("X-User-Id", admin).header("X-User-Role", "ADMIN")
                .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"x\"}"))
                .hasStatus(HttpStatus.FORBIDDEN).bodyJson().extractingPath("$.code").isEqualTo("FORBIDDEN");

        assertThat(jdbc.queryForMap("SELECT email, withdrawn_at FROM users WHERE id = ?", admin))
                .containsEntry("email", "withdraw-admin@bigcart.test").containsEntry("withdrawn_at", null);
    }

    // ---- 진행 중인 일이 있으면 막는다 ----

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"PLACED", "ASSIGNED", "SHOPPING", "PAID", "DELIVERING"})
    void 끝나지_않은_주문이_있는_고객은_WITHDRAWAL_BLOCKED이고_아무것도_지워지지_않는다(String status) throws Exception {
        Member customer = signUpAndLogin("CUSTOMER");
        long orderId = createOrder(customer.id());
        jdbc.update("UPDATE orders SET status = ?, shopper_id = ? WHERE id = ?",
                status, "PLACED".equals(status) ? null : SEED_SHOPPER, orderId);
        jdbc.update("INSERT INTO cart_item (user_id, product_id, quantity) VALUES (?, 124, 2)", customer.id());

        assertThat(withdraw(customer, PASSWORD)).hasStatus(HttpStatus.CONFLICT).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.code").isEqualTo("WITHDRAWAL_BLOCKED");
            json.assertThat().extractingPath("$.message").asString().contains("끝나지 않은 주문");
        });

        assertThat(withdrawnAt(customer)).isNull();
        assertThat(me(customer)).hasStatusOk().bodyJson().extractingPath("$.email").isEqualTo(customer.email());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cart_item WHERE user_id = ?", Integer.class, customer.id()))
                .isEqualTo(1);
    }

    @Test
    void 주문이_취소됐거나_수령이_끝났으면_탈퇴할_수_있고_주문_기록은_남는다() throws Exception {
        Member customer = signUpAndLogin("CUSTOMER");
        long canceled = createOrder(customer.id());
        assertThat(mvc.post().uri("/api/orders/" + canceled + "/cancel")
                .header("X-User-Id", customer.id()).header("X-User-Role", "CUSTOMER")).hasStatusOk();
        long completed = createOrder(customer.id());
        jdbc.update("UPDATE orders SET status = 'COMPLETED', shopper_id = ? WHERE id = ?", SEED_SHOPPER, completed);

        assertThat(withdraw(customer, PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(jdbc.queryForList("SELECT address FROM orders WHERE customer_id = ? ORDER BY id", String.class,
                customer.id())).containsExactly("대구광역시 북구 복현로 100", "대구광역시 북구 복현로 100");
    }

    @Test
    void 맡은_주문이_끝나지_않은_쇼퍼는_WITHDRAWAL_BLOCKED이고_배달을_마치면_탈퇴할_수_있다() throws Exception {
        Member shopper = signUpAndLogin("SHOPPER");
        long orderId = createOrder(SEED_CUSTOMER);
        jdbc.update("UPDATE orders SET status = 'DELIVERING', shopper_id = ? WHERE id = ?", shopper.id(), orderId);

        assertThat(withdraw(shopper, PASSWORD)).hasStatus(HttpStatus.CONFLICT).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.code").isEqualTo("WITHDRAWAL_BLOCKED");
            json.assertThat().extractingPath("$.message").asString().contains("맡은 주문");
        });
        assertThat(withdrawnAt(shopper)).isNull();

        jdbc.update("UPDATE orders SET status = 'COMPLETED' WHERE id = ?", orderId);
        assertThat(withdraw(shopper, PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);

        // 고객의 주문 상세에는 담당 쇼퍼가 "탈퇴한 회원"으로 보인다
        assertThat(mvc.get().uri("/api/orders/" + orderId)
                .header("X-User-Id", SEED_CUSTOMER).header("X-User-Role", "CUSTOMER"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.shopperName").isEqualTo("탈퇴한 회원");
                    json.assertThat().extractingPath("$.shopperPhone").isNull();
                });
    }

    @Test
    void 모집_중인_소분_방의_방장은_주문이_없어도_WITHDRAWAL_BLOCKED이고_방이_닫히면_탈퇴할_수_있다() throws Exception {
        // 방장은 참여하지 않고 방만 열어 둘 수 있다. 참여한 사람은 접수된 주문이 있어 주문 쪽 확인에 걸린다
        Member host = signUpAndLogin("CUSTOMER");
        jdbc.update("INSERT INTO split_room (store_id, host_id, title, status, delivery_date, closes_at) "
                + "VALUES (1, ?, '라면 나눠요', 'OPEN', '2027-01-02', '2027-01-02 00:00:00')", host.id());

        assertThat(withdraw(host, PASSWORD)).hasStatus(HttpStatus.CONFLICT).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.code").isEqualTo("WITHDRAWAL_BLOCKED");
            json.assertThat().extractingPath("$.message").asString().contains("소분 방");
        });
        assertThat(withdrawnAt(host)).isNull();

        jdbc.update("UPDATE split_room SET status = 'CANCELED' WHERE host_id = ?", host.id());
        assertThat(withdraw(host, PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);
    }

    // ---- 다른 사람의 화면 ----

    @Test
    void 탈퇴한_고객은_후기와_쇼퍼_화면에_탈퇴한_회원으로_보이고_후기는_남는다() throws Exception {
        Member customer = signUpAndLogin("CUSTOMER");
        long orderId = createOrder(customer.id());
        jdbc.update("UPDATE orders SET status = 'COMPLETED', shopper_id = ? WHERE id = ?", SEED_SHOPPER, orderId);
        long itemId = jdbc.queryForObject("SELECT id FROM order_item WHERE order_id = ?", Long.class, orderId);
        String review = "탈퇴 전에 쓴 후기 " + customer.id();
        jdbc.update("INSERT INTO review (user_id, product_id, order_item_id, rating, content) VALUES (?, 124, ?, 5, ?)",
                customer.id(), itemId, review);
        String authorOfReview = "$.content[?(@.content == '" + review + "')].authorNickname";
        assertThat(mvc.get().uri("/api/products/124/reviews"))
                .hasStatusOk().bodyJson().extractingPath(authorOfReview).asArray().containsExactly(customer.nickname());

        assertThat(withdraw(customer, PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(mvc.get().uri("/api/products/124/reviews"))
                .hasStatusOk().bodyJson().extractingPath(authorOfReview).asArray().containsExactly("탈퇴한 회원");
        assertThat(mvc.get().uri("/api/shopper/orders/" + orderId)
                .header("X-User-Id", SEED_SHOPPER).header("X-User-Role", "SHOPPER"))
                .hasStatusOk().bodyJson().extractingPath("$.customerName").isEqualTo("탈퇴한 회원");
    }

    // ---- 탈퇴와 겹친 요청 ----

    @Test
    void 로그인_확인을_지난_뒤에_탈퇴한_회원은_주문도_방_만들기도_배송지_추가도_주문_수락도_할_수_없다() throws Exception {
        // 개발용 헤더는 토큰 버전을 확인하지 않는다. 로그인 확인을 지난 직후에 탈퇴가 끝난 요청과 같은 상황이다.
        Member customer = signUpAndLogin("CUSTOMER");
        assertThat(withdraw(customer, PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(postAs(customer.id(), "CUSTOMER", "/api/orders", ORDER_BODY))
                .hasStatus(HttpStatus.UNAUTHORIZED).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        assertThat(postAs(customer.id(), "CUSTOMER", "/api/split-rooms",
                "{\"title\":\"라면 나눠요\",\"storeId\":1,\"productIds\":[124]}"))
                .hasStatus(HttpStatus.UNAUTHORIZED).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        assertThat(postAs(customer.id(), "CUSTOMER", "/api/addresses",
                "{\"label\":\"집\",\"zonecode\":\"41566\",\"roadAddress\":\"대구광역시 북구 복현로 100\",\"detail\":\"101동\"}"))
                .hasStatus(HttpStatus.UNAUTHORIZED).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE customer_id = ?", Integer.class, customer.id()))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM split_room WHERE host_id = ?", Integer.class, customer.id()))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_address WHERE user_id = ?", Integer.class,
                customer.id())).isZero();

        Member shopper = signUpAndLogin("SHOPPER");
        jdbc.update("INSERT INTO shopper_membership (user_id, card_image_url, status, reviewed_at) "
                + "VALUES (?, '/x.jpg', 'APPROVED', NOW())", shopper.id());
        assertThat(withdraw(shopper, PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);
        long orderId = createOrder(SEED_CUSTOMER);

        assertThat(postAs(shopper.id(), "SHOPPER", "/api/shopper/orders/" + orderId + "/accept", null))
                .hasStatus(HttpStatus.UNAUTHORIZED).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        assertThat(jdbc.queryForMap("SELECT status, shopper_id FROM orders WHERE id = ?", orderId))
                .containsEntry("status", "PLACED").containsEntry("shopper_id", null);
    }

    @Test
    void 탈퇴가_회원_행_잠금을_기다리는_동안_들어온_주문도_보고_막는다() throws Exception {
        Member customer = signUpAndLogin("CUSTOMER");
        CompletableFuture<MvcTestResult> withdrawing;
        try (Connection ordering = dataSource.getConnection()) {
            ordering.setAutoCommit(false);
            try (Statement statement = ordering.createStatement()) {
                // 주문 저장이 저장 직전에 회원 행에 거는 잠금과 같다
                statement.executeQuery("SELECT id FROM users WHERE id = " + customer.id()
                        + " AND withdrawn_at IS NULL FOR SHARE");
                withdrawing = CompletableFuture.supplyAsync(() -> withdraw(customer, PASSWORD));
                awaitLockWait();
                statement.executeUpdate("INSERT INTO orders (customer_id, store_id, address, address_lat, address_lng, "
                        + "fee_rate, item_amount, fee, delivery_fee, approved_amount) VALUES (" + customer.id()
                        + ", 1, '대구광역시 북구 복현로 100', 35.8945, 128.6205, 0.100, 24990, 2500, 3500, 30990)");
                ordering.commit();
            } catch (Exception e) {
                ordering.rollback();
                throw e;
            }
        }

        assertThat(withdrawing.get(20, TimeUnit.SECONDS))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("WITHDRAWAL_BLOCKED");
        assertThat(withdrawnAt(customer)).isNull();
    }

    @Test
    void 비밀번호를_확인한_뒤_잠그기_전에_비밀번호가_바뀌었으면_탈퇴하지_않는다() throws Exception {
        Member member = signUpAndLogin("CUSTOMER");
        CompletableFuture<MvcTestResult> withdrawing;
        try (Connection resetting = dataSource.getConnection()) {
            resetting.setAutoCommit(false);
            try (Statement statement = resetting.createStatement()) {
                statement.executeQuery("SELECT id FROM users WHERE id = " + member.id() + " FOR UPDATE");
                withdrawing = CompletableFuture.supplyAsync(() -> withdraw(member, PASSWORD));
                awaitLockWait();
                // 비밀번호 재설정이 하는 일: 해시를 바꾸고 토큰 버전을 올린다
                statement.executeUpdate("UPDATE users SET password_hash = 'changed-meanwhile', "
                        + "token_version = token_version + 1 WHERE id = " + member.id());
                resetting.commit();
            } catch (Exception e) {
                resetting.rollback();
                throw e;
            }
        }

        assertThat(withdrawing.get(20, TimeUnit.SECONDS))
                .hasStatus(HttpStatus.UNAUTHORIZED).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        assertThat(jdbc.queryForMap("SELECT email, password_hash, withdrawn_at FROM users WHERE id = ?", member.id()))
                .containsEntry("email", member.email()).containsEntry("password_hash", "changed-meanwhile")
                .containsEntry("withdrawn_at", null);
    }

    // ---- 도우미 ----

    private Member signUpAndLogin(String role) throws Exception {
        int n = SEQUENCE.incrementAndGet();
        String email = "withdraw" + n + "@bigcart.test";
        String name = "탈퇴테스트" + n;
        String phone = String.format("010-55%02d-%04d", n, n);
        String nickname = "탈퇴닉" + n;
        assertThat(signUp(email, name, phone, role, nickname)).hasStatus(HttpStatus.CREATED);
        MvcTestResult loggedIn = login(email, PASSWORD);
        assertThat(loggedIn).hasStatusOk();
        long id = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
        return new Member(id, email, name, phone, nickname, JsonPath.read(body(loggedIn), "$.accessToken"));
    }

    private MvcTestResult signUp(String email, String name, String phone, String role, String nickname) {
        String nicknameJson = nickname == null ? "" : ",\"nickname\":\"" + nickname + "\"";
        return post("/api/auth/signup", "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\",\"name\":\"" + name
                + "\",\"phone\":\"" + phone + "\",\"role\":\"" + role + "\"" + nicknameJson + "}");
    }

    private MvcTestResult login(String email, String password) {
        return post("/api/auth/login", "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
    }

    private MvcTestResult requestResetCode(String email, String name) {
        return post("/api/auth/password-reset/code", "{\"email\":\"" + email + "\",\"name\":\"" + name + "\"}");
    }

    private MvcTestResult withdraw(Member member, String password) {
        return withdrawFrom("127.0.0.1", member, password);
    }

    private MvcTestResult withdrawFrom(String clientIp, Member member, String password) {
        return mvc.post().uri("/api/auth/withdraw").header("Authorization", "Bearer " + member.token())
                .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"" + password + "\"}")
                .with(request -> {
                    request.setRemoteAddr(clientIp);
                    return request;
                })
                .exchange();
    }

    private MvcTestResult me(Member member) {
        return mvc.get().uri("/api/members/me").header("Authorization", "Bearer " + member.token()).exchange();
    }

    private MvcTestResult post(String uri, String json) {
        return mvc.post().uri(uri).contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MvcTestResult postFrom(String clientIp, String uri, String json) {
        return mvc.post().uri(uri).contentType(MediaType.APPLICATION_JSON).content(json)
                .with(request -> {
                    request.setRemoteAddr(clientIp);
                    return request;
                })
                .exchange();
    }

    /** 개발용 헤더로 보낸다. body 가 null 이면 본문 없이 보낸다. */
    private MvcTestResult postAs(long userId, String role, String uri, String body) {
        var request = mvc.post().uri(uri).header("X-User-Id", userId).header("X-User-Role", role);
        return body == null ? request.exchange() : request.contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    /** 고객이 신라면 하나를 주문한다(접수 상태). */
    private long createOrder(long customerId) throws Exception {
        MvcTestResult created = postAs(customerId, "CUSTOMER", "/api/orders", ORDER_BODY);
        assertThat(created).hasStatusOk();
        return Long.parseLong(body(created).replaceAll("\\D+", ""));
    }

    private String uploadProfileImage(Member member) throws Exception {
        MvcTestResult uploaded = mvc.perform(MockMvcRequestBuilders
                .multipart(HttpMethod.PUT, "/api/members/me/profile-image")
                .file(new MockMultipartFile("image", "me.jpg", "image/jpeg", TestImages.jpeg()))
                .header("Authorization", "Bearer " + member.token()));
        assertThat(uploaded).hasStatusOk();
        return JsonPath.read(body(uploaded), "$.profileImageUrl");
    }

    private Object withdrawnAt(Member member) {
        return jdbc.queryForMap("SELECT withdrawn_at FROM users WHERE id = ?", member.id()).get("withdrawn_at");
    }

    /** 잠금을 기다리는 트랜잭션이 생길 때까지 기다린다. */
    private void awaitLockWait() throws InterruptedException {
        JdbcTemplate root = new JdbcTemplate(new DriverManagerDataSource(mysql.getJdbcUrl(), "root", mysql.getPassword()));
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (root.queryForObject("SELECT COUNT(*) FROM performance_schema.data_lock_waits", Integer.class) == 0) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("탈퇴 요청이 10초 안에 회원 행 잠금을 기다리지 않았다");
            }
            Thread.sleep(20);
        }
    }

    private static String body(MvcTestResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    /** /uploads/profile/파일명 이 실제로 저장된 파일. */
    private static Path file(String imageUrl) {
        return uploadDir.resolve(imageUrl.substring("/uploads/".length()));
    }
}
