package com.bigcart.server;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * 컨텍스트마다 받는 테스트 DB 가 초기화 스크립트(스키마 + 시드)로 만든 원본과 같은지 확인한다.
 * 같지 않으면 통합 테스트가 "방금 시드한 DB" 가 아닌 곳에서 돌게 된다.
 */
class TestMySqlCloneTest {

    static TestDatabase clone;
    static JdbcTemplate template;
    static JdbcTemplate copy;

    @BeforeAll
    static void 복제본을_만든다() {
        clone = TestMySql.createDatabase();
        template = new JdbcTemplate(new DriverManagerDataSource(
                TestMySql.templateJdbcUrl(), "root", TestMySql.rootPassword()));
        copy = new JdbcTemplate(clone.rootDataSource());
    }

    @AfterAll
    static void 복제본을_지운다() {
        clone.drop();
    }

    @Test
    void 테이블과_컬럼_제약_인덱스_다음_번호가_원본과_같다() {
        List<String> tables = tableNames(template, TestMySql.TEMPLATE_DATABASE);

        assertThat(tables).isNotEmpty();
        assertThat(tableNames(copy, clone.name())).isEqualTo(tables);
        for (String table : tables) {
            // SHOW CREATE TABLE 에는 컬럼·기본값·CHECK·외래 키·인덱스와 AUTO_INCREMENT 다음 값이 모두 들어 있다.
            assertThat(createStatement(copy, table)).as(table).isEqualTo(createStatement(template, table));
        }
    }

    @Test
    void 모든_테이블의_행이_원본과_같다() {
        Map<String, Long> rows = new LinkedHashMap<>();
        for (String table : tableNames(template, TestMySql.TEMPLATE_DATABASE)) {
            long count = template.queryForObject("SELECT COUNT(*) FROM `" + table + "`", Long.class);
            rows.put(table, count);

            assertThat(copy.queryForObject("SELECT COUNT(*) FROM `" + table + "`", Long.class)).as(table)
                    .isEqualTo(count);
            assertThat(checksum(copy, table)).as(table).isEqualTo(checksum(template, table));
        }
        // 시드가 실제로 들어 있는 DB 를 비교한 것인지 본다(빈 DB 끼리 같다고 통과하지 않게).
        assertThat(rows.get("users")).isPositive();
        assertThat(rows.get("product")).isPositive();
        assertThat(rows.get("orders")).isPositive();
    }

    @Test
    void 글자_집합과_뷰_트리거_프로시저_이벤트_수가_원본과_같다() {
        assertThat(schemaCharset(copy, clone.name())).isEqualTo(schemaCharset(template, TestMySql.TEMPLATE_DATABASE));
        for (String view : List.of("views", "triggers", "routines", "events")) {
            String column = switch (view) {
                case "views" -> "table_schema";
                case "triggers" -> "trigger_schema";
                case "routines" -> "routine_schema";
                default -> "event_schema";
            };
            String sql = "SELECT COUNT(*) FROM information_schema." + view + " WHERE " + column + " = ?";
            assertThat(copy.queryForObject(sql, Long.class, clone.name())).as(view)
                    .isEqualTo(template.queryForObject(sql, Long.class, TestMySql.TEMPLATE_DATABASE));
        }
    }

    @Test
    void 테스트_계정으로_붙으면_복제본이_기본_DB이고_거기에_쓴_것은_원본과_다른_복제본에_보이지_않는다() {
        // 다음 번호가 달라지므로 비교에 쓰는 복제본이 아니라 따로 만든 복제본에 쓴다.
        TestDatabase written = TestMySql.createDatabase();
        try {
            JdbcTemplate user = new JdbcTemplate(written.newDataSource());
            long before = template.queryForObject("SELECT COUNT(*) FROM store", Long.class);

            assertThat(user.queryForObject("SELECT DATABASE()", String.class)).isEqualTo(written.name());
            assertThat(user.queryForObject("SELECT CURRENT_USER()", String.class)).doesNotStartWith("root@");
            user.update("INSERT INTO store (name, address, lat, lng) SELECT '복제 확인', address, lat, lng"
                    + " FROM store LIMIT 1");

            assertThat(user.queryForObject("SELECT COUNT(*) FROM store", Long.class)).isEqualTo(before + 1);
            assertThat(template.queryForObject("SELECT COUNT(*) FROM store", Long.class)).isEqualTo(before);
            assertThat(copy.queryForObject("SELECT COUNT(*) FROM store", Long.class)).isEqualTo(before);
        } finally {
            written.drop();
        }
    }

    private static List<String> tableNames(JdbcTemplate jdbc, String schema) {
        return jdbc.queryForList("SELECT table_name FROM information_schema.tables"
                + " WHERE table_schema = ? AND table_type = 'BASE TABLE' ORDER BY table_name", String.class, schema);
    }

    private static String createStatement(JdbcTemplate jdbc, String table) {
        return jdbc.queryForObject("SHOW CREATE TABLE `" + table + "`", (rs, rowNum) -> rs.getString(2));
    }

    private static Long checksum(JdbcTemplate jdbc, String table) {
        return jdbc.queryForObject("CHECKSUM TABLE `" + table + "`", (rs, rowNum) -> rs.getLong(2));
    }

    private static String schemaCharset(JdbcTemplate jdbc, String schema) {
        return jdbc.queryForObject("SELECT CONCAT(default_character_set_name, '/', default_collation_name)"
                + " FROM information_schema.schemata WHERE schema_name = ?", String.class, schema);
    }
}
