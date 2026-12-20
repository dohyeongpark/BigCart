# 같은 FCM 토큰이 여러 계정에 남지 않게 하기

- Jira: SCRUM-71 (2026-12-19 서버 점검에서 나온 문제)
- 커밋: 이 문서가 들어간 `SCRUM-71 fix: 같은 FCM 토큰이 여러 계정에 남지 않게 하기` 커밋 (브랜치 `feature/SCRUM-71-fcm-token-dedupe`)

## 배경

FCM 토큰은 폰(앱 설치) 하나에 붙는다. 계정이 아니다. 앱은 로그인 직후와 토큰이 바뀔 때 `PUT /api/members/me/fcm-token` 을 부르고, 서버는 그 토큰을 내 `users` 행에만 썼다.

한 폰에서 로그아웃 없이 다른 계정으로 로그인하면 같은 토큰이 두 계정에 남는다. 앱을 지웠다 다시 깔았거나 로그아웃 요청이 실패한 경우다. 그러면 앞 계정의 주문 알림이 제목·본문까지 그대로 그 폰으로 간다. 2026-12-20 에 앱이 쇼퍼 로그아웃 때도 `POST /api/auth/logout` 을 부르게 고쳤지만(서버가 토큰을 지운다), 로그아웃을 거치지 않는 전환은 막지 못한다.

## 변경 전 / 변경 후

한 폰(토큰 `T`)에서 고객 민지로 로그인한 뒤 로그아웃 없이 쇼퍼 계정으로 로그인한 경우.

| 항목 | 변경 전 | 변경 후 |
| --- | --- | --- |
| 민지 `users.fcm_token` | `T` 그대로 | `NULL` |
| 쇼퍼 `users.fcm_token` | `T` | `T` |
| 민지 주문 알림 | 그 폰으로 감 (쇼퍼가 민지의 주문 상태·제목·본문을 봄) | 보내지 않음. 알림함에는 쌓인다 |
| 쇼퍼 알림 | 그 폰으로 감 | 그 폰으로 감 |
| API 모양 (경로·요청·응답) | `204 No Content` | 그대로 |

민지가 다시 자기 폰에서 로그인하면 앱이 토큰을 다시 등록하므로 그때부터 알림을 받는다.

## 구조

| 항목 | 변경 전 | 변경 후 |
| --- | --- | --- |
| 토큰 등록 SQL | `UPDATE users SET fcm_token = ? WHERE id = ?` 하나 | 같은 토큰을 가진 다른 회원 행을 먼저 비우는 `clearFcmTokenOfOthers` 를 더해 두 문장 |
| 트랜잭션 | `MemberServiceImpl` 클래스의 `@Transactional` | 그대로. 두 문장이 한 트랜잭션에서 돈다 |
| 로그아웃 | `updateFcmToken(userId, null)` | 그대로 |

본문 4개 파일 수정(매퍼 인터페이스·XML, 서비스 인터페이스·구현), 테스트 1개 파일 수정.

```xml
<update id="clearFcmTokenOfOthers">
    UPDATE users SET fcm_token = NULL WHERE fcm_token = #{fcmToken} AND id &lt;&gt; #{userId}
</update>
```

## 인덱스를 만들지 않은 이유

`users.fcm_token` 에는 인덱스가 없어서 새 UPDATE 는 `users` 를 전부 훑는다.

- 회원 수가 적다. 시드는 12명(`02_seed_base.sql` 4명, `04_seed_review.sql` 8명)이다. 테스트 서버 회원 수는 세지 않았다.
- 토큰 등록은 로그인과 토큰 갱신 때만 불린다. 주문 흐름처럼 자주 불리지 않는다.
- 인덱스는 스키마 변경이라 운영 DB 마이그레이션이 따라온다. 이번 수정 범위에서 뺐다.
- 대가: MySQL 기본 격리 수준(REPEATABLE READ)에서는 인덱스 없이 훑는 UPDATE 가 훑은 행을 커밋까지 잠근다(MySQL 문서 "Locks Set by Different SQL Statements in InnoDB"). 이 트랜잭션은 UPDATE 두 번이라 짧다. 잠금 시간과 쿼리 시간은 측정 안 함.
- 회원이 수천 명 단위로 늘거나 토큰 등록이 느려지면 `fcm_token` 에 인덱스를 단다.

## 확인

- `NotificationApiIntegrationTest.같은_폰에서_다른_계정으로_토큰을_등록하면_앞_계정_알림은_그_폰으로_가지_않는다` (MockMvc + Testcontainers MySQL 8.4, 로컬). FCM 발송기는 기존 테스트처럼 `@MockitoBean` 이다.
  - 민지와 쇼퍼가 차례로 `PUT /api/members/me/fcm-token` 에 `shared-device` 를 등록한다.
  - 두 사람에게 알림을 하나씩 보낸다.
  - 쇼퍼 알림은 `shared-device` 로 가야 하고, 민지 알림은 가지 않아야 한다.
  - 변경 전 코드: 실패. `Wanted at most 0 times but was 1` (민지 알림이 그 폰으로 감).
  - 변경 후: 통과.
- 서버 테스트 전체 119개 통과(`./mvnw clean test`, 로컬, 새 테스트 1개 포함).
- 실제 FCM, 앱, 테스트 서버: 확인 안 함. 성능 수치: 측정 안 함.

## 결론과 포기한 것

- 한 폰에는 마지막으로 토큰을 등록한 계정의 알림만 간다. 로그아웃 요청이 실패하거나 앱을 지웠다 깔아도 앞 계정의 알림이 새어 나가지 않는다.
- 앞 계정이 그 폰을 진짜로 같이 쓰던 경우(가족이 한 폰으로 두 계정)에는 앞 계정이 FCM 을 못 받는다. 알림함에는 남는다. 한 폰에는 한 계정이라고 보고 받아들였다.
- FCM 이 `404 UNREGISTERED` 를 돌려줄 때 토큰을 지우는 일(`HttpV1FcmSender` 의 TODO)은 하지 않았다. 실제 FCM 으로 검증할 수 없어서다. 앱을 지운 폰의 토큰은 그 계정이 다른 폰에서 다시 등록하기 전까지 남고, 그 사이 발송은 FCM 에서 실패한다(한 번 재시도 후 로그만 남김).
