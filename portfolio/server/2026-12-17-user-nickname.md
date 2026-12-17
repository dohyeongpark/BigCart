# 회원 닉네임과 후기 작성자 표시

- Jira: SCRUM-65 (앱 작업은 SCRUM-64)
- 커밋: 이 문서가 들어간 `SCRUM-65 feat: 회원 닉네임` 커밋 (브랜치 `feature/SCRUM-65-user-nickname`)

## 배경

후기 API 의 `authorNickname` 은 이름만 닉네임이고 실제 값은 실명을 가린 "김○○"이었다. `users` 에 닉네임 컬럼이 없어서 성과 글자 수가 같은 작성자는 구분할 수 없었다.

## 변경 전 / 변경 후

| 항목 | 변경 전 | 변경 후 |
| --- | --- | --- |
| `users` | 닉네임 없음 | `nickname VARCHAR(20) NULL`, `uk_users_nickname` UNIQUE |
| `POST /api/auth/signup` | 이메일·비밀번호·이름·휴대폰·역할 | `nickname`(선택, 앞뒤 공백을 뺀 2~20자) 추가 |
| 닉네임 중복 확인 | 없음 | `GET /api/auth/nickname-check?nickname=` |
| `GET /api/members/me` | 닉네임 없음 | `nickname` 추가 (없으면 null) |
| 후기 작성자(상품 상세·후기 목록) | 항상 가린 이름 | 닉네임, 없으면 가린 이름 |
| 오류 코드 | `EMAIL_DUPLICATED` | `NICKNAME_DUPLICATED`(409) 추가 |

## 구조

| 문제 | 고른 방식 | 이유 |
| --- | --- | --- |
| 닉네임 규칙 | `member/domain/Nickname` 한 곳 | 가입과 중복 확인이 같은 규칙을 쓴다 |
| 작성자 표시 이름 | `ProductReviewRowDto.toDto()` 한 곳 | 상품 상세와 후기 목록이 같은 값을 보여준다. `ProductServiceImpl.maskAuthor` 는 지웠다 |
| 동시에 같은 값으로 가입 | `DuplicateKeyException` 문구 끝의 키 이름으로 이메일과 닉네임을 나눈다 | 같은 트랜잭션에서 다시 조회하면 REPEATABLE READ 스냅샷 때문에 먼저 커밋된 행이 안 보일 수 있다(추론, 재현하지 않음) |

## 확인

- 서버 테스트 87개 통과(`./mvnw clean test`, 로컬, Testcontainers MySQL 8.4). 새 테스트는 3개다.
- 일부러 망가뜨려 보기: 닉네임 저장 삭제, 항상 가린 이름 표시는 각각 테스트가 실패했다. 가입 전 중복 조회를 빼도 UNIQUE 키에 걸려 `NICKNAME_DUPLICATED` 가 나왔고, 여기서 키 구분까지 빼면 실패했다.
- 운영 변경 스크립트: 이전 스키마와 시드를 넣은 MySQL 8.4 에 `2026-12-17_add_user_nickname.sql` 을 실행했다. `SHOW CREATE TABLE users` 가 새 `01_schema.sql` 과 같았고, 기존 회원 12명은 닉네임이 NULL 로 남았다.
- 성능 수치: 측정 안 함. 닉네임을 넣은 가입은 조회가 1번 늘었다.

## 결론과 포기한 것

- 닉네임을 정한 회원은 후기에서 서로 구분되고, 정하지 않은 회원은 전과 똑같이 보인다.
- 기존 회원이 닉네임을 정하거나 바꾸는 API 는 없다. 가입할 때만 정할 수 있다.
- 컬럼 정렬 규칙(`utf8mb4_0900_ai_ci`) 때문에 대소문자만 다른 닉네임은 같은 닉네임으로 본다.
