# 예전 스키마·수동 마이그레이션 보관

2026-12-31 부터 스키마의 기준은 Flyway 다. 적용 파일은 `server/src/main/resources/db/migration/` 에 있고, 서버가 뜰 때 자동으로 실행된다. 적용 이력은 DB 의 `flyway_schema_history` 테이블에 남는다.

이 폴더는 그 전에 쓰던 파일을 **지우지 않고** 옮겨 둔 기록이다.

| 경로 | 예전 역할 |
|---|---|
| `01_schema.sql` | 빈 DB 를 처음 만들 때 실행하던 전체 스키마. 지금 내용은 Flyway `V1__baseline.sql` 과 같다(`CREATE DATABASE` / `USE` 만 뺐다). |
| `migrations/` | 운영 DB 에 손으로 실행하던 `날짜_내용.sql` 30개. 일부는 두 번 실행하면 실패한다. |

새 스키마 변경은 이 폴더가 아니라 `db/migration/V2__….sql` 처럼 **새 버전 파일**로 추가한다. 이미 적용된 파일은 고치지 않는다.

운영 DB 는 이미 이 보관 파일들이 반영된 상태다. Flyway 를 처음 배포하면 기존 테이블을 다시 만들지 않고 버전 1 로 기준만 잡는다. 자세한 절차는 `docs/BigCart 서버 배포.md` 를 본다.
