# 알림 삭제 API 추가

- Jira: SCRUM-85 (관련: SCRUM-20 앱 알림함 삭제 버튼, SCRUM-81 명세 정리)
- 커밋: 이 문서가 들어간 `SCRUM-85 feat: 알림 삭제 API 추가` 커밋 (브랜치 `feature/SCRUM-85-notification-delete`)

## 배경

명세 9장에는 `DELETE /api/notifications/{id}`(알림 삭제)가 있지만 서버에는 `GET /api/notifications` 하나뿐이었다. 그래서 고객도 쇼퍼도 알림함에서 알림을 지울 수 없었다. 앱(SCRUM-20)은 서버 API 가 생기면 알림함에 삭제 버튼을 붙이기로 했다. SCRUM-69(읽음 처리)와 SCRUM-81(명세 정리) 설명에도 "삭제 API 가 없다"가 적혀 있었다.

2026-12-20 박도형이 삭제 API 를 만들기로 정했다. 읽음 처리(SCRUM-69)는 이번 범위가 아니다.

## 변경 전 / 변경 후

| 요청 | 변경 전 | 변경 후 |
| --- | --- | --- |
| 내 알림 지우기 `DELETE /api/notifications/{id}` | 경로가 없어 404 `NOT_FOUND` | 204, 알림함 목록에서 빠짐 |
| 남의 알림 id 로 지우기 | 경로가 없어 404 `NOT_FOUND` | 404 `NOT_FOUND`("알림을 찾을 수 없어요."), 주인의 알림함에 그대로 남음 |
| 없는 알림 id 로 지우기 | 경로가 없어 404 `NOT_FOUND` | 404 `NOT_FOUND`, 남의 알림과 같은 응답 |
| 알림 API 수 | 1개(조회) | 2개(조회, 삭제) |

## 남의 알림을 403 이 아니라 404 로 답하는 이유

| 방식 | 남의 알림 | 없는 알림 | 쿼리 수 |
| --- | --- | --- | --- |
| 먼저 조회하고 작성자 비교 (후기 삭제 방식) | 403 `FORBIDDEN` | 404 `NOT_FOUND` | 조회 1 + 삭제 1 |
| 조건부 삭제 (이번 선택) | 404 `NOT_FOUND` | 404 `NOT_FOUND` | 삭제 1 |

후기는 상품 화면에서 누구나 보는 글이라 후기 id 가 있는지 숨길 이유가 없다. 알림은 받은 사람만 보는 글이다. 403 과 404 를 나누면 남의 알림 id 가 있는지 알 수 있다. 주문 상세도 같은 이유로 남의 주문을 `NOT_FOUND` 로 답한다(`OrderServiceImpl.loadOwnedOrder`). 그래서 `WHERE id = ? AND user_id = ?` 한 문장으로 지우고, 지운 행이 0 이면 `NOT_FOUND` 로 답한다. 조회와 삭제 사이에 다른 요청이 끼어들 틈도 없다.

## 구조

| 항목 | 변경 전 | 변경 후 |
| --- | --- | --- |
| `NotificationController` | `getMyNotifications` | `deleteMine` 추가 (`@DeleteMapping("/{notificationId}")`, 204) |
| `NotificationService(Impl)` | 조회·발송 | `deleteMine(userId, notificationId)` 추가. 지운 행이 0 이면 `BusinessException(NOT_FOUND)` |
| `NotificationMapper.xml` | 조회·저장 | `DELETE FROM notification WHERE id = #{id} AND user_id = #{userId}` 추가 |
| 스키마·오류 코드 | `notification` 테이블, `ErrorCode.NOT_FOUND` | 그대로. 새 테이블·칼럼·인덱스·오류 코드 없음 |

`id` 가 기본 키라 삭제는 행 하나만 찾는다. 인덱스를 더할 필요가 없다. 본문 5개 파일 수정, 테스트 1개 파일 수정.

## 확인

- `NotificationApiIntegrationTest` 에 2개를 더했다(MockMvc + Testcontainers MySQL 8.4, 로컬).
  - `내_알림을_지우면_204이고_알림함에서_빠진다`: 변경 전 코드에서 실패(`expected: 204 but was: 404`). 변경 후 통과.
  - `남의_알림을_지우려_하면_404이고_주인의_알림함에_남는다`: 변경 전에도 경로가 없어 404 라 통과한다. 그래서 쿼리에서 `AND user_id = #{userId}` 를 잠시 빼고 돌려 봤다. 결과는 `expected: 404 but was: 204` 로 실패했다. 주인 확인이 빠지면 이 테스트가 잡는다. 확인 뒤 쿼리를 되돌렸다.
- 서버 테스트 전체 23개 클래스 120개 통과(`./mvnw clean test`, 로컬 Mac, 1분 11초). 변경 전 118개에 새 2개를 더한 수다.
- 앱 화면, 배포 서버: 확인 안 함. 성능 수치: 해당 없음, 측정 안 함.

## 결론과 포기한 것

- 고객과 쇼퍼 모두 자기 알림을 하나씩 지울 수 있다. 남의 알림은 지울 수 없고, 있는지도 알 수 없다.
- 같은 알림을 두 번 지우면 두 번째는 404 다. 앱은 404 를 이미 지운 것으로 보고 목록에서 빼면 된다(SCRUM-20 후속).
- 지운 알림은 되살릴 수 없다. 알림함 행은 상태 변경을 알린 사본이고, 주문 이력(`order_status_history`)은 그대로 남는다.
- 전체 삭제와 여러 개 한꺼번에 삭제는 만들지 않았다. SCRUM-20 은 알림 하나에 삭제 버튼을 붙이는 작업이라 한 건 삭제로 충분하다.
- 쇼퍼 앱에는 아직 알림함 화면이 없다. API 는 역할을 가리지 않으므로 쇼퍼 화면이 생기면 같은 API 를 쓴다.
