# 알림 읽음 처리 추가

- Jira: SCRUM-69 (관련: SCRUM-29 FCM 발송·알림함, SCRUM-85 알림 삭제)
- 커밋: `7354ba6` `SCRUM-69 feat: 알림 읽음 처리 API 추가` (브랜치 `feature/SCRUM-69-notification-read`, master 병합 `00be8e0`)

## 배경

알림함 응답(`GET /api/notifications`)의 `read` 가 늘 `false` 였다. `notification` 테이블에 읽음 컬럼이 없어서 서버가 그 자리에 `false` 를 고정해 보냈다(`NotificationResponseDto` 의 TODO). 앱 홈은 안 읽은 알림이 하나라도 있으면 알림 아이콘에 빨간 점을 띄운다(`HomeScreen.kt`, `any { !it.read }`). 그래서 알림이 한 번 오면 빨간 점이 꺼지지 않았다. 2026-12-19 서버 점검에서 찾았다.

## 변경 전 / 변경 후

| 항목 | 변경 전 | 변경 후 |
| --- | --- | --- |
| 알림 응답의 `read` | 늘 `false` | `read_at` 이 있으면 `true` |
| `POST /api/notifications/read-all` | 경로가 없어 405 (삭제 경로 `/{notificationId}` 에 걸림) | 204. 내 안 읽은 알림이 모두 읽음이 된다 |
| 남의 알림 | 해당 없음 | 그대로 안 읽음 |
| 모두 읽음 뒤에 온 알림 | 해당 없음 | 안 읽음. 빨간 점이 다시 켜진다 |
| 같은 요청을 두 번 | 해당 없음 | 두 번째도 204. 처음 읽은 시각은 그대로 |
| 앱 홈 빨간 점 | 알림이 한 번 오면 계속 켜짐 | 앱이 알림함을 열 때 `read-all` 을 부르면 꺼진다(앱 연동은 A 작업으로 남음) |
| 알림 API 수 | 2개(조회, 삭제) | 3개(조회, 모두 읽음, 삭제) |
| `notification` 컬럼 | 7개 | 8개(`read_at DATETIME NULL`) |

## 고른 방식

### 알림마다 읽음 대신, 알림함을 열 때 모두 읽음

| 방식 | 앱이 부르는 횟수 | 빨간 점이 꺼지는 때 |
| --- | --- | --- |
| 알림마다 `POST /api/notifications/{id}/read` | 안 읽은 알림 수만큼 | 알림을 하나씩 눌러 본 뒤 |
| 알림함을 열 때 `POST /api/notifications/read-all` (이번 선택) | 알림함을 열 때 한 번 | 알림함을 열면 |

빨간 점은 "새 알림이 왔다"는 표시다. 알림함을 열어 목록을 봤으면 꺼지는 것이 맞다. 앱 알림함은 목록 응답의 `read` 로 알림마다 점을 찍는다(`NotificationScreen.kt`). 앱이 목록을 먼저 받고 `read-all` 을 부르면, 그 화면에서는 어느 알림이 새것인지 그대로 보인다. 다음에 열 때부터 읽음으로 보인다.

### 불리언 대신 읽은 시각 하나

읽음 상태는 `read_at` 하나에 둔다. NULL 이면 안 읽음이고, 응답의 `read` 는 여기서 계산한다. 불리언 컬럼을 따로 두면 두 값을 늘 맞춰야 한다. 시각을 두면 언제 읽었는지도 남는다.

### 조건부 UPDATE 한 문장

```sql
UPDATE notification SET read_at = NOW() WHERE user_id = ? AND read_at IS NULL
```

- `user_id` 조건이 있어 내 알림만 바뀐다.
- `read_at IS NULL` 조건이 있어 이미 읽은 알림의 시각은 덮어쓰지 않는다. 그래서 몇 번을 불러도 결과가 같다.
- 조회한 뒤 고치는 두 단계가 아니라 한 문장이라, 그 사이에 다른 요청이 끼어들 틈이 없다.

## 구조

| 항목 | 변경 전 | 변경 후 |
| --- | --- | --- |
| `01_schema.sql` | `notification` 컬럼 7개 | `read_at DATETIME NULL` 추가 |
| `db-migration/2026-12-20_notification_read_at.sql` | 없음 | 배포 DB 용 `ALTER TABLE notification ADD COLUMN read_at` |
| `NotificationController` | 조회, 삭제 | `markAllRead` 추가 (`@PostMapping("/read-all")`, 204) |
| `NotificationService(Impl)` | 조회, 삭제, 발송 | `markAllRead(userId)` 추가 |
| `NotificationMapper.xml` | 조회에 `read_at` 없음 | 조회에 `read_at` 추가, `markAllRead` UPDATE 추가 |
| `NotificationDto`, `NotificationResponseDto` | `read` 를 `false` 로 고정 | `readAt` 필드, `read = readAt != null` |
| 인덱스 | `idx_notification_user (user_id, created_at)` | 그대로 |

인덱스는 더하지 않았다. 모두 읽음 UPDATE 는 기존 인덱스의 `user_id` 로 내 알림만 찾는다(아래 실행 계획). 응답 JSON 모양은 그대로라 앱 DTO 는 바꿀 것이 없다. 본문 8개 파일 수정(스키마 포함), 새 SQL 파일 1개, 테스트 1개 파일 수정.

## 배포 순서

새 서버는 알림을 조회할 때 `read_at` 을 읽는다. 컬럼이 없는 DB 에 새 서버를 먼저 올리면 `GET /api/notifications` 가 500 을 낼 것이다(코드로 추론, 실행해 보지 않음). 그래서 배포 전에 VM 에서 `db-migration/2026-12-20_notification_read_at.sql` 을 먼저 실행한다. 이전 서버는 `read_at` 을 읽지 않고, 알림을 넣을 때 컬럼 이름을 적어서 넣는다. 그래서 컬럼이 먼저 생겨도 그대로 돈다(코드로 확인). 2026-12-20 배포도 이 순서로 했다(아래 확인).

## 확인

- 테스트 `모두_읽음으로_바꾸면_내_알림만_읽음이_되고_새_알림은_안_읽음이다` (MockMvc + Testcontainers MySQL 8.4, 로컬)
  - 변경 전 코드에서 실패: `expected: 204 but was: 405`. 변경 후 통과.
  - 쿼리에서 `user_id = #{userId} AND` 를 잠시 빼고 돌리면 실패한다. 쇼퍼 알림의 `read` 가 `[true]` 로 나왔고, 기대값은 `[false]` 였다. 남의 알림까지 읽음으로 바꾸는 잘못을 이 테스트가 잡는다. 확인 뒤 쿼리를 되돌렸다.
- 서버 테스트 전체: 23개 클래스 123개 통과(`./mvnw clean test`, 로컬 Mac, 1분 13초). 변경 전 122개에 새 1개를 더한 수다.
- 배포 DB 변경 SQL (버리는 MySQL 8.4 컨테이너)
  - 커밋된 스키마·시드(알림 4행)에 실행했다. 4행이 그대로 있고, 4행 모두 `read_at` 이 NULL(안 읽음)이다.
  - 한 번 더 실행하면 `ERROR 1060 Duplicate column name 'read_at'` 이 나고, 테이블 정의는 그대로다.
  - 새 `01_schema.sql` 로 만든 DB 와 `SHOW CREATE TABLE notification` 결과가 같다.
- 실행 계획: 같은 컨테이너, 시드 알림 4행에서 `EXPLAIN UPDATE notification SET read_at = NOW() WHERE user_id = 2 AND read_at IS NULL` 을 봤다. 결과는 `type=range`, `key=idx_notification_user`, `key_len=8`, `rows=4` 다. 내 알림만 인덱스로 찾고 테이블 전체를 훑지 않는다. 행이 4개뿐이라 시간은 재지 않았다.
- 배포 서버 (2026-12-20)
  - VM 에서 변경 SQL 을 먼저 실행했다. `read_at` 컬럼이 생겼고, 기존 알림 5행은 모두 안 읽음(NULL)으로 남았다.
  - 그다음 master 를 푸시했다. 파이프라인 #312956 이 성공했다. test-server 214초(테스트 123개, 실패 0), deploy-server 72초.
  - 토큰 없이 `POST /api/notifications/read-all` 을 불렀다. 배포 전에는 405, 배포 뒤에는 401(`UNAUTHORIZED`)이다. 경로가 생겼고 로그인을 요구한다는 뜻이다. `/v3/api-docs` 에도 이 경로가 204 응답으로 생겼다.
  - 로그인한 사용자로 배포 서버에서 알림 조회와 모두 읽음을 부르는 것은 확인 안 함.
- 앱 화면: 확인 안 함(앱 연동 전). 응답 시간 같은 성능 수치: 측정 안 함.

## 결론과 포기한 것

- 서버가 읽음 상태를 저장하고 돌려준다. 빨간 점이 실제로 꺼지려면 앱이 알림함을 열 때 `read-all` 을 불러야 한다. 이 연동은 A 작업으로 남았고, 방법은 SCRUM-69 댓글로 전했다.
- 알림함 목록을 받은 뒤 `read-all` 을 부르기 전에 새 알림이 오면, 그 알림은 목록에서 보기 전에 읽음이 된다. 두 요청 사이는 짧고, 그 알림의 FCM 푸시는 그대로 뜬다. 막으려면 `read-all` 에 마지막으로 본 알림 id 를 넘기면 된다. 앱이 넘길 값이 늘어서 이번에는 넣지 않았다.
- 알림 하나만 읽음으로 바꾸기, 안 읽음으로 되돌리기는 만들지 않았다. 빨간 점을 끄는 데는 필요 없다.
- 쇼퍼 앱에는 아직 알림함 화면이 없다. API 는 역할을 가리지 않으므로, 화면이 생기면 같은 API 를 쓴다.
