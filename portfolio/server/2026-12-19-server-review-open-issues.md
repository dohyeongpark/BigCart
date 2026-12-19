# 서버 점검에서 찾은 문제와 해결 방법 (아직 고치지 않은 것)

- 점검일: 2026-12-19, 기준 코드 `master`
- Jira 라벨: `서버점검` (SCRUM-67~81)
- 성격: 문제와 해결 방향 정리다. 아래 항목은 아직 코드에 반영하지 않았다. 고치면 항목마다 전후 비교 문서를 따로 쓴다.

## 이미 고친 것

| Jira | 문제 | 문서 |
| --- | --- | --- |
| SCRUM-67 | 회원권 사진이 주소 모양을 바꾸면 관리자 세션 없이 열림 | `2026-12-19-membership-photo-admin-only.md` |
| SCRUM-68 | 회원권 반려 사유가 길면 500 | `2026-12-19-membership-photo-admin-only.md` 와 같은 날 머지 |
| SCRUM-76 | 영수증·문 앞 사진 형식 검사 없음, 남는 파일 | `2026-12-19-upload-image-check.md` |
| SCRUM-74 | CI 에 테스트 단계 없음 | `2026-12-19-ci-server-test.md` (MR !6·!7) |
| SCRUM-75 | 잘못된 입력에 400 대신 500 | `2026-12-19-bad-input-400.md` |
| SCRUM-77 | 쇼퍼 대기 목록에 고객 원본 이름. 쇼퍼 API 전체를 닉네임(없으면 가린 이름)으로 바꿈 | `2026-12-19-shopper-customer-display-name.md` |
| SCRUM-78 | 재설정 인증번호 재요청 시 실패 횟수 초기화, 요청 제한 없음 | `2026-12-19-reset-code-limit.md` |
| SCRUM-73 | 관리자 세션 쿠키 `Secure` 없음, 주소에 `;jsessionid=` | `2026-12-19-admin-session-cookie.md` |
| SCRUM-70 | 상품 누적 주문 수가 오르지 않음 | `2026-12-19-total-order-count.md` |
| SCRUM-79 | 후기 요약을 같은 상품에 여러 번 생성 | `2026-12-19-review-summary-dedupe.md` |

## 한눈에 보기

우선순위는 "시연·사용자에게 보이는 영향"과 "고치는 비용"으로 정했다.

| 우선 | Jira | 분류 | 문제 | 영향 |
| --- | --- | --- | --- | --- |
| 1 | SCRUM-71 | 버그 | 같은 FCM 토큰이 여러 계정에 남음 | 다른 계정의 주문 알림이 같은 폰으로 감(시연 중 계정 전환 때 생김) |
| 2 | SCRUM-72 | 안정성 | FCM 호출에 타임아웃 없음 | FCM 이 느리면 API 요청 스레드까지 묶일 수 있음 |
| 2 | SCRUM-69 | 기능 | 알림 읽음 처리 없음 | 앱 홈 알림 빨간 점이 꺼지지 않음 |
| 3 | SCRUM-80 | 정리 | 중복 상수, 지난 주석, 끝난 TODO, LIKE 이스케이프 | 동작 영향 거의 없음 |
| 3 | SCRUM-81 | 문서 | 명세서 서버 부분이 코드와 다름 | 문서를 믿고 작업하면 어긋남 |

## 항목별 상황과 해결 방법

### SCRUM-71 같은 FCM 토큰이 여러 계정에 남는 문제

**상황.** `PUT /api/members/me/fcm-token` 은 내 행에만 토큰을 쓴다(`MemberMapper.xml` `updateFcmToken`: `UPDATE users SET fcm_token = ? WHERE id = ?`). 한 폰에서 로그아웃 없이(앱 삭제, 토큰 만료 등) 다른 계정으로 로그인하면 같은 토큰이 두 계정에 남는다. 그러면 앞 계정의 주문 알림(제목·본문 포함)이 그 폰으로 간다. 한 폰으로 고객·쇼퍼 계정을 바꿔 가며 시연하면 생길 수 있다. (코드로 확인)

**해결 방법.**
1. 토큰을 등록하는 같은 트랜잭션에서 그 토큰을 가진 다른 사용자 행을 먼저 비운다. `UPDATE users SET fcm_token = NULL WHERE fcm_token = ? AND id <> ?` 다음에 내 행을 쓴다.
2. FCM 이 `404 UNREGISTERED` 를 돌려주면 그 토큰을 DB 에서 지운다(`HttpV1FcmSender` 의 TODO).
3. 테스트: 두 계정에 같은 토큰을 차례로 등록하면 마지막 계정에만 남는지 본다.

**포기하는 것.** 한 계정이 여러 폰에서 알림을 받는 구조는 지금도 없다(사용자당 토큰 1개). 바꾸지 않는다.

### SCRUM-72 FCM 호출 타임아웃

**상황.** `HttpV1FcmSender` 가 `RestClient.create()` 를 써서 연결·응답 타임아웃이 없다. 발송 스레드는 2개, 큐는 200개이고, 큐가 차면 `CallerRunsPolicy` 때문에 API 요청 스레드가 직접 FCM 을 부른다(`FcmConfig`). FCM 이 느려지면 발송 스레드가 오래 묶이고, 큐가 차면 주문 API 응답까지 느려진다. (코드로 확인, 재현 안 함)

**해결 방법.**
1. `RestClient` 에 연결 3초, 응답 5초 타임아웃을 둔 요청 팩토리를 넣는다.
2. 큐가 찼을 때 요청 스레드가 직접 보내는 대신, 경고 로그를 남기고 버리는 정책으로 바꿀지 정한다. 알림함(DB)에는 이미 저장되므로 푸시 하나를 잃어도 앱이 다시 조회하면 보인다.
3. 테스트: 응답을 늦게 주는 가짜 서버로 타임아웃 뒤 발송이 끝나는지 본다.

### SCRUM-69 알림 읽음 처리

**상황.** 알림 응답의 `read` 가 항상 `false` 다. `notification` 테이블에 읽음 컬럼이 없고 읽음 API 도 없다. 앱 홈은 안 읽은 알림이 하나라도 있으면 빨간 점을 띄워서, 알림이 한 번 오면 계속 켜져 있다. 명세 9장의 `DELETE /api/notifications/{id}` 도 없다.

**해결 방법.**
1. `notification.read_at` 컬럼을 추가한다. 시드 SQL 과 운영 DB 변경 SQL 을 같이 만든다.
2. 읽음 API: 알림함을 열 때 부르는 `POST /api/notifications/read-all`(내 알림 모두 읽음). 응답의 `read` 는 `read_at` 이 있는지로 채운다.
3. 알림 삭제 API 를 만들지, 명세에서 뺄지 정한다(SCRUM-81 과 같이).
4. 앱 연동은 A 작업이라 API 모양을 먼저 공유한다.

### SCRUM-80 코드 정리

**상황.** 동작에는 영향이 거의 없다.
- `EXCLUDED_CATEGORIES`("푸드코트")가 `CatalogServiceImpl` 과 `ProductServiceImpl` 에 두 번 있고, 다른 서비스가 Impl 상수를 직접 참조한다.
- 지난 주석: `PriceCalculator` "지금은 0"(등급 할인은 이미 있음), `OrderStateMachine` "NFC 태그"(픽업은 없어짐).
- 끝난 TODO: `ErrorCode` 의 "앱에 추가 요청" 4곳(앱에 이미 있음).
- 안 쓰는 값: `NotificationType.STORE_ARRIVED`, `ErrorCode.RECEIPT_MISMATCH`.
- 상품 검색어의 `%`·`_` 를 LIKE 에서 이스케이프하지 않아, `%` 를 검색하면 모든 상품이 나온다.

**해결 방법.** 상수를 한 곳(카테고리 도메인)으로 모으고, 지난 주석·TODO·안 쓰는 값을 지운다. `RECEIPT_MISMATCH` 는 앱 `ApiErrorCode` 에도 있어 A 와 같이 지운다. 검색어는 `%`·`_`·`\` 를 이스케이프하고 `ESCAPE '\'` 를 붙인다. 검색 테스트 하나를 둔다.

### SCRUM-81 명세서와 코드 불일치

**상황.**
- 기술 스택: 문서는 Spring Boot 3 / Java 17, 실제는 Spring Boot 4.2 / Java 21 / MyBatis.
- 내 정보 API: 명세 `/users/me`, 실제 `/api/members/me`.
- 알림 삭제 API 가 명세에는 있고 코드에는 없다.
- `CLAUDE.md` 의 "영수증 대조 결과도 서버 값" 문구는 2026-12-14 결정(대조는 기기에서) 이후 맞지 않는다.

**해결 방법.** 명세서 서버 관련 장을 `docs/BigCart 서버 구조.md` 기준으로 고치고, 명세서에서 이 문서를 참조하게 한다. `CLAUDE.md` 는 A 와 같이 쓰는 파일이라 고칠 문장을 먼저 공유한 뒤 바꾼다.

## 정리

- 시연 전에 고칠 것: SCRUM-71(계정 전환 시 알림 섞임). 서버만 고치면 되고 앱 변경이 없다.
- 실제 운영 전에 반드시 고칠 것: SCRUM-72, SCRUM-78 에서 TODO 로 남긴 비밀번호 변경 뒤 JWT 무효화. 테스트 서버에서는 공격·부하가 없어 드러나지 않지만, 공개 서비스에서는 계정 탈취와 장애로 이어질 수 있다.
- 앱과 같이 움직여야 하는 것: SCRUM-69(읽음 API), SCRUM-80(`RECEIPT_MISMATCH`). 서버를 고친 SCRUM-78(앱 `ApiErrorCode` 에 `TOO_MANY_REQUESTS`)과 SCRUM-77(쇼퍼 화면에서 `NameMasker` 를 빼고 닉네임 표시)은 앱 작업이 남았다.
- 수치: 이 문서의 항목은 아직 고치지 않아 전후 수치가 없다(측정 안 함).
