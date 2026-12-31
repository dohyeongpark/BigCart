package com.bigcart.server;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.List;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

/**
 * Flyway 가 빈 DB 에 현재 스키마를 만들고, 이미 테이블이 있는 DB 는 다시 만들지 않고 기준만 잡는지 확인한다.
 * 운영 DB 에는 붙지 않는다. Testcontainers MySQL 의 별도 DB 만 쓴다.
 */
class FlywaySchemaMigrationTest {

    private static final String FRESH = "bigcart_flyway_fresh";
    private static final String LEGACY = "bigcart_flyway_legacy";
    private static final String BASELINE = "bigcart_flyway_baseline";

    @BeforeAll
    static void 비교용_DB를_만든다() {
        TestMySql.executeAsRoot(
                "DROP DATABASE IF EXISTS `" + FRESH + "`",
                "DROP DATABASE IF EXISTS `" + LEGACY + "`",
                "DROP DATABASE IF EXISTS `" + BASELINE + "`",
                "CREATE DATABASE `" + FRESH + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci",
                "CREATE DATABASE `" + LEGACY + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci",
                "CREATE DATABASE `" + BASELINE + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
    }

    @AfterAll
    static void 비교용_DB를_지운다() {
        TestMySql.dropDatabase(FRESH);
        TestMySql.dropDatabase(LEGACY);
        TestMySql.dropDatabase(BASELINE);
    }

    @Test
    void 빈_DB에_Flyway를_적용하면_예전_전체_스키마와_같다() throws Exception {
        migrate(FRESH, false);
        applyLegacySchema(LEGACY);

        JdbcTemplate fresh = jdbc(FRESH);
        JdbcTemplate legacy = jdbc(LEGACY);
        List<String> tables = tableNames(fresh, FRESH);
        assertThat(tables).contains("users", "orders", "notification", "review_report");
        assertThat(tableNames(legacy, LEGACY)).isEqualTo(tables);
        for (String table : tables) {
            assertThat(createStatement(fresh, table)).as(table).isEqualTo(createStatement(legacy, table));
        }
        assertThat(historyVersions(fresh)).containsExactly("1");
    }

    @Test
    void 이미_스키마가_있는_DB는_baseline만_하고_테이블을_바꾸지_않는다() throws Exception {
        applyLegacySchema(BASELINE);
        JdbcTemplate jdbc = jdbc(BASELINE);
        List<String> tables = tableNames(jdbc, BASELINE);
        List<String> before = tables.stream().map(table -> createStatement(jdbc, table)).toList();
        long usersBefore = jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class);

        MigrateResult result = migrate(BASELINE, true);

        assertThat(result.migrationsExecuted).isZero();
        assertThat(tableNames(jdbc, BASELINE)).isEqualTo(tables);
        List<String> after = tables.stream().map(table -> createStatement(jdbc, table)).toList();
        assertThat(after).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class)).isEqualTo(usersBefore);
        assertThat(jdbc.queryForList(
                "SELECT version FROM flyway_schema_history ORDER BY installed_rank", String.class))
                .containsExactly("1");
        assertThat(jdbc.queryForObject(
                "SELECT type FROM flyway_schema_history WHERE version = '1'", String.class))
                .isEqualTo("BASELINE");
    }

    @Test
    void 이미_적용한_마이그레이션은_다시_실행해도_그대로다() {
        migrate(FRESH, false);
        MigrateResult second = migrate(FRESH, true);
        assertThat(second.migrationsExecuted).isZero();
        assertThat(historyVersions(jdbc(FRESH))).containsExactly("1");
    }

    private static MigrateResult migrate(String database, boolean baselineOnMigrate) {
        Flyway flyway = Flyway.configure()
                .dataSource(TestMySql.jdbcUrl(database), "root", TestMySql.rootPassword())
                .locations("classpath:db/migration")
                .baselineOnMigrate(baselineOnMigrate)
                .baselineVersion("1")
                .baselineDescription("existing schema before Flyway")
                .load();
        return flyway.migrate();
    }

    private static void applyLegacySchema(String database) throws Exception {
        Path schema = Path.of("db-archive/01_schema.sql");
        String sql = Files.readString(schema, StandardCharsets.UTF_8)
                .replace("CREATE DATABASE IF NOT EXISTS bigcart", "CREATE DATABASE IF NOT EXISTS `" + database + "`")
                .replace("USE bigcart;", "USE `" + database + "`;");
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                TestMySql.jdbcUrl(database), "root", TestMySql.rootPassword());
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection,
                    new EncodedResource(new ByteArrayResource(sql.getBytes(StandardCharsets.UTF_8)),
                            StandardCharsets.UTF_8));
        }
    }

    private static JdbcTemplate jdbc(String database) {
        return new JdbcTemplate(new DriverManagerDataSource(
                TestMySql.jdbcUrl(database), "root", TestMySql.rootPassword()));
    }

    private static List<String> tableNames(JdbcTemplate jdbc, String schema) {
        return jdbc.queryForList("SELECT table_name FROM information_schema.tables"
                + " WHERE table_schema = ? AND table_type = 'BASE TABLE'"
                + " AND table_name <> 'flyway_schema_history' ORDER BY table_name", String.class, schema);
    }

    private static String createStatement(JdbcTemplate jdbc, String table) {
        return jdbc.queryForObject("SHOW CREATE TABLE `" + table + "`", (rs, rowNum) -> rs.getString(2));
    }

    private static List<String> historyVersions(JdbcTemplate jdbc) {
        return jdbc.queryForList(
                "SELECT version FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank",
                String.class);
    }
}
