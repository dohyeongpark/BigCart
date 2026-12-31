# 스키마 변경을 손 실행에서 Flyway 로 바꾸기

- Jira: 기록 없음
- 커밋: 이 문서가 들어간 Flyway 커밋 (브랜치 `cursor/flyway-schema-migrations-6519`, PR #22)

## 배경

스키마의 기준은 `server/src/main/resources/db/01_schema.sql` 이었다. 로컬 MySQL(`compose.yaml`)과 테스트(Testcontainers), 운영 MySQL(`compose.prod.yaml`)은 볼륨이 비어 있을 때만 이 파일을 실행했다. 이미 떠 있는 운영 DB 는 볼륨을 지울 수 없어서, 스키마를 바꿀 때마다 `server/db-migration/날짜_내용.sql` 을 만들고 VM 에서 손으로 실행했다. 2026-12-14 부터 2026-12-30 까지 그런 파일이 30개다.

같은 변경을 두 곳에 적어야 했다. 새 DB 용 전체 스키마와, 운영 DB 용 ALTER 문이다. 배포 문서(`docs/BigCart 서버 배포.md`)에는 파일마다 "배포 전에 실행", "배포 뒤에 실행", "한 번만 실행"이 따로 적혀 있었다. 실행했는지, 두 번 실행했는지는 DB 에 남지 않았다.

## 변경 전 / 변경 후

| 항목 | 변경 전 | 변경 후 |
| --- | --- | --- |
| 스키마 기준 | `01_schema.sql` 과 `db-migration/` 두 곳 | `src/main/resources/db/migration/` 한 곳. 지금은 `V1__baseline.sql` |
| 빈 DB | MySQL 컨테이너가 처음 뜰 때 `01_schema.sql` 실행 | 서버가 뜰 때 Flyway 가 V1 실행 |
| 이미 있는 운영 DB | VM 에서 변경 SQL 을 손으로 실행 | 서버가 뜰 때 아직 적용하지 않은 버전만 실행 |
| 적용 기록 | 없음. 문서와 기억에 의존 | `flyway_schema_history` |
| 같은 파일 두 번 실행 | 파일마다 다름. `2026-12-30_notification_created_index.sql` 은 두 번째에 실패 | 적용된 버전은 다시 실행하지 않음 |
| 로컬·테스트·운영 스키마 | 로컬·테스트·운영 초기화가 각각 `01_schema.sql` 을 넣음. 운영만 이후 변경을 손으로 맞춤 | 세 곳 모두 같은 Flyway 파일 |
| 시드 | 로컬·테스트는 초기화 때 자동, 운영은 손으로 | 로컬은 `local` 프로필, 테스트는 `TestMySql`, 운영은 전과 같이 손으로 |
| 예전 SQL | `db-migration/` 에서 실행 | `server/db-archive/` 에 보관. 새로 실행하지 않음 |

## 변경 전: 손으로 맞추던 순서

스키마를 바꾸면 `01_schema.sql` 을 고치고, 운영용 SQL 을 `db-migration/` 에 하나 더 만들었다. 배포 전에 실행하는 파일과 배포 뒤에 실행하는 파일이 섞여 있었다. 예를 들어 `2026-12-30_review_report.sql` 은 배포 전에 실행해야 새 서버의 후기 신고가 됐고, `2026-12-29_user_address_drop_recipient.sql` 은 새 서버가 뜬 뒤에 실행해야 옛 서버의 배송지 API 가 깨지지 않았다.

```mermaid
flowchart TD
  A[스키마 변경] --> B[01_schema.sql 수정]
  A --> C[db-migration/날짜_내용.sql 작성]
  C --> D{운영 DB에 손으로 실행}
  D -->|빠뜨림| E[새 서버가 없는 컬럼·테이블을 읽어 실패]
  D -->|두 번 실행| F[일부 파일은 오류로 끝남]
  D -->|한 번 성공| G[master 푸시]
  G --> H[GitHub Actions: ./mvnw test]
  H --> I[deploy.sh 로 서버 재시작]
  B --> J[빈 볼륨일 때만 초기화 스크립트가 실행]
```

놓치기 쉬운 지점이 세 가지였다.

- **실행을 빠뜨림.** 새 서버는 새 컬럼을 읽는다. 2026-12-28 의 `users.token_version` 이 없으면 로그인과 로그인이 필요한 API 가 모두 실패한다고 배포 문서에 적혀 있다.
- **두 번 실행.** `2026-12-30_notification_created_index.sql` 은 `ALTER TABLE notification ADD INDEX idx_notification_created (created_at)` 한 줄이다. 파일 주석에도 "두 번 실행하면 오류가 나니 한 번만 실행한다"고 되어 있다. `IF NOT EXISTS` 가 없다.
- **두 파일이 어긋남.** 운영에 손 SQL 을 빼먹고 `01_schema.sql` 만 고치면, 새로 만든 로컬 DB 와 운영 DB 의 스키마가 달라진다.

배포 자체는 지금과 같다. master 에 `server/` 가 올라가면 `.github/workflows/server.yml` 의 `test-server` 가 `./mvnw test` 를 돌리고, 통과하면 VM 에서 `server/deploy.sh` 를 실행한다. 스키마 SQL 은 그 흐름 밖에 있었다.

## 변경 후: 서버가 뜰 때 적용

스키마 파일은 `server/src/main/resources/db/migration/V1__baseline.sql` 이다. 내용은 예전 `01_schema.sql` 과 같고, Flyway 가 이미 `bigcart` DB 에 붙으므로 `CREATE DATABASE` 와 `USE` 만 뺐다. Spring Boot 4.2 가 관리하는 Flyway 12.11.0 을 쓰고, MySQL 용으로 `flyway-mysql` 을 더했다. 설정은 `application.properties` 에 있다.

```
spring.flyway.baseline-on-migrate=true
spring.flyway.baseline-version=1
```

빈 DB 는 이력 테이블이 없고 테이블도 없으므로 V1 을 실행한다. 운영 DB 처럼 테이블은 있고 `flyway_schema_history` 만 없는 경우에는 버전 1 로 기준만 잡고 V1 을 실행하지 않는다. 그래서 첫 배포에서 기존 테이블을 다시 만들거나 고치지 않는다. 대신 Flyway 는 그 DB 가 V1 과 같은지 비교하지 않는다. 2026-12-30 까지의 손 SQL 이 이미 반영돼 있어야 한다.

```mermaid
flowchart TD
  A[스키마 변경] --> B[db/migration/V다음번호__설명.sql 추가]
  B --> C[master 푸시]
  C --> D[GitHub Actions: ./mvnw test]
  D --> E[Testcontainers 원본 DB에 Flyway 적용 후 시드]
  D --> F[통과하면 deploy.sh]
  F --> G[서버 기동]
  G --> H{flyway_schema_history 있음?}
  H -->|없음, 테이블 있음| I[버전 1로 baseline. V1 은 실행 안 함]
  H -->|없음, 빈 DB| J[V1 실행]
  H -->|있음| K[아직 없는 버전만 실행]
  I --> L[이력 테이블에 기록]
  J --> L
  K --> L
```

로컬은 `docker compose up -d` 로 MySQL 만 띄운다. `local` 프로필로 서버를 켜면 Flyway 가 스키마를 맞추고, `users` 가 비어 있으면 `LocalSeedInitializer` 가 `db-seed/02` ~ `06` 을 넣는다. 테스트는 `TestMySql` 이 원본 DB 에 Flyway 를 적용한 뒤 같은 시드를 넣고, 컨텍스트마다 그 원본을 복제한다. 운영 시드는 전과 같이 손으로 넣는다. 시드에는 시연 계정 비밀번호 해시가 있어서 jar 에 넣지 않는다.

이후 스키마를 바꿀 때는 `V2__설명.sql` 처럼 새 파일만 추가한다. 이미 적용된 파일은 고치지 않는다. 체크섬이 바뀌면 서버가 뜨지 않는다(`validate-on-migrate=true`).

## 확인

- `FlywaySchemaMigrationTest`: 빈 DB 에 Flyway 를 적용한 테이블이 예전 `01_schema.sql` 로 만든 테이블과 `SHOW CREATE TABLE` 기준으로 같다. 이미 스키마가 있는 DB 는 baseline 만 하고 테이블 정의와 `users` 행 수를 바꾸지 않는다. 같은 버전을 다시 적용해도 이력이 그대로다.
- 서버 테스트 전체: 935개 통과(`./mvnw test`, Testcontainers MySQL 8.4, 약 2분 20초).
- 운영 DB 에 Flyway 를 실제로 적용해 본 것: 확인 안 함. 이 작업에서는 운영 DB 에 접속하지 않았다.
- 배포 시간, 기동 시간: 측정 안 함.

## 결론과 포기한 것

- 스키마 변경은 파일 하나를 추가하고 서버를 배포하면 된다. 배포 전에 SQL 을 손으로 넣는 단계와, 전체 스키마와 변경 SQL 을 같이 고치는 단계가 없어졌다.
- 적용 여부는 `flyway_schema_history` 로 본다. 같은 버전을 다시 실행하지 않으므로, 인덱스를 한 번 더 넣다 실패하는 일은 Flyway 파일에서는 생기지 않는다.
- 첫 배포는 기존 운영 스키마가 V1 과 같다고 가정하고 baseline 만 한다. 빠진 손 SQL 이 있으면 자동으로 채워지지 않는다. 그래서 배포 전에 2026-12-30 변경이 들어가 있는지 한 번 확인해야 한다.
- 예전 30개 SQL 을 Flyway 버전으로 하나씩 옮기지는 않았다. 지금 스키마를 V1 하나로 두고, 지난 파일은 `db-archive/` 에 남겼다. 빈 DB 를 처음부터 그 30개로 재현하는 경로는 없다.
- 로컬에서 스키마와 시드가 MySQL 기동 때가 아니라 서버 기동 때 들어간다. `compose.yaml` 만 띄운 직후에는 테이블이 없다.
