package com.bigcart.server;

import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * 실제 MySQL 8.4 에 스키마(src/main/resources/db)와 시드(db-seed)를 넣은 테스트 DB 를 컨텍스트에 연결한다.
 * 컨테이너는 테스트 JVM 에서 한 번만 뜨고(TestMySql), 컨텍스트마다 방금 시드한 것과 같은 새 DB 를 받는다.
 * 그래서 테스트 클래스끼리 데이터가 섞이지 않는다. Docker 가 실행 중이어야 한다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class MySqlTestcontainersConfig {

    /** 이 컨텍스트만 쓰는 DB. 컨텍스트가 닫히면 지운다(DataSource 가 먼저 닫힌다). */
    @Bean(destroyMethod = "drop")
    TestDatabase testDatabase() {
        return TestMySql.createDatabase();
    }

    /** 서버의 DataSource 가 위 DB 로 연결되게 한다(@ServiceConnection 이 하던 일). */
    @Bean
    JdbcConnectionDetails jdbcConnectionDetails(TestDatabase database) {
        return new JdbcConnectionDetails() {
            @Override
            public String getJdbcUrl() {
                return database.jdbcUrl();
            }

            @Override
            public String getUsername() {
                return database.username();
            }

            @Override
            public String getPassword() {
                return database.password();
            }
        };
    }
}
