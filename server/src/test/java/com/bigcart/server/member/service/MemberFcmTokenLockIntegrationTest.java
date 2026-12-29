package com.bigcart.server.member.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.MySqlTestcontainersConfig;
import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.Role;
import com.bigcart.server.member.mapper.MemberMapper;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.mysql.MySQLContainer;

/**
 * FCM 토큰 등록이 다른 회원의 행을 잠가 두지 않는지 확인한다 (실제 MySQL).
 *
 * 같은 폰에서 계정을 바꿔 로그인하면 앞 계정의 토큰을 비운다. fcm_token 에 인덱스가 없어 users 를 id 순서로 모두 읽는데,
 * 앞 계정의 행을 다른 트랜잭션이 잠그고 있으면 등록은 그 행에서 기다린다. 그때 이미 읽고 지나온 회원(토큰이 다른 회원)의 행을
 * 잠근 채로 기다리는지 본다. 잠겨 있으면 그 회원의 주문·알림 저장이 등록이 끝날 때까지 기다린다.
 */
@SpringBootTest
@Import(MySqlTestcontainersConfig.class)
class MemberFcmTokenLockIntegrationTest {

    static final String PHONE_TOKEN = "fcm-token-of-the-shared-phone";
    /** 잠금을 기다리다 포기하는 MySQL 오류 번호(Lock wait timeout exceeded). */
    static final int LOCK_WAIT_TIMEOUT = 1205;

    @Autowired
    MemberService memberService;

    @Autowired
    MemberMapper memberMapper;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    @Autowired
    MySQLContainer mysql;

    /** id 순서대로: 토큰이 다른 회원, 이 폰을 쓰던 앞 계정, 지금 이 폰에서 로그인한 계정. */
    record Members(long bystander, long previousOwner, long current) {
    }

    @Test
    void 토큰_등록이_앞_계정의_행에서_기다리는_동안에도_읽고_지나온_다른_회원의_행은_잠겨_있지_않다() throws Exception {
        Members members = insertMembers();

        boolean lockable = bystanderLockableWhile(members, () ->
                memberService.updateFcmToken(new AuthUser(members.current(), Role.CUSTOMER), PHONE_TOKEN));

        assertThat(lockable).as("토큰이 다른 회원의 행을 다른 요청이 바로 잠글 수 있다").isTrue();
        // 기다리던 등록은 앞 계정의 잠금이 풀리면 끝까지 간다
        assertThat(fcmToken(members.current())).isEqualTo(PHONE_TOKEN);
        assertThat(fcmToken(members.previousOwner())).isNull();
        assertThat(fcmToken(members.bystander())).isEqualTo("another-phone");
    }

    /** 위 테스트가 무엇을 막는지 보이는 대조. 격리 수준만 다르고 같은 매퍼 SQL 이다. */
    @Test
    void 대조_기본_격리_수준에서_같은_SQL을_돌리면_읽고_지나온_회원의_행이_커밋까지_잠긴다() throws Exception {
        Members members = insertMembers();
        TransactionTemplate repeatableRead = new TransactionTemplate(transactionManager);
        repeatableRead.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);

        boolean lockable = bystanderLockableWhile(members, () -> repeatableRead.executeWithoutResult(status ->
                memberMapper.clearFcmTokenOfOthers(members.current(), PHONE_TOKEN)));

        assertThat(lockable).as("토큰이 다른 회원의 행까지 잠겨 다른 요청이 기다린다").isFalse();
    }

    /**
     * 앞 계정의 행을 다른 트랜잭션이 잠근 채로 registration 을 실행하고, 그것이 잠금을 기다리게 된 뒤에
     * 토큰이 다른 회원의 행을 잠가 본다. 끝나면 앞 계정의 잠금을 풀고 registration 이 끝나기를 기다린다.
     */
    private boolean bystanderLockableWhile(Members members, Runnable registration) throws Exception {
        try (Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            CompletableFuture<Void> registering = null;
            try (Statement lock = holder.createStatement()) {
                lock.executeQuery("SELECT id FROM users WHERE id = " + members.previousOwner() + " FOR UPDATE");
                registering = CompletableFuture.runAsync(registration);
                awaitLockWait();
                return canLock(members.bystander());
            } finally {
                holder.rollback();
                if (registering != null) {
                    registering.get(20, TimeUnit.SECONDS);
                }
            }
        }
    }

    /** 잠금을 기다리는 트랜잭션이 생길 때까지 기다린다. */
    private void awaitLockWait() throws InterruptedException {
        JdbcTemplate root = new JdbcTemplate(new DriverManagerDataSource(mysql.getJdbcUrl(), "root", mysql.getPassword()));
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (root.queryForObject("SELECT COUNT(*) FROM performance_schema.data_lock_waits", Integer.class) == 0) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("토큰 등록이 10초 안에 앞 계정의 행 잠금을 기다리지 않았다");
            }
            Thread.sleep(20);
        }
    }

    /** 다른 요청이 이 회원의 행을 잠글 수 있는지. 2초 기다려도 못 잠그면 false. 풀에 돌려주지 않는 연결을 써서 설정이 남지 않는다. */
    private boolean canLock(long userId) throws SQLException {
        DataSource single = new DriverManagerDataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword());
        try (Connection probe = single.getConnection(); Statement statement = probe.createStatement()) {
            probe.setAutoCommit(false);
            statement.execute("SET SESSION innodb_lock_wait_timeout = 2");
            try {
                statement.executeQuery("SELECT id FROM users WHERE id = " + userId + " FOR UPDATE");
                return true;
            } catch (SQLException e) {
                if (e.getErrorCode() == LOCK_WAIT_TIMEOUT) {
                    return false;
                }
                throw e;
            } finally {
                probe.rollback();
            }
        }
    }

    private Members insertMembers() {
        long bystander = insertMember("another-phone");
        long previousOwner = insertMember(PHONE_TOKEN);
        long current = insertMember(null);
        assertThat(bystander).isLessThan(previousOwner);
        assertThat(previousOwner).isLessThan(current);
        return new Members(bystander, previousOwner, current);
    }

    private long insertMember(String fcmToken) {
        long id = new SimpleJdbcInsert(jdbc).withTableName("users")
                .usingColumns("email", "password_hash", "name", "phone", "role")
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(Map.of("email", "fcm-" + System.nanoTime() + "@bigcart.test",
                        "password_hash", "x", "name", "토큰테스트", "phone", "010-0000-9999", "role", "CUSTOMER"))
                .longValue();
        jdbc.update("UPDATE users SET fcm_token = ? WHERE id = ?", fcmToken, id);
        return id;
    }

    private String fcmToken(long userId) {
        return jdbc.queryForObject("SELECT fcm_token FROM users WHERE id = ?", String.class, userId);
    }
}
