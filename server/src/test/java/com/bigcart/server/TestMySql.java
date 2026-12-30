package com.bigcart.server;

import java.io.IOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * 테스트 JVM 하나에 MySQL 8.4 컨테이너를 한 번만 띄우고, Spring 컨텍스트마다 새 DB 를 하나씩 만들어 준다.
 *
 * <p>컨테이너가 뜰 때 compose.yaml 과 같은 스키마(src/main/resources/db)·시드(db-seed) 스크립트가
 * 이름 순서(01_schema → 02 ~ 06 시드)로 실행돼 DB {@code bigcart} 가 만들어진다. 이 DB 는 원본으로만 두고
 * 어떤 테스트도 쓰지 않는다. 컨텍스트가 쓰는 DB({@code bigcart_t1}, {@code bigcart_t2} …)는 원본을
 * mysqldump 로 한 번 떠 둔 파일을 넣어 만든다. 그래서 테스트 클래스는 전처럼 방금 시드한 DB 에서 시작하고,
 * 다른 클래스가 바꾼 데이터를 보지 않는다. 복제본이 원본과 같은지는 TestMySqlCloneTest 가 확인한다.
 *
 * <p>전에는 컨텍스트마다 컨테이너를 새로 띄웠다(905개 테스트에 약 50번, 한 번에 4 ~ 11초). 지금은 복제에 0.1초쯤 든다.
 * 컨테이너는 테스트 JVM 이 끝나면 Testcontainers(Ryuk)가 지운다. Docker 가 실행 중이어야 한다.
 */
public final class TestMySql {

    /** 초기화 스크립트가 만드는 원본 DB. 테스트는 이 DB 에 연결하지 않는다. */
    public static final String TEMPLATE_DATABASE = "bigcart";

    private static final String TEMPLATE_DUMP = "/tmp/bigcart-template.sql";
    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private TestMySql() {
    }

    /** 처음 부를 때 컨테이너를 띄운다. 클래스 초기화는 JVM 이 한 번만 하므로 두 번 뜨지 않는다. */
    private static final class Holder {
        static final MySQLContainer CONTAINER = start();
    }

    /** 원본과 내용이 같은 새 DB 를 만든다. 다 쓰면 {@link TestDatabase#drop()} 으로 지운다. */
    public static TestDatabase createDatabase() {
        MySQLContainer container = Holder.CONTAINER;
        String name = TEMPLATE_DATABASE + "_t" + SEQUENCE.incrementAndGet();
        // 서버는 전처럼 root 가 아닌 테스트 계정으로 붙는다. 이 계정은 테스트 DB 들에만 권한이 있다.
        executeAsRoot("CREATE DATABASE `" + name + "`",
                "GRANT ALL PRIVILEGES ON `" + name + "`.* TO '" + container.getUsername() + "'@'%'");
        shell("mysql -uroot " + name + " < " + TEMPLATE_DUMP, "새 테스트 DB " + name + " 에 원본을 넣지 못했다");
        return new TestDatabase(name, urlOf(name), container.getUsername(), container.getPassword());
    }

    /** 원본 DB 를 보는 root 연결 주소. 복제본과 비교하는 테스트만 쓴다. */
    static String templateJdbcUrl() {
        return urlOf(TEMPLATE_DATABASE);
    }

    static String rootPassword() {
        return Holder.CONTAINER.getPassword();
    }

    static void dropDatabase(String name) {
        executeAsRoot("DROP DATABASE IF EXISTS `" + name + "`");
    }

    private static MySQLContainer start() {
        MySQLContainer container = new MySQLContainer("mysql:8.4")
                .withDatabaseName(TEMPLATE_DATABASE)
                .withCommand("--character-set-server=utf8mb4", "--collation-server=utf8mb4_0900_ai_ci",
                        "--default-time-zone=+09:00")
                .withCopyFileToContainer(MountableFile.forHostPath("src/main/resources/db"),
                        "/docker-entrypoint-initdb.d")
                .withCopyFileToContainer(MountableFile.forHostPath("db-seed"),
                        "/docker-entrypoint-initdb.d")
                // 데이터 폴더를 메모리에 둔다. 테스트가 끝나면 버리는 DB 라서 디스크에 쓸 이유가 없고,
                // 디스크가 느린 CI 러너에서 커밋과 복제가 빨라진다. MySQL 설정(엔진·격리 수준·잠금)은 바꾸지 않는다.
                .withTmpFs(Map.of("/var/lib/mysql", "rw"));
        container.start();
        try {
            // 뷰·트리거·프로시저·이벤트가 생겨도 함께 옮겨지게 한다. AUTO_INCREMENT 다음 값도 CREATE TABLE 에 담긴다.
            ExecResult dump = container.execInContainer("sh", "-c", "MYSQL_PWD='" + container.getPassword()
                    + "' mysqldump -uroot --routines --events --triggers --no-tablespaces "
                    + TEMPLATE_DATABASE + " > " + TEMPLATE_DUMP);
            if (dump.getExitCode() != 0) {
                throw new IllegalStateException("원본 DB 를 떠 두지 못했다: " + dump.getStderr());
            }
        } catch (IOException e) {
            throw new IllegalStateException("원본 DB 를 떠 두지 못했다", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("원본 DB 를 떠 두다가 중단됐다", e);
        }
        return container;
    }

    private static void shell(String command, String failure) {
        MySQLContainer container = Holder.CONTAINER;
        try {
            ExecResult result = container.execInContainer("sh", "-c",
                    "MYSQL_PWD='" + container.getPassword() + "' " + command);
            if (result.getExitCode() != 0) {
                throw new IllegalStateException(failure + ": " + result.getStderr());
            }
        } catch (IOException e) {
            throw new IllegalStateException(failure, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(failure, e);
        }
    }

    private static void executeAsRoot(String... statements) {
        try (Connection root = DriverManager.getConnection(templateJdbcUrl(), "root", rootPassword());
                Statement statement = root.createStatement()) {
            for (String sql : statements) {
                statement.execute(sql);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("테스트 DB 를 만들거나 지우지 못했다: " + statements[0], e);
        }
    }

    /** 컨테이너가 주는 주소에서 DB 이름만 바꾼다. 주소 뒤의 연결 옵션은 그대로 둔다. */
    private static String urlOf(String database) {
        MySQLContainer container = Holder.CONTAINER;
        String url = container.getJdbcUrl();
        String prefix = "jdbc:mysql://" + container.getHost() + ":" + container.getFirstMappedPort() + "/";
        if (!url.startsWith(prefix + TEMPLATE_DATABASE)) {
            throw new IllegalStateException("MySQL 컨테이너 주소가 예상과 다르다: " + url);
        }
        return prefix + database + url.substring((prefix + TEMPLATE_DATABASE).length());
    }
}
