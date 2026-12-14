package com.ssafy.bigcart.server;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * compose.yaml 과 같은 스키마·시드 스크립트를 넣은 실제 MySQL 8.4.
 * Docker 가 실행 중이어야 한다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class MySqlTestcontainersConfig {

    @Bean
    @ServiceConnection
    MySQLContainer mysqlContainer() {
        return new MySQLContainer("mysql:8.4")
                .withDatabaseName("bigcart")
                .withCommand("--character-set-server=utf8mb4", "--collation-server=utf8mb4_0900_ai_ci",
                        "--default-time-zone=+09:00")
                .withCopyFileToContainer(MountableFile.forHostPath("src/main/resources/db"),
                        "/docker-entrypoint-initdb.d");
    }
}
