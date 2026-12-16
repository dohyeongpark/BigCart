# 상품 후기 API (F10~F13)

Jira SCRUM-40. 고객이 받은 상품에 별점과 후기를 쓰고, 고치고, 지울 수 있게 했다.

## 배경

상품 상세는 최신 후기 5개를 보여 줬지만 후기를 쓰거나 고치는 API 가 없었다.
그래서 `product.rating_avg` 와 `product.review_count` 는 시드 SQL(`04_seed_review.sql`)이 한 번 계산한 값에서 바뀌지 않았다.
A02 요약은 후기 수가 늘어야 다시 만들어지는데, 후기를 늘릴 방법도 없었다.

## 변경 전과 변경 후

| 항목 | 변경 전 | 변경 후 |
| --- | --- | --- |
| 후기 목록 | 상품 상세에 최신 5개만 | `GET /api/products/{id}/reviews`. 페이지, 정렬 3가지(`LATEST`·`HIGHEST`·`LOWEST`) |
| 후기 작성 | 없음 (시드 후기만) | `POST /api/products/{id}/reviews`. 받은 품목(주문 `COMPLETED`, 품목 `PICKED`)에만, 품목당 하나 |
| 수정·삭제 | 없음 | `PUT`·`DELETE /api/reviews/{reviewId}`. 본인 후기만 |
| 상품 평점·후기 수 | 시드 때 한 번 계산 | 작성·수정·삭제 때마다 같은 트랜잭션에서 다시 계산 |
| 주문 상세 품목 | 품목 id 와 후기 여부가 없음 | `orderItemId`·`reviewId` 추가. 앱이 품목마다 "후기 쓰기"와 "후기 수정" 중 하나를 고른다 |
| 오류 코드 | 없음 | `REVIEW_ALREADY_WRITTEN` (409) |
| 후기 API 수 | 0 | 4 |
| 후기 쿼리 | `ProductMapper.selectRecentReviews` 1개 | `ReviewMapper` 10개. `OrderMapper.selectItems` 에 `review` LEFT JOIN 추가 |

## 설계에서 고른 것

| 문제 | 고른 방식 | 버린 방식 | 이유 |
| --- | --- | --- | --- |
| 같은 품목에 후기 두 번 | `uk_review_order_item` 유니크 키에 맡기고 `DuplicateKeyException` 을 409 로 바꾼다 | 저장 전에 SELECT 로 확인 | 확인과 저장 사이에 같은 요청이 또 와도 DB 가 하나만 받는다. 조회도 한 번 줄어든다 |
| 평점·후기 수 갱신 | `UPDATE product JOIN (SELECT COUNT(*), ROUND(AVG(rating), 1) ...)` 한 문장으로 매번 다시 센다 | 후기 수 +1·−1, 평균 증분 계산 | 몇 번 실행해도 결과가 같다. 값이 어긋나 있어도 다음 쓰기에서 바로잡힌다 |
| 같은 상품에 동시에 쓰기 | 쓰기 전에 `SELECT id FROM product WHERE id = ? FOR UPDATE` 로 상품 행을 잠근다 | 잠그지 않음 | 후기 INSERT 의 외래 키 검사는 상품 행에 공유 잠금을, 재계산 UPDATE 는 배타 잠금을 잡는다. 두 요청이 동시에 오면 서로 기다리다 교착되고 한 요청이 500 이 된다. 재현하지는 않았고 InnoDB 잠금 규칙으로 추론했다 |
| 정렬 | `ReviewSort` enum 값마다 ORDER BY 절을 갖고, XML 은 `${sort.orderBy}` 만 넣는다 | 정렬 문자열을 if 로 나눠 SQL 조각 고르기 | 사용자 입력이 `${}` 에 들어가지 않는다. 정렬을 하나 더하면 enum 값 하나만 늘어난다 |

## 비교

- 응답 시간·처리량: 측정 안 함.
- 테스트: `ReviewApiIntegrationTest` 3개 (Testcontainers MySQL 8.4, 로컬). 서버 전체 테스트는 68개에서 71개가 됐고 모두 통과한다 (`./mvnw -q test`).
- 테스트가 실제로 잡는지: 코드 6곳을 일부러 망가뜨려 돌렸다(받은 품목 조건, 본인 확인, `LOWEST` 정렬, 삭제 뒤 재계산, 주문 품목 `reviewId`, 중복 오류 변환). 두 번 나눠 돌렸고, 두 번 모두 3개 테스트가 각자 맡은 줄에서 실패했다.

## 결론

- 고객이 받은 상품에 후기를 남기고 고칠 수 있다. 상품 평점과 후기 수는 그때마다 실제 후기와 같아진다.
- 포기한 것: 재계산은 그 상품의 후기를 모두 읽는다. 후기가 아주 많은 상품은 쓰기가 느려질 수 있다(측정 안 함). 같은 상품의 후기 쓰기는 상품 행 잠금 때문에 한 번에 하나씩 처리된다.

## 관련

- Jira: SCRUM-40
- 커밋: 이 문서가 들어간 `SCRUM-40 feat: 상품평 API` 커밋 (브랜치 `feature/SCRUM-40-review-api`)

---

# A02 후기 요약 호출 대상 변경: Gemini → SSAFY GMS (2026-12-16)

## 배경

A02 후기 3줄 요약은 서버가 Google Gemini API 를 직접 불렀다. 팀이 쓸 수 있는 키는 SSAFY GMS(OpenAI 호환 Chat Completions 게이트웨이) 키이고, 앱의 A01 도 이미 GMS 를 쓴다. 키 하나로 두 AI 기능을 운영하려고 서버의 요약 클라이언트만 GMS 로 바꿨다.

## 변경 전

- `GeminiReviewSummaryClient`: `POST {Gemini}/models/{model}:generateContent`, 헤더 `x-goog-api-key`
- 요청: `systemInstruction` + `contents` + `generationConfig.responseJsonSchema`
- 응답: `candidates[0].content.parts[0].text` 의 JSON 을 파싱
- 설정: `bigcart.gemini.*`, 환경 변수 `GEMINI_API_KEY`·`GEMINI_MODEL`

## 변경 후

- `GmsReviewSummaryClient`: `POST https://gms.ssafy.io/gmsapi/api.openai.com/v1/chat/completions`, 헤더 `Authorization: Bearer {키}`
- 요청: `messages`(system·user) + `response_format`(`json_schema`, `strict: true`)
- 응답: `choices[0].message.content` 의 JSON 을 파싱
- 설정: `bigcart.gms.api-key`·`model`·`url`·`timeout`, 환경 변수 `GMS_API_KEY`·`GMS_MODEL`(기본 `gpt-5.4-nano`)·`GMS_URL`
- 그대로인 것: `ReviewSummaryClient` 인터페이스, 서비스·캐시·재생성 규칙, 프롬프트 문장, 3개 항목 스키마, 40자 자르기, 키가 없으면 요약 카드를 숨기는 동작

## 비교

| 항목 | 변경 전 | 변경 후 |
| --- | --- | --- |
| 호출 대상 | Google Gemini API | SSAFY GMS (OpenAI 호환) |
| 인증 | `x-goog-api-key` 헤더 | `Authorization: Bearer` |
| 구조화 응답 | `responseJsonSchema` | `response_format.json_schema` (strict). 스키마에 `additionalProperties: false` 추가 |
| 바뀐 클래스 | - | 클라이언트 1개 교체. 서비스·DTO·매퍼 변경 없음 |
| 운영 키 | Gemini 키를 따로 발급 | A01 과 같은 GMS 키 |
| 클라이언트 단위 테스트 | 2개 (응답 파싱) | 3개 (응답 파싱 2개 + 요청에 strict 스키마가 들어가는지 1개) |
| 서버 전체 테스트 | - | 81개 모두 통과 (`./mvnw -q clean test`, 로컬, Testcontainers MySQL 8.4) |
| 실제 키 호출 | - | 성공: 후기 4건 → 3줄 모두 40자 이내, 응답 약 2.5초(로컬에서 1회, `gpt-5.4-nano`) |
| 응답 시간·요약 품질(반복 측정) | 측정 안 함 | 측정 안 함 |

## 결론

- 운영에 필요한 AI 키가 GMS 하나로 줄었다. 앱·서비스 코드는 바뀌지 않았다.
- 2026-12-16 실제 GMS 키로 한 번 호출해 확인했다: 게이트웨이가 `response_format` 의 strict `json_schema` 를 그대로 넘기고 `gpt-5.4-nano` 가 세 항목을 모두 채워 돌려줬다. 응답 시간은 1회 값이라 대표값이 아니다.
- 포기한 것: Gemini 로 되돌리려면 클라이언트를 다시 써야 한다. 두 구현을 같이 두지 않았다.

## 관련

- Jira: SCRUM-31 (A02)
- 커밋: `SCRUM-31 refactor: A02 후기 요약을 Gemini 에서 SSAFY GMS 로 전환`

## 2026-12-17 덧붙임: 요약 한 줄 50자, 넘으면 자르지 않고 다시 만들기

### 배경

실제 GMS 요약에서 40자를 넘는 문장이 나왔고, 서버가 40자에서 잘라 "…드시려는 분께 좋"처럼 끝 글자만 남았다.

### 변경 전 / 후

| 항목 | 변경 전 | 변경 후 |
|---|---|---|
| 한 줄 최대 길이 | 40자 | 50자 (3줄 합계 최대 150자) |
| 길이를 적은 곳 | 상수 1곳 + 프롬프트 문장·스키마 설명 4곳에 숫자 40 직접 기입 | `ReviewSummaryPrompt.MAX_LINE_LENGTH` 한 곳. 프롬프트·스키마 설명은 이 값을 넣어 만든다 |
| DB 컬럼 | VARCHAR(100) | 그대로 (50자 수용) |
| 한도를 넘은 문장 | 한도에서 잘라 저장 ("…분께 좋") | 실패로 보고 1회 재시도, 그래도 넘으면 저장 안 함(다음 상세 조회 때 다시 만듦) |
| `GMS_MODEL=` 빈 값 | 빈 모델 이름으로 호출 → 요약 실패 | 기본 모델 `gpt-5.4-nano` 사용 |
| 서버 테스트 | 81개 통과 | 83개 통과 (`./mvnw -q clean test`, 로컬. 50자 초과 실패·빈 모델 기본값 2개 추가) |
| 실제 GMS 재생성 (로컬, 1회씩) | 37번 추천 문장이 40자에서 잘림 | 상품 37·63·115·18·72 모두 항목당 14~31자. 18·72 는 `GMS_MODEL=` 빈 값으로 실행해 `gpt-5.4-nano` 로 저장됨 |

### 결론

- 잘린 문장이 나올 여지가 줄었다. 길이를 바꿀 때 고칠 곳이 상수 하나가 됐다.
- 포기한 것: 모델이 계속 50자를 넘기면 요약 카드가 안 보이고, 상세 조회 때마다 GMS 를 다시 부른다(실측에서는 넘은 사례 없음).
- 앱 요약 카드 높이가 늘 수 있다. 앱 담당(A)에게 알린다.
