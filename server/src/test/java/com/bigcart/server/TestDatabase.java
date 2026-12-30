package com.bigcart.server;

import javax.sql.DataSource;

import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Spring 컨텍스트 하나가 쓰는 테스트 DB. {@link TestMySql#createDatabase()} 가 원본을 복제해 만든다.
 * 풀을 거치지 않는 연결이 필요한 테스트가 주입받아 쓴다(전에는 MySQLContainer 빈에서 주소를 꺼냈다).
 *
 * @param name     DB 이름(bigcart_t1 …)
 * @param jdbcUrl  이 DB 로 가는 주소
 * @param username 테스트 계정(root 가 아니다. 서버도 이 계정으로 붙는다)
 * @param password 테스트 계정 비밀번호. 컨테이너의 root 비밀번호도 같다
 */
public record TestDatabase(String name, String jdbcUrl, String username, String password) {

    /** 풀에 돌려주지 않는 테스트 계정 연결을 만든다. 세션 설정을 바꿔도 다른 요청에 남지 않는다. */
    public DataSource newDataSource() {
        return new DriverManagerDataSource(jdbcUrl, username, password);
    }

    /**
     * root 연결을 만든다. 잠금을 기다리는 트랜잭션처럼 테스트 계정으로는 볼 수 없는 서버 상태를 볼 때만 쓴다.
     * MySQL 서버는 테스트 JVM 전체가 함께 쓰지만, 컨텍스트 캐시가 1개라 테스트가 도는 동안 열려 있는 컨텍스트는 하나뿐이다.
     */
    public DataSource rootDataSource() {
        return new DriverManagerDataSource(jdbcUrl, "root", password);
    }

    /** 컨텍스트가 닫힐 때 DB 를 지운다. */
    public void drop() {
        TestMySql.dropDatabase(name);
    }
}
