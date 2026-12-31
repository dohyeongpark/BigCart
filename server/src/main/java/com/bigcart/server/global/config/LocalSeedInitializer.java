package com.bigcart.server.global.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;

/**
 * local 프로필에서만, Flyway 가 스키마를 맞춘 뒤 시드 SQL 을 넣는다.
 * {@code users} 에 행이 있으면 이미 시드된 DB 로 보고 건너뛴다.
 * 시드 파일은 저장소의 {@code server/db-seed/} 에 있고 jar 에는 넣지 않는다.
 * 상품 설명 시드에는 문자열 안의 세미콜론이 있어 문장 단위로 나누지 않고 파일 전체를 실행한다.
 */
@Component
@Profile("local")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class LocalSeedInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(LocalSeedInitializer.class);

    static final List<String> SEED_FILES = List.of(
            "02_seed_base.sql",
            "03_seed_product.sql",
            "04_seed_review.sql",
            "05_seed_order.sql",
            "06_seed_product_detail.sql");

    private final JdbcTemplate jdbc;
    private final String seedDir;
    private final String url;
    private final String username;
    private final String password;

    public LocalSeedInitializer(DataSource dataSource,
                                @Value("${bigcart.seed-dir:db-seed}") String seedDir,
                                @Value("${spring.datasource.url}") String url,
                                @Value("${spring.datasource.username}") String username,
                                @Value("${spring.datasource.password}") String password) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.seedDir = seedDir;
        this.url = url;
        this.username = username;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        Integer users = jdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class);
        if (users != null && users > 0) {
            return;
        }
        Path dir = resolveSeedDir();
        try (Connection connection = DriverManager.getConnection(withMultiQueries(url), username, password);
                Statement statement = connection.createStatement()) {
            for (String name : SEED_FILES) {
                Path file = dir.resolve(name);
                if (!Files.isRegularFile(file)) {
                    throw new IllegalStateException("시드 파일이 없습니다: " + file.toAbsolutePath());
                }
                statement.execute(Files.readString(file, StandardCharsets.UTF_8));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("로컬 시드 SQL 을 넣지 못했습니다", e);
        } catch (IOException e) {
            throw new IllegalStateException("로컬 시드 SQL 을 읽지 못했습니다", e);
        }
        log.info("로컬 시드 SQL 을 넣었습니다: {}", dir.toAbsolutePath());
    }

    private static String withMultiQueries(String url) {
        if (url.contains("allowMultiQueries=")) {
            return url;
        }
        return url + (url.contains("?") ? "&" : "?") + "allowMultiQueries=true";
    }

    private Path resolveSeedDir() {
        Path configured = Path.of(seedDir);
        if (Files.isDirectory(configured)) {
            return configured;
        }
        Path fromRepoRoot = Path.of("server").resolve(seedDir);
        if (Files.isDirectory(fromRepoRoot)) {
            return fromRepoRoot;
        }
        throw new IllegalStateException("시드 폴더를 찾지 못했습니다: " + configured.toAbsolutePath()
                + " (server/ 에서 실행하거나 bigcart.seed-dir 을 지정하세요)");
    }
}
