package com.ssafy.bigcart.server;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** 실제 스키마를 넣은 MySQL 로 애플리케이션 전체가 뜨는지 확인한다. */
@SpringBootTest
@Import(MySqlTestcontainersConfig.class)
class ServerApplicationTests {

    @Test
    void 애플리케이션이_실제_DB로_정상_기동된다() {
    }
}
