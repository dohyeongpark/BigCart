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
| SCRUM-74 | CI 에 테스트 단계 없음 | `2026-12-19-ci-server-test.md` (MR !6, 머지 전) |

## 한눈에 보기

우선순위는 "시연·사용자에게 보이는 영향"과 "고치는 비용"으로 정했다.

| 우선 | Jira | 분류 | 문제 | 영향 |
| --- | --- | --- | --- | --- |
| 1 | SCRUM-71 | 버그 | 같은 FCM 토큰이 여러 계정에 남음 | 다른 계정의 주문 알림이 같은 폰으로 감(시연 중 계정 전환 때 생김) |
| 1 | SCRUM-77 | 보안 | 쇼퍼 대기 목록에 고객 원본 이름 | 맡기 전 쇼퍼에게 개인정보 노출 |
| 1 | SCRUM-75 | 버그 | 잘못된 입력에 400 대신 500 | 오류 코드가 틀리고 ERROR 로그가 쌓임 |
| 2 | SCRUM-78 | 보안 | 재설정 인증번호 재요청 시 실패 횟수 초기화, 요청 제한 없음 | 인증번호를 계속 맞혀 볼 수 있고 메일이 반복 발송 |
| 2 | SCRUM-73 | 보안 | 관리자 세션 쿠키 `Secure` 없음, 주소에 `;jsessionid=` | 세션 id 노출 가능성 |
| 2 | SCRUM-72 | 안정성 | FCM 호출에 타임아웃 없음 | FCM 이 느리면 API 요청 스레드까지 묶일 수 있음 |
| 2 | SCRUM-69 | 기능 | 알림 읽음 처리 없음 | 앱 홈 알림 빨간 점이 꺼지지 않음 |
| 3 | SCRUM-70 | 기능 | 상품 누적 주문 수가 오르지 않음 | 인기순 정렬·AI 추천 인기도가 시드 값에 멈춤 |
| 3 | SCRUM-79 | 비용 | 후기 요약을 같은 상품에 여러 번 생성 | LLM 호출 낭비 |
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

### SCRUM-77 쇼퍼 대기 목록의 고객 원본 이름

**상황.** `GET /api/shopper/orders/available` 은 아직 아무도 맡지 않은 `PLACED` 주문을 승인된 모든 쇼퍼에게 보여 준다. 이때 `customerName` 을 원본 그대로 보내고, 가리는 것은 앱 화면(`NameMasker`)에 맡긴다. 화면에서는 가려져도 API 응답에는 원본 이름이 남는다. 맡기 전 쇼퍼에게 원본 이름은 필요 없다.

**해결 방법.**
1. 대기 목록 응답을 만들 때 서버가 이름을 가린다(예: `김민수` → `김*수`). 가리는 규칙은 앱 `NameMasker` 와 같게 맞춘다.
2. 주문을 맡은 뒤의 상세 응답은 지금처럼 원본을 보낸다(배송에 필요).
3. 응답 필드 모양이 같아서 앱 수정은 필요 없다. A 에게 공유만 한다.
4. 테스트: 대기 목록 응답에 원본 이름이 없는지 본다.

### SCRUM-75 잘못된 입력에 400 대신 500

**상황.** 로컬에서 모두 재현했다.
- Content-Type 이 다르면 500: 로그인에 `text/plain`, 회원권 제출에 JSON 을 보내면 `HttpMediaTypeNotSupportedException` 이 `GlobalExceptionHandler` 에서 처리되지 않는다. 영수증 업로드 주소에 multipart 가 아닌 요청을 보내도 배포 서버에서 500 이 나는 것을 봤다(2026-12-19).
- 견적 금액 int 넘침: 수량 999 인 131,900원 상품 17개를 견적 내면 `PriceCalculator` 의 `Math.addExact` 가 `ArithmeticException` 을 던져 500 이다. 주문 품목 수 상한도 없다.
- 긴 한글 비밀번호: 한글 25자 이상(72바이트 초과)이면 BCrypt 가 거부해 가입이 500 이다. 24자는 가입된다.

**해결 방법.**
1. `GlobalExceptionHandler` 에 `HttpMediaTypeNotSupportedException`·`HttpMessageNotReadableException` 계열을 `INVALID_INPUT` 400 으로 바꾸는 처리를 넣는다.
2. 주문 요청에 품목 수 상한(예: 50개)과 품목별 수량 상한을 두고, 합계 계산의 넘침(`ArithmeticException`)도 400 으로 바꾼다.
3. 비밀번호 검증을 글자 수가 아니라 UTF-8 바이트 기준(72바이트 이하)으로 한다. 가입·재설정 DTO 둘 다.
4. 경우마다 대표 테스트 하나씩(400 과 오류 코드 확인).

### SCRUM-78 비밀번호 재설정 인증번호 요청 제한

**상황.** 인증번호는 6자리이고 틀리면 5번까지 받는다(`PasswordResetStore.MAX_FAILURES = 5`). 그런데 인증번호를 다시 요청하면 새 항목을 실패 횟수 0으로 만든다(`new PendingCode(..., 0)`). 재요청 횟수 제한도 없어서, 요청할 때마다 5번씩 더 맞혀 볼 수 있고 메일도 계속 나간다. 비밀번호를 바꿔도 이미 발급된 JWT 는 만료 전까지 쓸 수 있다. (코드로 확인)

**해결 방법.**
1. 이메일별 요청 횟수 제한: 예를 들어 10분에 3번. 넘으면 429 와 새 오류 코드(예: `TOO_MANY_REQUESTS`)를 돌려준다. 앱 오류 코드 매핑은 A 와 맞춘다.
2. 재요청해도 실패 횟수를 이어받는다. 실패가 쌓이면 일정 시간 막는다.
3. 비밀번호 변경 시각을 `users` 에 저장하고, 그보다 먼저 발급된 JWT 를 거부할지 정한다. 이번에 하지 않으면 TODO 로 남긴다.
4. 테스트: 재요청 뒤에도 6번째 시도가 막히는지, 4번째 요청이 거부되는지.

### SCRUM-73 관리자 세션 쿠키와 주소의 jsessionid

**상황.** 로컬 실제 Tomcat 에서 확인했다. 관리자 로그인 응답 쿠키가 `JSESSIONID=…; Path=/; HttpOnly` 이고 `Secure` 가 없다. 로그인 뒤 이동 주소에 `/admin/memberships;jsessionid=…` 처럼 세션 id 가 붙는다. 주소가 브라우저 기록이나 로그, 공유된 링크에 남으면 세션이 샌다. `application.properties` 에 세션 쿠키 설정이 없다.

**해결 방법.**
1. `server.servlet.session.tracking-modes=cookie` 로 주소에 세션 id 를 붙이지 않는다.
2. 운영 프로필에서만 `server.servlet.session.cookie.secure=true` (로컬은 http 라 끈다). `same-site=lax` 도 넣는다.
3. 확인: 실제 Tomcat 에 로그인 요청을 보내 `Set-Cookie` 에 `Secure`·`SameSite` 가 있고 이동 주소에 `;jsessionid=` 가 없는지 본다. MockMvc 는 이 동작을 재현하지 못해서 `RANDOM_PORT` 테스트나 curl 로 확인한다.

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

### SCRUM-70 상품 누적 주문 수

**상황.** `product.total_order_count` 를 올리는 코드가 없다(`OrderServiceImpl` TODO). 상품 목록의 "많이 주문한 순"과 A01 카탈로그의 `popularity`(규칙 기반 추천의 인기순)가 시드 값에 멈춰 있다. DB 설계 문서는 `COMPLETED` 때 담은(`PICKED`) 수량만큼 올린다고 적어 두었다.

**해결 방법.**
1. 문 앞 배달 완료(`doorDelivered`) 트랜잭션에서 `PICKED` 품목의 수량만큼 `total_order_count` 를 올리는 UPDATE 를 한 번에 실행한다(품목마다 따로 부르지 않음).
2. 인기도가 바뀌어도 `catalog_version` 이 그대로면 앱 캐시(304)가 바뀌지 않는다. 매 주문마다 버전을 올리면 앱이 카탈로그를 너무 자주 받으므로, 하루 한 번 버전을 올리는 식으로 정한다.
3. 테스트: 배달 완료 뒤 담은 품목은 올라가고 품절 품목은 그대로인지.

### SCRUM-79 후기 요약 중복 생성

**상황.** 요약이 없거나 오래되면 상품 상세를 열 때마다 생성 작업이 큐(50개)에 들어간다. `ReviewSummaryGenerator.inProgress` 는 같은 상품이 동시에 두 번 도는 것만 막는다. 첫 작업이 끝난 뒤 큐에 남아 있던 같은 상품 작업이 다시 LLM 을 부른다. LLM 이 계속 실패하면 상세를 열 때마다 다시 부른다. (코드로 확인, 재현 안 함)

**해결 방법.**
1. `generateNow` 를 시작할 때 저장된 요약의 `based_on_count` 를 다시 읽고, 이미 최신이면 건너뛴다.
2. 실패하면 상품별로 10분 동안 다시 시도하지 않는다(실패 시각을 메모리에 둔다).
3. 테스트: 같은 상품 작업 두 개를 차례로 돌리면 LLM 가짜 클라이언트가 한 번만 불리는지.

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

- 시연 전에 고칠 것: SCRUM-71(계정 전환 시 알림 섞임), SCRUM-77(개인정보), SCRUM-75(500 응답). 셋 다 서버만 고치면 되고 앱 변경이 없다.
- 실제 운영 전에 반드시 고칠 것: SCRUM-78, SCRUM-73, SCRUM-72. 테스트 서버에서는 공격·부하가 없어 드러나지 않지만, 공개 서비스에서는 계정 탈취와 장애로 이어질 수 있다.
- 앱과 같이 움직여야 하는 것: SCRUM-69(읽음 API), SCRUM-78(새 오류 코드), SCRUM-80(`RECEIPT_MISMATCH`).
- 수치: 이 문서의 항목은 아직 고치지 않아 전후 수치가 없다(측정 안 함).
