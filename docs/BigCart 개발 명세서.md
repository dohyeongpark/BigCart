# BigCart 개발 명세서

Dec 11, 2026 · @박도형

## 1. 프로젝트 개요

BigCart는 회원권 없는 사용자가 앱으로 주문하면 인증 쇼퍼가 창고형 매장에서 대신 장을 봐 문 앞으로 전달하는 O2O 장보기 대행 앱이다. 필수 구현은 **온디바이스 AI 1개 이상**과 **생성형 AI API 활용**이며, 나머지 기능은 팀 판단으로 범위를 정한다.

| 항목 | 내용 |
| --- | --- |
| PJT 명 | BigCart — 멤버십 없이 누리는 창고형 매장 장보기 대행 |
| 단계 | Final PJT (O2O 기반 스마트 스토어 시스템) |
| 진행일자 | 2026. 12. 11 \~ 12. 24 |
| 팀 | 팀장 국가희, 팀원 박도형 (Pair, GitLab) |
| 대상 매장 | 코스트코 대구점, 코스트코 대구혁신도시점 2곳. 두 매장 모두 대구점 상품 목록을 공통으로 쓴다 (시연용 식품 위주 데이터) |
| 구성 | Android 앱(고객·쇼퍼 공용), Spring Boot 서버, 쇼퍼 회원권 인증용 관리자 웹 |
| 사용자 역할 | 고객(CUSTOMER), 쇼퍼(SHOPPER) — 한 앱에서 역할별 화면 분기 / 관리자(ADMIN) — 관리자 웹 |

### 목표

- Gemma 기반 온디바이스 에이전트(도구 호출 + RAG + 출력 검증)로 자연어 요청을 실제 매장 상품 장바구니로 바꾸고, 대화와 구매 이력을 서버로 보내지 않는다.
- 생성형 AI API로 상품 후기를 3줄(제품 특징 두 줄·추천 대상 한 줄)로 요약해 대용량 구매 실패 부담을 줄인다.
- 주문 → 쇼퍼 배정 → 품목별 장보기 → 결제·정산 → 배송 → 수령의 6단계를 FCM 푸시로 공유한다.
- 기존 관통 과제의 회원·상품·주문·상품평·스탬프, 위치 기능을 BigCart 흐름에 맞게 재사용·변형한다.

### 범위 밖

- 실제 PG 결제: 모의 결제로 승인·확정·부분 환불 흐름만 구현한다.
- 배송 중 쇼퍼 실시간 위치 추적: 추후 쇼퍼 GPS 기능을 확장해 추가한다.
- 경로 기반 배송 거리 판정: 현재는 직선거리로 판정하고, 추후 경로 API를 붙인다.
- 웹소켓 기반 화면 갱신: FCM 과, 화면이 보이는 동안의 10초 재조회(고객 주문 상세, 소분 구매 탭)만 쓴다.
- Beacon(F21): 사용하지 않는다 (담당 강사 확인).
- 관리자 웹의 회원 관리·통계: 관리자 웹은 쇼퍼 회원권 사진 승인·반려만 다룬다.
- 화면 디자인 완성도: 기능 흐름 중심으로 구현한다.

## 2. 개발 환경 및 시스템 구조

앱(Kotlin)과 Spring Boot 서버, MySQL로 구성하고, AI는 기기 안의 Gemma 에이전트(A01)와 서버에서 호출하는 SSAFY GMS(A02)로 나눈다. 관리자 웹은 서버에 함께 둔다.

| 구분 | 기술 |
| --- | --- |
| Android | Kotlin, Jetpack Compose, MVVM, Coroutines/Flow, Retrofit2, Room, Navigation, DataStore |
| On-Device AI | MediaPipe LLM Inference API(또는 LiteRT-LM) + Gemma 계열 1B급 int4, RAG 검색(온디바이스 임베딩 또는 키워드 검색, 스파이크에서 결정), ML Kit Text Recognition(한국어) |
| 모바일 특화 | Google Maps SDK, Fused Location·Geofencing, Firebase Cloud Messaging |
| Server | Java 17, Spring Boot 3, Spring Security + JWT, MyBatis(또는 JPA), springdoc-openapi(Swagger), Firebase Admin SDK |
| 관리자 웹 | 서버에 포함한 단순 웹 페이지 (제안: Thymeleaf) — 쇼퍼 회원권 사진 승인·반려만 |
| DB | MySQL 8 |
| 생성형 AI API | SSAFY GMS (OpenAI 호환 Chat Completions, 기본 모델 gpt-5.4-nano, 구조화 출력) |
| 협업·도구 | GitLab, Android Studio, IntelliJ 또는 STS |

&#91;embedded content: BigCart 시스템 구조 · 앱, 서버, 외부 서비스\]

앱은 REST(JWT 인증)로 서버와 통신하고, 서버는 상태가 바뀔 때마다 FCM으로 고객·쇼퍼 기기에 푸시를 보낸다. AI 장보기 대화와 구매 이력은 앱 밖으로 나가지 않고, 영수증은 사진을 올리지 않고 기기가 읽은 숫자만 보낸다.

## 3. 요구사항 명세

우선순위는 4단계다. **필수**는 반드시 구현(AI 2종), **기본**은 BigCart 흐름이 돌아가기 위한 최소 기능, **추가**·**심화**는 기본 완료 후 진행한다. 번호는 기존 관통 명세의 F번호를 유지하고, BigCart 전용은 A(AI)·S(쇼퍼)·O(주문 흐름)·M(관리자)로 붙인다. **★ 중요 검증**은 구현 난도가 높아 가장 먼저 테스트할 항목이다.

| 순번 | 분류 | 요구사항명 | 상세 | 우선순위 |
| --- | --- | --- | --- | --- |
| A01 | AI | 온디바이스 AI 장보기 | Gemma 에이전트가 자연어 요청을 도구 호출·RAG로 처리하고, 출력 검증을 거친 실제 카탈로그 상품만 장바구니 후보로 제안한다 | 필수 ★ 중요 검증 |
| A02 | AI | AI 후기 3줄 요약 | 후기 5개 이상인 상품을 생성형 AI API로 제품 특징 두 줄과 추천 대상 한 줄, 3줄로 요약한다 | 필수 |
| A03 | AI | 영수증 인식 | 온디바이스 OCR로 품목·수량을 읽어 기기에서 주문과 대조하고, 사진 없이 일치 품목 수·품목별 금액·합계 숫자만 서버에 기록한다 | 기본 |
| F01 | 상품 | 매장별 상품 목록 | 매장을 고르고 카테고리별 상품과 누적 주문 수 기준 인기 상품을 본다 (두 매장 상품 목록 공통) | 기본 |
| F02 | 회원 | 회원가입 | 이메일·비밀번호·이름·휴대폰·역할(고객/쇼퍼) 입력. 쇼퍼는 앱이 기기에서 회원권 카드를 확인한 뒤 사진을 제출한다 | 기본 |
| F03 | 회원 | 이메일 중복 확인 | 가입 시 이메일 중복 여부를 확인한다 | 기본 |
| F04 | 회원 | 로그인 유지 | JWT를 발급하고 로그아웃 전까지 자동 로그인을 유지한다 | 기본 |
| F05 | 회원 | 로그아웃 | 토큰을 지우고 FCM 토큰을 서버에서 해제한다 | 기본 |
| M01 | 관리자 | 회원권 사진 인증 | 관리자 웹에서 쇼퍼가 제출한 사진을 보고 승인·반려한다. 승인은 1년 동안 유효하고, 심사가 끝나면 사진을 지운다 | 기본 |
| F06 | 주문 | 장바구니·주문 | 문 앞 배송지를 정하고, 결제 예정 금액(상품+수수료+배송비)을 모의 승인해 주문한다 | 기본 |
| F07 | 회원 | 회원 정보 조회 | 회원 정보, 등급·Stamp, 최근 주문을 함께 조회한다 | 기본 |
| F08 | 주문 | 주문 상세 조회 | 상태, 품목별 진행(대기/담음/품절), 금액 내역(상품·수수료·배송비·품절 환불·최종)을 보여준다 | 기본 |
| F09 | 상품 | 상품 상세 조회 | 이름, 이미지, 단가, 용량, 단위당 가격, 누적 주문 수를 출력한다 | 기본 |
| O01 | 주문 | 6단계 상태 공유 | 접수→배정→장보기→결제→배송→수령 상태를 FCM으로 알린다 | 기본 |
| O02 | 주문 | 품절 차액 환불 | 품절 품목은 대체 없이 주문에서 빼고 차액을 환불한다 | 기본 |
| O03 | 주문 | 전 품목 품절 자동 취소 | 모든 품목이 품절되면 주문을 자동 취소하고 수수료·배송비까지 전액 환불한 뒤 고객에게 알린다 | 기본 |
| O04 | 주문 | 주문 취소 | 쇼퍼 배정 전(접수 상태)에만 고객이 취소할 수 있다 | 기본 |
| S01 | 쇼퍼 | 주문 수락 | 승인된 쇼퍼가 대기 주문을 수락한다 | 기본 |
| S02 | 쇼퍼 | 매장 도착 · 장보기 시작 | GPS로 매장 도착을 감지하면 쇼퍼에게 푸시를 보내고, 쇼퍼가 \[장보기 시작\]을 눌러 시작한다 | 기본 |
| S03 | 쇼퍼 | 품목별 장보기 처리 | 품목마다 담음/품절을 누르면 고객에게 바로 알린다 | 기본 |
| S04 | 쇼퍼 | 결제 완료 처리 | 영수증 인식(A03) 결과를 기기에서 확인하고 결제를 완료한다. 최종 금액은 주문 금액(품절 환불 반영) 기준 | 기본 |
| F10\~F13 | 상품평 | 상품평 CRUD | 수령 완료한 품목에 별점과 후기를 등록·조회·수정·삭제 (본인 글만 수정·삭제) | 추가 |
| F14 | 등급 | Stamp 등급 | 주문 1건 수령 완료마다 Stamp 1개를 쌓고, 등급별로 수수료를 할인한다 | 심화 |
| F15 | 비기능 | API 문서 | Swagger(springdoc)로 REST API 문서를 제공한다 | 기본 |
| F16 | 모바일 | 위치 판정 | 매장 위치·거리 표시, 문 앞 배송 가능 거리(직선 20km) 판정 | 기본 |
| F17 | 모바일 | FCM 알림 | 상태 변경·품절·자동 취소를 FCM으로 보내고, 알림함은 서버에 저장한다 | 기본 |
| F18 | 모바일 | 길 찾기·전화 | Intent로 매장 길 찾기와 전화 걸기를 제공한다 | 추가 |
| F19 | Network | ~~픽업존 NFC 배달 인증~~ | 제외 (2026-12-14 픽업 수령 제거) | — |
| F20 | Network | ~~NFC 태깅 시 앱 실행~~ | 제외 (2026-12-14 픽업 수령 제거) | — |
| F22 | 주문 | 재주문 | 최근 주문을 장바구니로 다시 담는다 (같은 상품은 수량만 증가) | 추가 |

F21(Beacon 알림)은 사용하지 않는다.

## 4. AI 기능 상세

### A01. 온디바이스 AI 장보기 (필수 ★ 중요 검증)

① 요구사항번호: A01 (필수 — On Device AI)

② 사용자가 "일주일 아침거리, 5만 원 이내로 담아줘"처럼 말하면, 기기 안의 Gemma 에이전트가 카탈로그를 검색해 장바구니 후보를 제안한다. 작은 모델의 실수는 앞뒤의 가드와 검증 단계(하네스)로 막는다. 대화와 구매 이력은 서버로 보내지 않는다.

③ 처리 단계 (하네스)

1. **카탈로그 동기화**: 앱 실행 시 `GET /api/catalog?version=` 으로 공통 상품 목록(id, 이름, 카테고리, 가격, 용량, 태그, 사진 주소)를 받아 Room에 캐시한다. 버전이 같으면 받지 않는다.
2. **입력 가드**: 길이 제한(제안: 200자), 장보기와 무관한 요청 거절, 예산·기간·인원 숫자는 규칙(정규식)으로 먼저 추출한다.
3. **계획 + RAG 검색**: 요청을 "채울 칸(슬롯)"으로 나눈다(상황·어울림 사전, 사전에 없으면 Gemma 계획 1회). 슬롯마다 기기 카탈로그에서 키워드 하이브리드 검색(2-gram·동의어·IDF)으로 후보를 찾는다. 내 주문 이력 검색은 TODO. 자세한 내용은 `docs/ai/A01_RAG_design.md`.
4. **Gemma 1회 선택**: 후보표(최대 25행, 번호·이름·용량·가격·슬롯)를 주고 모델은 `{"pick":[[번호,수량],...]}` 만 출력한다. 하네스가 번호를 상품 id 로 바꾼다. 추천은 0~5개(관련 상품이 없을 때만 0), 예산이 남으면 최대 15개까지 채우고 처음 5개만 보인다(2026-12-15 결정, 2026-12-21 구현).
5. **출력 검증**: 카탈로그에 없는 ID는 제거하고, 이름·가격은 카탈로그 값으로 덮어쓴다(모델이 만든 숫자는 표시하지 않음). 합계가 예산을 넘으면 마지막에 추가된 후보부터 뺀다. 예산 최적 조합 알고리즘은 보류한다.
6. **사용자 확인**: 후보 카드를 체크박스(기본 해제)로 보여주고, 체크한 상품 합계와 예산을 함께 표시한다. 결과 아래 "장바구니에 담아드릴까요?" + [모두 담기]/[선택한 것만 담기]. 장바구니에 이미 있으면 수량을 더한다.
7. **후속 요청**: "다른 거/더 보여줘"는 이번 세션에서 보여 준 상품을 모두 빼고 다시 고르고, "더 저렴하게"(예산 ×0.8, 싼 순), "과일 추가"(슬롯 추가), "다시 추천"(직전 결과 제외)은 3\~6단계를 다시 실행한다. 사용자가 직접 물은 품목이 카탈로그에 없으면 "OO은 매장 상품에 없어요"라고 안내하고, 사전이 넓힌 품목(조리도구·장식 등)은 조용히 뺀다.
8. **실패 처리**: 선택 형식이 틀리면 다시 시도하고, 3회 실패하면 규칙 기반 선택(슬롯 순서대로 슬롯당 1개씩 예산까지)으로 대체한다. 전체 인기 상품으로 채우지 않는다. 모델 파일이 없어도 같은 경로로 동작한다.

④ 기술 구성

| 항목 | 내용 |
| --- | --- |
| 추론 런타임 | MediaPipe LLM Inference API (또는 후속인 LiteRT-LM) |
| 모델 | Gemma 계열 1B급 instruction 모델, int4 양자화 (스파이크 결과로 확정) |
| 도구 호출 | JSON 형식 함수 호출 프롬프트 + 파서 (온디바이스 도구 호출 지원 라이브러리 사용 여부는 스파이크에서 결정) |
| RAG 검색 | 온디바이스 임베딩 또는 키워드 검색 (스파이크에서 결정) |
| 로컬 저장 | Room (카탈로그 캐시, 내 주문 이력) |
| 모델 배포 | 시연용은 기기에 미리 복사, 모델 파일이 없으면 규칙 기반 추천만 사용 |

⑤ **★ 중요 검증 항목 (12.12 스파이크)**

- [ ] 테스트 기기에서 Gemma 모델 로딩 시간과 응답 시간을 잰다.
- [ ] 도구 호출 형식 준수율을 잰다 (예시 요청 20개 중 올바른 호출 비율).
- [ ] RAG 검색 방식(임베딩 vs 키워드)을 정확도·속도로 비교해 정한다.
- [ ] 출력 검증 후 남는 후보 수와 예산 사용률을 확인한다.
- [ ] 기준에 못 미치면 모델 역할을 조건 추출로 줄이는 대안으로 전환할지 팀이 결정한다.

⑥ 완료 기준

- 비행기 모드에서도 추천이 동작한다 (카탈로그 캐시가 있는 경우).
- 후보는 모두 카탈로그에 있는 상품이고, 표시 가격은 카탈로그 가격이며, 합계는 예산을 넘지 않는다.
- 테스트 기기에서 첫 응답 5초 이내, 진행 중에는 생성 중 표시 (목표치, 스파이크 후 조정).
- 화면에 "기기 안에서 처리돼요 · 대화 내용은 서버로 보내지 않아요" 문구를 표시한다.

### A02. AI 후기 3줄 요약 (필수 — 생성형 AI API)

① 요구사항번호: A02 (필수 — 생성형 AI API)

② 상품 상세 화면에서 후기를 제품 특징 두 줄과 추천 대상 한 줄, 3줄로 요약해 보여준다(2026-12-22 에 장점·아쉬운 점·추천 대상에서 바꿨다). 제품 특징의 둘째 줄에는 여러 사람이 아쉬워한 점이나 양이 많아서 생기는 일처럼 사기 전에 알아 둘 점을 쓴다. 요약은 서버가 SSAFY GMS 로 만들고 DB에 캐시한다. API 키는 서버에만 둔다.

③ 처리 단계

1. `GET /api/products/{id}` 를 호출하면 서버는 캐시된 요약(`review_summary`)을 함께 반환한다.
2. 후기가 **5개 미만**이면 요약하지 않고 요약 카드를 숨긴다. 후기가 적으면 요약이 후기 한두 개에 치우쳐 품질이 떨어지기 때문이다.
3. 마지막 생성 후 후기가 5개 늘 때마다 서버가 비동기로 다시 생성한다. 응답은 기다리지 않고 기존 값을 바로 준다.
4. 입력은 상품 이름과 최근 후기 최대 100개(평점+본문)이며, 출력은 구조화 응답(JSON 스키마)으로 받는다.
   - 모델 출력: `{ "feature": "알이 크고 고소해서 아침마다 한 줌 먹기 좋다고 해요", "goodToKnow": "양이 많아서 나눠 담지 않으면 금방 눅눅해질 수 있대요", "recommendedFor": "간식으로 요거트에 올려 먹으려는 분" }` (각 50자 이내)
   - 앱에 주는 값: `reviewSummary` 는 `{ "features", "recommendedFor", "analyzedCount" }` 이고, `features` 는 `feature` 와 `goodToKnow` 를 줄바꿈으로 이은 두 줄이다. 요약이 없으면 null 이다.
5. API 실패 시 1회 재시도하고, 그래도 실패하면 요약 카드를 숨긴다.

④ 표시 규칙

- "AI가 후기 N개를 요약했어요", "Gemini로 요약한 내용이에요" 문구를 함께 표시한다.
- 프롬프트 원문은 저장소 `docs/prompts/` 에 보관한다 (최종 제출물).

⑤ 시연 데이터

- 후기는 가상 데이터로 만들고, 시연할 상품마다 5개 이상 넣는다. 가상 데이터는 `is_seed` 컬럼으로 구분한다.

### A03. 영수증 인식 (기본 — 두 번째 온디바이스 AI)

① 요구사항번호: A03

② 쇼퍼가 영수증을 찍으면 기기 안에서 OCR로 품목·수량을 읽어 주문과 대조하고, 쇼퍼가 그 결과를 보고 확인한다. 영수증 사진은 기기 밖으로 보내지 않는다. 서버는 대조·검증을 하지 않고, 기기가 계산한 숫자 3가지(일치 품목 수, 품목별 영수증 금액, 영수증 합계)를 기록만 한다(2026-12-14 확정, 2026-12-21 사진 없이 숫자만 올리도록 변경). 매장 가격은 앱 가격과 다를 수 있으므로 대조 기준은 품목명·수량이고 가격은 참고로만 보여 준다. 고객 결제 금액은 주문 금액 기준이며 가격 차이는 고객에게 청구하지 않는다. 기록한 영수증 숫자는 참고용이라 결제·환불 계산에 쓰지 않는다.

③ 처리 단계

1. 카메라 가이드(영수증 테두리)로 촬영한다.
2. ML Kit Text Recognition(한국어)으로 글자와 글자 위치를 얻는다.
3. 품목명·수량·금액 줄과 합계 줄을 찾아, 주문 품목과 이름 유사도·수량으로 대조한다(기기).
4. 결과를 "일치 3/3 · 합계 ○○원"처럼 보여주고, 불일치·인식 실패 품목은 쇼퍼가 직접 확인한다.
5. 쇼퍼가 \[결제 완료 처리\]를 누르면 앱이 숫자 3가지를 서버에 보낸다. 사진은 보내지 않는다.
   - 일치 품목 수
   - 품목별 영수증 금액. 못 읽은 품목은 보내지 않고, 쇼퍼가 직접 고친 금액은 보낸다.
   - 영수증 합계. 합계 줄을 못 읽었으면 보내지 않는다.
6. 서버는 대조나 금액 검증 없이 저장한다. 같은 주문에 다시 보내면 앞에 보낸 내용을 모두 덮어쓴다.
7. 앱이 이어서 결제 완료를 요청하면 서버가 `PAID` 상태로 바꾼다. 영수증 숫자 저장은 결제의 필수 조건이 아니다(OCR 미완성 상태에서도 흐름을 진행할 수 있게). 저장에 실패해도 결제는 진행한다.

## 5. 기본 기능 상세

### 회원·쇼퍼 인증 (F02\~F05, F07, M01)

- 회원가입은 이메일·비밀번호·이름·휴대폰·역할(고객/쇼퍼)과 닉네임(선택)을 받는다. 필수값이 비면 가입 버튼이 비활성화된다.
- 닉네임은 앞뒤 공백을 뺀 2~20자이고 비속어가 없어야 하며 다른 회원과 겹칠 수 없다. 정하지 않으면 후기 작성자는 가린 이름(예: "김○○")으로 보인다.
- 닉네임은 가입한 뒤에도 정하거나 바꿀 수 있고, 지울 수는 없다. 가입·변경·닉네임 확인은 같은 글자 수·비속어 규칙을 쓴다. 이미 저장된 닉네임은 다시 검사하지 않는다.
- 비속어는 서버의 단어 목록(`server/src/main/resources/nickname/`)으로 찾는다. 대소문자와 사이에 넣은 숫자·기호·공백은 무시하고 비교하며, 우연히 글자가 겹치는 평범한 말은 허용 목록에 둔다.
- 프로필 사진은 고객과 쇼퍼 모두 올리고, 바꾸고, 지울 수 있다. JPG·PNG·WebP 10MB 이하만 받는다. 후기를 보는 누구에게나 작성자 사진이 보이므로 사진 주소는 로그인 없이 열린다. 바꾸거나 지우면 서버가 옛 사진 파일을 지운다.
- 이메일 입력이 끝나면 중복을 확인하고, 중복이면 입력란 아래에 "이미 가입된 이메일이에요"를 표시한다.
- 로그인은 고객·쇼퍼 공용이다. 서버가 JWT와 `role`을 돌려주고, 앱은 토큰을 DataStore에 저장해 재실행 시 역할별 홈으로 바로 이동한다. 로그아웃하면 토큰을 지우고 서버의 FCM 토큰을 해제한다.
- 한 폰에서 계정을 바꿔도 상단바 알림과 앱 아이콘 숫자는 지금 로그인한 계정 것만 보인다. 로그아웃하거나 로그인이 만료되면 모두 지우고, 고객이 로그인하면 안 읽은 알림 수를 소리 없이 다시 띄운다. 알림함을 열면 사라진다.
- 쇼퍼는 가입 후 회원권을 인증한다. 앱이 먼저 기기에서 카드를 확인하고, 통과하면 그 사진을 서버에 제출한다. 관리자가 관리자 웹에서 승인하기 전까지는 로그인해도 "인증 대기 중" 화면만 보인다. 반려되면 사유를 보여주고 다시 제출할 수 있다.
- 승인은 1년 동안 유효하다. 승인일 + 1년이 되는 날(`validUntil`)까지 쓸 수 있고, 다음 날부터 만료(`EXPIRED`)라 사진을 다시 제출해 승인받아야 한다. 만료되거나 다시 심사 중이면 수락 대기 주문을 보거나 수락할 수 없지만, 이미 맡은 주문은 끝까지 처리할 수 있다.
- 회원권 사진은 심사에만 쓴다. 승인하거나 반려하면 서버가 사진 파일을 지운다.
- 관리자 웹은 관리자 로그인, 승인 대기 목록, 사진 보기, \[승인\]·\[반려(사유)\] 화면만 둔다. 결과는 FCM으로 쇼퍼에게 알린다.
- 마이 화면은 회원 정보, 등급·Stamp, 최근 주문을 한 번의 호출(`GET /api/users/me`)로 받는다.

### 매장·상품 (F01, F09)

- 홈 상단에서 매장(코스트코 대구점 / 대구혁신도시점)을 고른다. 두 매장은 같은 상품 목록(대구점 기준)을 쓰고, 매장 선택은 쇼퍼가 장을 볼 장소와 배송 거리 판정에 쓴다.
- 카테고리 탭과 검색을 제공하고, "지금 많이 담는 상품"은 `total_order_count` 내림차순 상위 10개다.
- 상품 상세는 이름, 이미지, 단가, 용량, 단위당 가격, 평균 평점, 누적 주문 수, AI 후기 요약(A02), 후기 목록, 수량 선택, 장바구니 담기로 구성한다.

### 금액 규칙

```
상품 금액      = Σ(단가 × 수량)
대행 수수료    = 상품 금액 × 10% × (1 − 등급 할인율)
배송비        = 3,500원 (악천후 등 도로 상황 할증 시 4,500원)
결제 예정 금액 = 상품 금액 + 대행 수수료 + 배송비
최종 결제 금액 = 결제 예정 금액 − 품절 차액
```

- 수수료율(10%), 배송비(3,500원), 할증 배송비(4,500원), 할증 적용 여부는 바뀔 수 있으므로 코드에 고정하지 않고 서버 설정값으로 둔다.
- 결제는 모의 결제다. 주문 시 결제 예정 금액을 승인하고, 결제 완료(`PAID`)에서 최종 금액으로 확정하며 차액은 부분 환불으로 처리한다.
- 수수료는 등급 할인을 적용한 뒤 100원 단위로 올린다(SCRUM-102, 2026-12-22). 예: 1,234원 → 1,300원.
- 일부 품절: 품절 품목 금액(단가 × 수량)만 환불한다. 수수료는 다시 계산하지 않는다.
- 품목은 대기(PENDING)에서 담음·품절로 한 번만 처리하고 되돌리지 않는다.
- 전 품목 품절: 주문을 자동 취소하고 수수료·배송비를 포함해 전액 환불한다.
- 모든 금액 계산은 서버가 하고 앱은 표시만 한다. 주문서의 금액은 `POST /api/orders/quote` 로 받는다.

### 장바구니·주문 (F06, F08, O01\~O04)

- 장바구니는 회원별로 서버(`cart_item`, `/api/cart`)에 저장한다. 같은 회원이면 다른 폰에서도 같은 장바구니가 보이고, 한 폰에서 계정을 바꿔 로그인하면 그 회원의 장바구니로 바뀐다.
- 앱은 폰(Room)에도 회원별로 저장해 두고 화면에는 이 값을 보여준다. 담기·수량 변경·삭제는 폰에 먼저 저장하고 바로 서버로 보낸다. 연결이 안 되면 폰에 남겨 두었다가 로그인하거나 앱을 켤 때, 장바구니 화면을 열 때, 장바구니를 또 바꿀 때 다시 보낸다. 주문이 끝나면 주문한 상품만 앱이 장바구니에서 뺀다.
- 서버에는 회원별 배송지 목록(`user_address`, 최대 10개)과 API(`/api/addresses`)가 있다(2026-12-22). 앱 주문서의 "배송지 변경"에서 조회·추가·삭제·기본 지정을 한다. 배송지 이름은 선택 입력(20자)이고, 비우면 "새 배송지"로 저장된다.
- 수령 방식은 문 앞 배송 하나다(2026-12-14 픽업존 수령 제거). 배송지가 선택한 매장에서 **직선거리 20km(약 30분) 이내**일 때만 가능하다. 창고형 매장이 외곽에 있는 점을 반영한 값이다. 범위 밖이면 주문할 수 없고 사유를 보여준다(`OUT_OF_DELIVERY_RANGE`).
- 주문 상세 화면은 6단계 진행 바, 품목별 상태(대기/담음/품절), 금액 내역, 담당 쇼퍼, 주문번호, 배송지를 보여준다.
- 배송 중(`DELIVERING`)인 주문 상세에는 배달 현황 막대를 보여준다(2026-12-23). 매장이 왼쪽 끝, 내 문 앞이 오른쪽 끝이고, 막대 위에서 쇼퍼의 프로필 사진이 내 프로필 사진 쪽으로 다가온다. 소분 주문에서 쇼퍼가 다른 배송지를 먼저 들르더라도 막대에는 쇼퍼와 나만 보이고 다른 고객은 보여 주지 않는다. 먼저 들를 곳이 남아 있으면 "다른 배송지 N곳을 먼저 들른 뒤 와요."라고 한 줄로만 알린다. 프로필 사진이 없으면 사람 아이콘을 그린다.
- 배달 현황의 위치(%)는 서버가 정하고 앱은 그리기만 한다. 길은 매장 → 나보다 먼저 받는 배송지 → 내 문 앞을 직선으로 이은 것이다. 쇼퍼 앱이 60초 안에 보낸 위치가 있으면 다음 배송지까지 남은 직선거리로 놓고 "실시간 위치"로 표시한다. 없으면 마지막으로 아는 지점(출발한 매장, 배달을 마친 앞 배송지, 마지막으로 받은 위치)에서 시속 20km 로 왔다고 추정하고 "예상 위치"로 표시한다. 추정은 그 구간의 90% 에서 멈춘다.
- 고객에게는 쇼퍼 위치(%), 쇼퍼와 내 프로필 사진, 먼저 들를 남은 배송지 수만 준다. 쇼퍼의 좌표, 그리고 소분 주문의 다른 고객이 누구이고 어디 사는지(이름·사진·주소)는 주지 않는다. 쇼퍼 위치는 서버 메모리에만 두고 DB 에 저장하지 않는다.
- 품절 처리 원칙: 대체 상품은 두지 않는다. 대체하면 추가 결제나 가격 변동이 생길 수 있기 때문이다. 품목이 품절되면 주문에서 빼고 환불 금액을 갱신한 뒤 고객에게 푸시를 보낸다.
- 모든 품목이 품절이면 주문을 자동 취소하고 "모든 상품이 품절돼 주문이 취소됐어요 · 전액 환불돼요" 알림을 보낸다.
- 고객은 쇼퍼 배정 전(접수 상태)에만 주문을 취소할 수 있다. 그 뒤에는 취소 버튼을 숨긴다.
- 화면 갱신은 FCM 을 기본으로 쓴다. 주문 상세 화면이 열려 있을 때 FCM 데이터 메시지를 받으면 다시 조회하고, 화면에 다시 들어올 때도 서버에서 새로 조회한다. FCM 이 늦거나 오지 않을 때를 대비해 고객 주문 상세와 소분 구매 탭은 화면이 보이는 동안 10초마다도 다시 조회한다.

### 소분 구매

묶음 상품을 여러 고객이 낱개로 나눠 산다. 자세한 규칙은 `docs/BigCart 소분 구매 서버 작업.md` 에 있다.

- 고객이 매장 하나와 나눌 상품 1~5개를 골라 방을 만든다(`TODO:` 5개는 임시 상한). `product.share_unit_count` 에 낱개 수가 있는 상품만 나눌 수 있다(36개).
- 개당 가격은 묶음 가격 ÷ 낱개 수를 100원 단위로 올린 값이고, 방을 만든 때의 값으로 고정한다. 수수료와 배송비는 참여자마다 일반 주문과 같은 규칙으로 낸다.
- 주문(모의 결제)하면 참여한다. 한 사람은 한 방에 주문을 하나만 가질 수 있다. 참여자는 방의 상품 가운데 필요한 것만 고른다. 인원 제한은 없고, 모든 상품의 주문 수량이 낱개 수와 같아지면 방이 다 찬다.
- 모집 중에는 수량을 고치거나 방에서 나갈 수 있고, 나가면 전액 환불한다. 방이 다 차면 둘 다 할 수 없다. 주문 취소 API 는 소분 주문을 언제나 거절한다.
- 배송일은 방을 만든 날의 2일 뒤부터 처음 오는 토요일이고, 모집은 전날 밤 12시에 끝난다. 그때까지 안 찼거나, 다 찼지만 배송일 낮 12시까지 수락한 쇼퍼가 없으면 자동 취소하고 전액 환불한다.
- 쇼퍼에게는 다 찬 방만 방마다 1건으로 보인다. 한 건을 수락하면 방의 주문을 모두 맡는다. 매장 도착·담음·품절·결제·배송 출발은 방 전체에, 문 앞 사진은 주문마다 적용된다. 배송지는 매장에서 가까운 순으로 보여 준다. 한 상품이 품절이면 그 상품만 환불하고, 산 것이 모두 품절된 주문만 취소한다.
- 방 목록과 방 상세는 모든 고객에게 같은 값이라 여러 기기가 함께 바뀌어야 한다. 방이 만들어지거나 참여·수량 수정·나가기·삭제·자동 취소·품절 취소로 바뀌면 서버가 모든 고객 기기에 화면 갱신용 FCM(`type: SPLIT_ROOM_CHANGED`, `roomId`, 제목 없음, 알림함에 남기지 않음)을 보낸다. 앱은 소분 구매 탭이 보이는 동안 이 신호를 받으면 바로, 받지 못해도 10초마다 방 목록을 다시 받는다.

### 쇼퍼 (S01\~S04)

- 쇼퍼 홈은 수락 대기 주문 목록(매장, 품목 수, 금액, 배송 지역)이다. 수락하면 `ASSIGNED`가 되고, 동시 수락은 조건부 업데이트(`WHERE status='PLACED'`)로 한 명만 성공시킨다. 실패한 쇼퍼에게는 "이미 배정된 주문이에요"를 보여준다.
- 매장 도착: 쇼퍼 앱이 GPS 지오펜스(매장 반경, 제안 200m) 진입을 감지하면 "매장에 도착했어요 · 장보기를 시작할까요?" 알림을 띄운다. 쇼퍼가 \[장보기 시작\]을 누르면 서버가 좌표를 다시 검증한 뒤 `SHOPPING`으로 바꾼다. 이 GPS 기능은 추후 배송 위치 추적에도 쓴다.
- 품목은 매장 구역(냉장·유제품, 베이커리 등)별로 묶여 표시되고, 품목마다 \[담음\] \[품절\] 버튼이 있다. \[품절\]은 확인 후 처리한다.
- 모든 품목을 처리하면 \[영수증 찍기\]가 열리고, 기기의 A03 대조 결과를 확인해 \[결제 완료 처리\]하면 `PAID`가 된다. 영수증 숫자를 서버에 저장하는 것은 결제 조건이 아니다.
- &#91;배송 출발\]로 `DELIVERING`, \[배달 완료\](문 앞 사진)로 `COMPLETED` 처리한다.
- 배송 중에는 쇼퍼 앱이 10초마다 위치를 서버로 보낸다(`POST /api/shopper/location`, 2026-12-23). 지도 앱을 보는 동안에도 보내도록 포그라운드 서비스로 돌리고, 보내는 동안 "배달 중 · 위치를 보내고 있어요" 알림을 띄운다. 서버가 배송 중인 주문이 없다고 답하면 멈춘다. 위치 권한이 없거나 보내지 못해도 배달은 그대로 진행되고, 고객 화면은 서버가 추정한 위치를 보여준다.

## 6. 주문 상태 흐름

주문 상태는 서버의 `orders.status` 하나로 관리하고, 앱의 6단계 진행 바는 이 값을 그대로 표시한다.

&#91;embedded content: 주문 상태 전이 · 6단계 + 취소\]

고객 취소는 접수(`PLACED`) 상태에서만 된다. 소분 주문은 취소할 수 없고, 모집 중일 때 방에서 나갈 수 있다. 방이 차기를 기다리는 소분 주문도 `PLACED` 다. 품절은 품목 단위(`order_item.status`: 대기/담음/품절)로 처리되어 주문은 계속 진행되고, 모든 품목이 품절일 때만 주문이 자동 취소된다. 모든 전이는 서버에 저장된 뒤 고객에게 FCM 알림을 보낸다.

## 7. 추가·심화 기능

기본 기능과 A01·A02가 끝난 뒤 아래 순서로 진행한다. 일정이 부족하면 아래쪽부터 뺀다.

1. ~~픽업존 NFC (F19, F20)~~: 2026-12-14 픽업 수령을 없애면서 제외했다.
2. **길 찾기·전화 (F18)**: 매장 상세에서 길 찾기(지도 앱 Intent)와 전화 걸기를 연다.
3. **상품평 CRUD (F10\~F13)**: 수령 완료한 주문의 품목에만 후기를 쓸 수 있다. 후기 개수 변화는 A02 요약 재생성 조건에 반영된다.
4. **재주문 (F22)**: 주문내역에서 \[다시 담기\]를 누르면 해당 주문 품목을 장바구니에 넣는다. 같은 상품은 수량만 더한다.
5. **Stamp 등급 (F14)**: 주문 1건이 `COMPLETED`가 될 때마다 Stamp 1개를 쌓는다. 취소된 주문은 적립하지 않는다. 등급별 수수료 할인율은 아래 제안값을 쓴다(서버 `StampGrade`). 할인은 견적·주문 시점의 등급으로 정하고 주문의 `discount_rate`에 남긴다. 등급 이름은 API에서 `WELCOME`·`SILVER`·`GOLD`·`VIP`로 준다.

| 등급 | 누적 Stamp | 수수료 할인 (제안) |
| --- | --- | --- |
| 웰컴 | 0\~2 | 0% |
| 실버 | 3\~9 | 10% |
| 골드 | 10\~19 | 20% |
| VIP | 20 이상 | 30% |

배송 중 쇼퍼 위치 추적, 경로 API 기반 배송 거리, 웹소켓 기반 화면 갱신은 추후 과제다. 기획안 로드맵의 소분파티(공동 구매)는 2026-12-22 에 소분 구매(5장)로 넣었다. 묶음 배정, 다른 창고형 매장 제휴, 품절 대체 추천은 이번 범위에서 제외한다.

## 8. 데이터 모델 (MySQL)

기존 관통 테이블(user, product, orders, order\_detail, comment, stamp)을 바탕으로 쇼퍼 인증·매장·품목 상태·AI 요약·알림·찜·장바구니·소분 방 테이블을 추가한다. 상품은 두 매장 공통이라 테이블 하나로 둔다. DDL 스크립트는 최종 제출물에 포함한다.

| 테이블 | 주요 컬럼 | 비고 |
| --- | --- | --- |
| user | id(PK), email(UNIQUE), password\_hash, name, nickname(UNIQUE, NULL 허용), profile\_image\_url(NULL 허용), phone, role(CUSTOMER/SHOPPER/ADMIN), stamp\_count, fcm\_token, created\_at | 비밀번호는 BCrypt |
| shopper\_membership | id(PK), user\_id(FK), card\_image\_url, status(PENDING/APPROVED/REJECTED), reject\_reason, reviewed\_at | 관리자 웹 승인 대상. 만료(EXPIRED)는 저장하지 않고 reviewed\_at + 1년으로 계산. 심사가 끝나면 사진 파일은 지우고 주소 값만 남김 |
| store | id(PK), name, address, lat, lng, tel, arrive\_radius\_m, delivery\_radius\_km | 대구점·대구혁신도시점 2건, 배송 반경 20km |
| product | id(PK), name, category, zone, price, unit\_desc, unit\_price, share\_unit\_count, image, tags, total\_order\_count, rating\_avg, review\_count | 두 매장 공통(store\_id 없음), zone은 쇼퍼 화면 구역 묶음용. share\_unit\_count는 소분 구매 때 묶음을 나누는 낱개 수이고, NULL이면 소분할 수 없는 상품 |
| split\_room | id(PK), store\_id(FK), host\_id(FK), title, status(OPEN/FULL/CANCELED), delivery\_date, closes\_at, created\_at | 소분 방. 모인 수량과 참여 인원은 저장하지 않고 취소되지 않은 orders 에서 센다 |
| split\_room\_product | id(PK), split\_room\_id(FK), product\_id(FK), bundle\_price, bundle\_count, unit\_price | 소분 방에서 나누는 상품. 가격과 낱개 수는 방을 만든 때의 값 |
| orders | id(PK), customer\_id, shopper\_id, store\_id, split\_room\_id(FK, 일반 주문은 NULL), status, address, address\_lat, address\_lng, request\_note, delivery\_date, delivery\_slot, item\_amount, fee, delivery\_fee, refund\_amount, final\_amount, receipt\_total, receipt\_match\_count, delivery\_photo\_url, created\_at | 금액은 원 단위 정수, receipt\_total·receipt\_match\_count는 기기가 계산한 값을 기록만 함(참고용) |
| order\_item | id(PK), order\_id(FK), product\_id(FK), quantity, unit\_price, status(PENDING/PICKED/SOLD\_OUT), receipt\_price | 주문 시점 단가를 복사해 보관. receipt\_price는 기기가 읽은 영수증 줄 금액을 기록만 함(참고용, 못 읽은 품목·품절은 NULL, 대조는 기기) |
| order\_status\_history | id(PK), order\_id, status, changed\_by, changed\_at | 6단계 진행 바 시각 표시 |
| review | id(PK), user\_id, product\_id, order\_item\_id, rating, content, is\_seed, created\_at, updated\_at | is\_seed는 가상 후기 표시 |
| review\_summary | product\_id(PK), features, recommended\_for, based\_on\_count, model, updated\_at | A02 캐시. features 는 제품 특징 두 줄(줄바꿈으로 구분) |
| stamp\_history | id(PK), user\_id, order\_id, created\_at | 주문 1건당 1행 |
| notification | id(PK), user\_id, type, title, body, order\_id, created\_at, read\_at | 알림함 (서버 저장). read\_at 이 NULL 이면 안 읽음 |
| wishlist | user\_id(PK, FK), product\_id(PK, FK), created\_at | 고객이 찜한 상품. 한 상품을 한 번만 찜할 수 있음(기본키), 찜한 순서는 created\_at |
| cart\_item | user\_id(PK, FK), product\_id(PK, FK), quantity(1\~999), created\_at | 회원별 장바구니. 고객 한 명에 상품 하나당 한 줄(기본키), 담은 순서는 created\_at. 이름·가격은 product에서 읽음 |
| user\_address | id(PK), user\_id(FK), label, zonecode, road\_address, detail, recipient\_name, recipient\_phone, is\_default, created\_at | 회원별 배송지. 최대 10개, 기본 배송지는 하나. 주문에는 주소를 복사함 |
| app\_setting | setting\_key(PK), setting\_value | fee\_rate, delivery\_fee, surcharge\_fee, surcharge\_on |

기기 로컬(Room)에는 `catalog_cache`(상품 스냅샷), `cart_item`(회원별 장바구니 사본. 위 서버 테이블과 이름은 같지만 아직 못 보낸 변경도 담는다), `my_order_history`(A01 RAG 검색용)를 둔다.

## 9. REST API 명세

모든 API는 `/api` 아래 JSON으로 주고받고, 인증은 `Authorization: Bearer {JWT}` 다. Swagger UI(`/swagger-ui.html`)로 문서를 제공한다(F15). 쇼퍼 API는 요청자가 승인된 쇼퍼이고 해당 주문의 담당자인지 검사한다.

경로는 앱 `core/network/api` 의 Retrofit 인터페이스를 기준으로 맞췄다(2026-12-14). "앱 미연결"은 서버에는 두지만 앱 Retrofit 에 아직 없는 API 다.

| Method | URI | 설명 | 요구사항 |
| --- | --- | --- | --- |
| POST | /api/auth/signup | 회원가입 `{email, password, name, phone, role, nickname}`. `role` 을 생략하면 CUSTOMER, `nickname` 은 선택(앞뒤 공백을 뺀 2~20자, 비속어 불가) | F02 |
| GET | /api/auth/email-check?email= | 이메일 중복 확인 | F03 |
| GET | /api/auth/nickname-check?nickname= | 닉네임 확인(글자 수·비속어·중복) `{available}`. 2~20자가 아니면 INVALID\_INPUT, 비속어가 있으면 NICKNAME\_NOT\_ALLOWED, 이미 쓰는 닉네임이면 `available` 이 false | F02 |
| POST | /api/auth/login | 로그인 (JWT, role 반환) | F04 |
| POST | /api/auth/logout | 로그아웃 (FCM 토큰 해제) | F05 |
| POST | /api/auth/find-email, /password-reset/code, /password-reset/verify, /password-reset | 아이디 찾기·비밀번호 재설정 (TODO: 범위 확정 전) | — |
| GET | /api/members/me | 내 정보(`nickname`·`profileImageUrl` 은 없으면 null) + `stampCount`·`grade`·`feeDiscountPercent`·`stampsToNextGrade`(VIP면 null) + 최근 주문 | F07, F14 |
| PUT | /api/members/me/nickname | 닉네임 변경 `{nickname}` → 204. 비었거나 2~20자가 아니면 INVALID\_INPUT, 비속어가 있으면 NICKNAME\_NOT\_ALLOWED, 다른 회원이 쓰면 NICKNAME\_DUPLICATED | F07 |
| PUT | /api/members/me/profile-image | 프로필 사진 올리기·바꾸기(multipart `image`) → 200, 내 정보와 같은 응답. `profileImageUrl` 은 `/uploads/profile/파일명` 이고 앱이 서버 주소를 앞에 붙인다. 바꾸면 주소도 바뀐다. 비었거나 JPG·PNG·WebP 가 아니거나 10MB 를 넘으면 INVALID\_INPUT (앱 미연결) | F07 |
| DELETE | /api/members/me/profile-image | 프로필 사진 지우기 → 204. 사진이 없어도 204 (앱 미연결) | F07 |
| PUT | /api/members/me/fcm-token | FCM 토큰 등록 (같은 토큰을 가진 다른 계정의 토큰은 해제) | F17 |
| GET | /api/notifications | 알림함 목록(최신 50개). 알림마다 `read` 는 읽음 여부 | F17 |
| DELETE | /api/notifications/{id} | 알림 삭제 → 204. 본인 알림만 지운다. 없는 알림과 남의 알림을 나누지 않고 둘 다 NOT\_FOUND | F17 |
| POST | /api/notifications/read-all | 내 알림을 모두 읽음으로 → 204. 알림함을 열 때 부른다. 여러 번 불러도 결과가 같다 | F17 |
| GET | /api/wishlist | 내 찜 목록(고객). 상품 목록의 상품 한 개와 같은 모양 `{id, name, category, price, imageUrl, unit, orderCount}` 의 배열을 가장 최근에 찜한 순으로 준다. 페이지 없음. 상품 목록·상세 응답에는 찜 여부가 없으므로 앱은 이 목록의 `id` 로 하트를 칠한다 (앱 미연결) | — |
| PUT / DELETE | /api/wishlist/{productId} | 찜하기·찜 풀기(고객) → 204. 여러 번 불러도 결과가 같다(이미 찜한 상품을 또 찜하거나 찜하지 않은 상품을 풀어도 204). 없는 상품이나 푸드코트 메뉴를 찜하면 NOT\_FOUND (앱 미연결) | — |
| GET | /api/cart | 내 장바구니(고객). 상품 목록의 상품 한 개에 수량을 더한 `{id, name, category, price, imageUrl, unit, orderCount, quantity}` 의 배열을 먼저 담은 순으로 준다. 없으면 `[]`. `price` 는 지금 상품 가격이다. 합계는 주지 않으니 금액은 `POST /api/orders/quote` 로 받는다 | F06 |
| PUT | /api/cart/{productId} | 담기·수량 바꾸기(고객) `{quantity}` → 204. `quantity` 는 더할 수량이 아니라 최종 수량(1\~999)이고, 없거나 벗어나면 INVALID\_INPUT. 이미 담은 상품이면 수량만 바뀌고 순서는 그대로다. 없는 상품이나 푸드코트 메뉴면 NOT\_FOUND | F06 |
| DELETE | /api/cart/{productId} | 장바구니에서 빼기(고객) → 204. 담지 않은 상품이나 없는 상품이어도 204. 주문해도 서버는 장바구니를 비우지 않는다 | F06 |
| GET | /api/addresses | 내 배송지 목록(고객) `{id, label, zonecode, roadAddress, detail, recipientName, recipientPhone, isDefault}` 의 배열. 기본 배송지가 먼저, 나머지는 추가한 순. 없으면 `[]` | F06 |
| POST | /api/addresses | 배송지 추가(고객) `{label, zonecode, roadAddress, detail?, recipientName?, recipientPhone?}` → 201과 저장한 배송지. 첫 배송지는 기본이 된다. 10개가 차 있으면 ADDRESS\_LIMIT\_EXCEEDED | F06 |
| PUT / DELETE | /api/addresses/{addressId} | 수정(추가와 같은 본문, 빠진 선택 값은 지워짐) → 200과 바뀐 배송지 / 삭제 → 204. 기본 배송지를 지우면 가장 먼저 추가한 것이 기본이 된다. 없거나 남의 배송지면 NOT\_FOUND (앱은 아직 수정 화면이 없음) | F06 |
| PUT | /api/addresses/{addressId}/default | 기본 배송지로 지정(고객) → 204. 여러 번 불러도 결과가 같다. 없거나 남의 배송지면 NOT\_FOUND | F06 |
| POST | /api/shoppers/membership | 회원권 사진 제출(multipart `image`) → PENDING. 앱이 기기에서 카드를 확인한 뒤에 부른다. 심사 중이거나 승인이 유효하면 INVALID\_STATUS, 반려·만료 뒤에는 다시 제출할 수 있다 | F02, M01 |
| GET | /api/shoppers/membership | 내 회원권 상태 `{status, rejectReason, submittedAt, reviewedAt, validUntil}`. `status` 는 PENDING·APPROVED·REJECTED·EXPIRED, `validUntil` 은 승인이 유효한 마지막 날(yyyy-MM-dd, APPROVED·EXPIRED 일 때만). 미제출이면 값이 모두 null | F02, M01 |
| GET·POST | /admin/login, POST /admin/logout | 관리자 웹 로그인·로그아웃 (Thymeleaf, 세션) | M01 |
| GET | /admin/memberships | 승인 대기 목록·사진 보기 (관리자 웹) | M01 |
| POST | /admin/memberships/{id}/approve, /reject | 승인·반려(사유) (관리자 웹, 폼) | M01 |
| GET | /api/stores | 매장 목록(위치·전화 포함) | F16, F18 |
| GET | /api/products?storeId=&category=&keyword=&page=&size= | 상품 목록 (두 매장 공통). 인기 상품 조회 방식은 TODO | F01 |
| GET | /api/catalog?version= | 온디바이스용 카탈로그 스냅샷(버전이 같으면 304). 상품마다 사진 주소 `imageUrl`(없으면 null) | A01 |
| GET | /api/products/{productId} | 상품 상세 + AI 요약. 상품 설명 `description`(코스트코 몰 설명에서 배송 안내를 뺀 글자, 줄은 `\n`, 없으면 null)과 상품정보제공 고시 `notices`(`[{name, value}]`, 코스트코 몰 표시 순서, 없으면 `[]`) (앱 미연결) | F09, A02 |
| GET | /api/products/{id}/reviews?sort=&page=&size= | 후기 목록(로그인 불필요). 작성자 `authorNickname` 은 닉네임, 없으면 가린 이름("김○○"). `authorProfileImageUrl` 은 작성자 프로필 사진 주소, 없으면 null(상품 상세의 `reviews` 도 같다). sort: `LATEST`(최신순, 기본)·`HIGHEST`(별점 높은 순)·`LOWEST`(별점 낮은 순) | F11 |
| POST | /api/products/{id}/reviews | 후기 등록 `{orderItemId, rating(1~5), content(1000자 이하)}`. 수령 완료(주문 `COMPLETED`·품목 `PICKED`)한 내 품목만, 품목당 하나 | F10 |
| PUT / DELETE | /api/reviews/{reviewId} | 후기 수정 `{rating, content}`·삭제(본인만, 남의 후기는 FORBIDDEN). 등록·수정·삭제 때 상품 평점·후기 수를 다시 계산 | F12, F13 |
| POST | /api/orders/quote | 결제 예정 금액 계산 (배송 거리·등급 할인·할증). 응답에 할인에 쓴 `grade`·`feeDiscountPercent` 포함 | F06, F14, F16 |
| GET | /api/delivery-slots | 오늘부터 2주 후까지의 배송 날짜와 고를 수 있는 시간(고객). 요일 제한은 없고, 오늘은 고를 시간이 남아 있을 때만 들어간다 `[{date, times: ["11:00", …]}]`. 시간은 11:00~20:00 정각이고 3시간이 안 남은 시간은 뺀다 (앱 미연결) | F06 |
| POST | /api/orders | 주문 생성 + 모의 승인 (`PLACED`). `deliveryDate`(yyyy-MM-dd)·`deliveryTime`(HH:mm) 은 함께 보내거나 둘 다 생략한다. 2주를 넘긴 날짜나 11:00~20:00 정각이 아닌 시간이면 INVALID\_INPUT, 3시간이 안 남은 시간이면 DELIVERY\_SLOT\_CLOSED | F06 |
| GET | /api/orders | 내 주문 목록. 주문마다 `totalAmount`(승인 금액 − 환불액, 취소면 0)·`refundAmount`(환불액, 없으면 0)·`deliveryDate`·`deliveryTime`(소분 주문은 null)·`splitRoom`(`{roomId, title, status, collectedCount, totalCount, closesAt}`, 일반 주문은 null) | F07, F22 |
| GET | /api/orders/{orderId} | 주문 상세(품목 상태·금액·이력). 품목마다 `orderItemId`·`reviewId`(후기를 안 썼으면 null)·`imageUrl`(상품 사진 주소, 없으면 null). `deliveryDate`·`deliveryTime`·`splitRoom` 은 목록과 같다. 배송 중(`DELIVERING`)이면 배달 현황 `delivery`(`{progressPercent, estimated, shopperProfileImageUrl, myProfileImageUrl, remainingStopsBeforeMe}`)가 오고 그 밖의 상태는 null 이다. `progressPercent` 는 쇼퍼 위치(매장 0, 내 문 앞 100 인 막대에서 0\~99), `estimated` 는 쇼퍼 앱의 위치가 60초 안에 오지 않아 서버가 시간으로 추정했으면 true, `remainingStopsBeforeMe` 는 소분 주문에서 쇼퍼가 나보다 먼저 들를 배송지 가운데 아직 배달하지 않은 곳의 수(일반 주문은 0)다. 먼저 받는 고객이 누구인지는 주지 않는다 | F08, O01, F10 |
| POST | /api/orders/{orderId}/cancel | 주문 취소 (`PLACED`에서만). 소분 주문은 언제나 ORDER\_NOT\_CANCELABLE | O04 |
| GET | /api/split-rooms/products | 나눌 수 있는 상품 전체(고객) `[{id, name, spec, imageUrl, bundlePrice, bundleCount, unitPrice}]` | — |
| GET | /api/split-rooms | 소분 방 목록(고객). 모집 중인 방이 위, 다 찬 방이 아래, 각각 최신순. 닫혔거나 배송일이 지난 방은 빠진다 | — |
| GET | /api/split-rooms/{roomId} | 소분 방 상세(고객) `{id, title, status, store, products: [{product, collectedCount, myQuantity}], memberCount, deliveryFee, deliveryDate, closesAt, isHost, myOrderId}`. 닫힌 방도 준다 | — |
| POST | /api/split-rooms | 방 만들기 `{title, storeId, productIds}` → 방. 제목은 30자까지, 비우면 "함께 나눠요". 나눌 수 없는 상품이면 INVALID\_INPUT | — |
| DELETE | /api/split-rooms/{roomId} | 방 삭제 → 204. 방장만(아니면 FORBIDDEN), 모집 중이고 다른 참여자가 없을 때만. 방장의 주문은 전액 환불 | — |
| POST | /api/split-rooms/{roomId}/quote | 수량별 금액 `{items: [{productId, quantity}], latitude?, longitude?}` → `{items: [{productId, quantity, unitPrice, amount}], itemsAmount, serviceFee, deliveryFee, totalAmount, deliveryAvailable, deliveryUnavailableReason}` | — |
| POST | /api/split-rooms/{roomId}/orders | 참여(주문 + 모의 승인) `{items: [{productId, quantity}], address, latitude, longitude, requestNote?}` → `{orderId}`. 배송 시간은 정하지 않는다 | — |
| PATCH | /api/split-rooms/{roomId}/orders/me | 내 수량 수정 `{items: [{productId, quantity}]}` → 방. 최종 수량이고 뺀 상품은 사지 않는다. 모집 중에만 | — |
| DELETE | /api/split-rooms/{roomId}/orders/me | 방에서 나가기 → 204. 모집 중에만, 전액 환불 | — |
| GET | /api/shopper/orders/available | 수락 대기 주문. 각 주문에 매장 좌표 `storeLatitude`·`storeLongitude`, `deliveryDate`·`deliveryTime`(소분 주문은 null)·`splitRoom`(`{roomId, title, status, products: [{productId, productName, bundlePrice, bundleCount}], orders: [{orderId, customerName, items: [{productId, productName, quantity}], address, distanceFromStoreM, status}]}`, 일반 주문은 null) 포함. `splitRoom.status` 는 방 전체의 주문 상태, `orders` 는 매장에서 가까운 순이다. 수락 전에는 `address` 가 동네까지만 나오고 `distanceFromStoreM` 은 null 이다. 소분 방은 다 찬 방만 방마다 1건 | S01 |
| GET | /api/shopper/orders | 내가 맡은 주문 | S01 |
| GET | /api/shopper/orders/{orderId} | 쇼퍼용 주문 상세. 매장 좌표 `storeLatitude`·`storeLongitude`, 품목마다 `imageUrl`, 목록과 같은 `splitRoom` 포함(쇼퍼 동작 API 응답도 같은 모양). 소분 주문의 품목과 금액은 방 전체의 것(상품마다 1묶음)이다 | S02, S03 |
| POST | /api/shopper/orders/{orderId}/accept | 수락 → `ASSIGNED`. 소분 주문이면 수락·도착·담음·품절·결제·배송 출발이 방의 주문 전체에 적용된다 | S01 |
| POST | /api/shopper/orders/{orderId}/arrive | \[장보기 시작\] + 좌표 → 반경 검증 후 `SHOPPING` | S02 |
| POST | /api/shopper/orders/{orderId}/items/{orderItemId}/pick | 품목 담음 | S03 |
| POST | /api/shopper/orders/{orderId}/items/{orderItemId}/sold-out | 품목 품절 (차액 환불, 전 품목 품절 시 자동 취소) | S03, O02, O03 |
| POST | /api/shopper/orders/{orderId}/receipt | JSON: 기기가 계산한 `matchedCount`(필수)·`recognizedTotal`(선택)·`itemPrices`(선택, `orderItemId`별 영수증 줄 금액, 담은 품목만) → 기록만 함(금액 검증 없음, 다시 보내면 덮어씀, 사진은 받지 않음) | S04, A03 |
| POST | /api/shopper/orders/{orderId}/pay | 결제 완료 → `PAID`, 차액 확정 | S04 |
| POST | /api/shopper/orders/{orderId}/depart | 배송 출발 → `DELIVERING`. 소분 주문이면 방 전체가 출발한다 | O01 |
| POST | /api/shopper/orders/{orderId}/door-delivered | 문 앞 배달 완료 사진(multipart) → `COMPLETED`, Stamp 적립. 소분 주문도 배송지마다 부른다 | O01, F14 |
| POST | /api/shopper/location | 배송 중 쇼퍼의 지금 위치 `{latitude?, longitude?}` → `{delivering}`. 배송 중(`DELIVERING`)인 주문이 있으면 서버 메모리에 기억하고(DB 저장 없음) 고객 주문 상세의 `delivery` 계산에만 쓴다. 위치를 못 얻었으면 좌표 없이 보내고, 그때는 계속 보낼지만 답한다. `delivering` 이 false 면 배송 중인 주문이 없으니 앱은 보내기를 멈춘다. 위도·경도 중 하나만 있거나 범위를 벗어나면 INVALID\_INPUT, 쇼퍼가 아니면 FORBIDDEN | O01 |
| GET | /api/shopper/settlements?period= | 배달비 정산 내역. `period`: `DAY`(기본값, 오늘), `WEEK`(이번 주 월~일), `MONTH`(이번 달 1일~말일), 한국 날짜 기준. 완료한 배달 한 건마다 3,500원으로 기간(`startDate`·`endDate`), 건수 `deliveryCount`, 합계 `totalAmount` 를 준다. `DAY` 는 배달별 `deliveries`(`orderId`·`storeName`·`completedAt`·`amount`), `WEEK` 는 날짜별, `MONTH` 는 주별 `groups`(`startDate`·`endDate`·`deliveryCount`·`amount`). 상품값·대행 수수료는 넣지 않고, 소분 주문은 배송지 한 곳이 한 건 | SCRUM-122 |

### 오류 코드

모든 오류 응답 본문은 `{ "code": "...", "message": "..." }` 다. 앱은 `code` 로 분기하고, 이름은 앱 `ApiErrorCode` 와 1:1 로 맞춘다.

| 코드 | HTTP | 의미 |
| --- | --- | --- |
| INVALID\_INPUT | 400 | 요청 값 검증 실패·형식 오류 |
| UNAUTHORIZED | 401 | 로그인 필요·토큰 만료 |
| FORBIDDEN | 403 | 역할·권한 없음 |
| NOT\_FOUND | 404 | 대상 없음 |
| INTERNAL\_ERROR | 500 | 서버 내부 오류 |
| EMAIL\_DUPLICATED | 409 | 이미 가입된 이메일 |
| NICKNAME\_DUPLICATED | 409 | 다른 회원이 쓰는 닉네임 (앱 추가 필요) |
| NICKNAME\_NOT\_ALLOWED | 400 | 비속어가 든 닉네임 (앱 추가 필요) |
| INVALID\_CREDENTIALS | 401 | 이메일 또는 비밀번호 불일치 |
| MEMBER\_NOT\_FOUND | 404 | 일치하는 회원 없음 (아이디·비밀번호 찾기) |
| MEMBERSHIP\_NOT\_APPROVED | 403 | 회원권 승인이 없거나 만료된 쇼퍼가 수락 대기 주문을 조회하거나 수락함 |
| ORDER\_NOT\_CANCELABLE | 409 | 쇼퍼 배정 후 취소 요청 |
| OUT\_OF\_DELIVERY\_RANGE | 400 | 문 앞 배송 거리(20km) 밖 |
| INVALID\_STATUS | 409 | 허용되지 않는 상태 전이 |
| DELIVERY\_SLOT\_CLOSED | 409 | 3시간이 안 남은 배송 시간으로 주문 |
| SPLIT\_ROOM\_CLOSED | 409 | 모집이 끝난 소분 방에 금액 확인·참여·수량 수정·나가기·삭제 |
| SPLIT\_QUANTITY\_EXCEEDED | 409 | 소분 방에 남은 수량보다 많이 고름 |
| SPLIT\_ALREADY\_JOINED | 409 | 이미 참여한 소분 방에 또 주문 |
| SPLIT\_ROOM\_HAS\_MEMBERS | 409 | 다른 참여자가 있는 소분 방을 삭제 |
| ORDER\_ALREADY\_ASSIGNED | 409 | 다른 쇼퍼가 먼저 수락 (앱 추가 필요) |
| NOT\_AT\_STORE | 400 | 매장 반경 밖에서 장보기 시작 요청 |
| ITEMS\_PENDING | 409 | 처리하지 않은 품목이 남은 채 결제 요청 |
| RECEIPT\_MISMATCH | 400 | 영수증과 주문 불일치 |
| REVIEW\_ALREADY\_WRITTEN | 409 | 이미 후기를 쓴 품목 (앱 추가 필요) |
| ADDRESS\_LIMIT\_EXCEEDED | 409 | 배송지가 이미 10개 |

상태가 바뀌면 서버는 `order_status_history`를 쌓고, 저장이 끝난 뒤 고객에게 FCM을 보내며 알림함(`notification`)에도 기록한다. 소분 방이 바뀐 것은 알림함에 남기지 않고 모든 고객 기기에 화면 갱신용 FCM(`SPLIT_ROOM_CHANGED`)만 보낸다.

## 10. 비기능 요구사항 · 일정 · 제출물

### 비기능 요구사항

- **가용성**: 네트워크가 끊겨도 AI 장보기와 장바구니는 동작한다. 주문은 연결 후 다시 시도하도록 안내한다.
- **응답성**: 일반 API는 로컬 환경에서 1초 이내. 후기 요약은 캐시를 먼저 돌려주고 생성은 비동기로 한다. Gemma 추론은 메인 스레드를 막지 않고 생성 중 표시를 보여준다.
- **개인정보**: AI 장보기 대화와 내 주문 이력은 기기 밖으로 보내지 않는다. 영수증 사진은 서버로 올리지 않고 기기가 읽은 숫자만 보낸다. 화면에서 고객·쇼퍼 이름은 마스킹한다.
- **보안**: JWT 유효 기간 7일(앱에 재발급 흐름이 없어 자동 로그인을 위해 길게 둔다, 설정값 `bigcart.jwt.expiration`), 비밀번호 BCrypt, 관리자 API는 ADMIN 역할만 허용한다. GMS API 키와 Firebase 서비스 계정 키는 서버 환경 변수로만 관리하고 Git에 올리지 않는다.
- **정합성·신뢰성**: 상태 전이와 금액 계산은 서버에서만 한다. FCM은 DB 저장이 끝난 뒤 보내고, 실패하면 1회 재시도한다.
- **사용자 편의성**: 화면 디자인은 평가 대상이 아니므로 기본 Material 3 컴포넌트를 쓴다.

### 일정

| 기간 | 단계 | 완료 기준 |
| --- | --- | --- |
| 12.10 \~ 12.11 | 기획·설계 확정 | 본 명세서, DB DDL, API 목록, 화면 흐름 확정 |
| 12.12 | ★ AI 스파이크 | A01 중요 검증 항목(Gemma 로딩·도구 호출·RAG) 결과로 구조 확정 |
| 12.12 \~ 12.16 | 주문 기능 구현 | 회원·JWT·상품·장바구니·금액 계산·주문·쇼퍼 수락/품목 처리까지 연결 |
| 12.17 \~ 12.22 | 수령·AI 연동 | FCM 알림·알림함, 관리자 웹, A01·A02·A03 완료 |
| 12.23 \~ 12.24 | 최종 점검·제출 | 시연 시나리오(29세 민지의 토요일 장보기) 전 과정 통과, 보고서 완성 |

### 제출물

- 최종 완료 보고서(PPT 또는 PDF): 표지, 목차, 기획 배경·목표, 추진 일정(팀·개인별), 개발환경·시스템 구조도, 화면 흐름도, 생성형 AI·On Device AI 적용 내용과 결과, 패턴·핵심 기술(온디바이스 에이전트 하네스, 주문 상태 머신), 기대효과, 개발 후기
- 소스코드 전체, 생성형 AI 프롬프트(`docs/prompts/`), DB DDL 스크립트
- 시연 동영상(선택)

### 확인 필요

- [ ] 명세서 양식의 제출 기한은 11/24로 적혀 있어 최종 제출·발표 일시를 다시 확인한다.
- [ ] 팀원별 담당 영역(앱/서버·관리자 웹/AI)을 정한다.
- [ ] A01 시연 기기(모델 구동 가능 여부)를 확보한다.
- [ ] 일부 품절 시 수수료를 최종 상품 금액 기준으로 다시 계산할지 정한다.
- [ ] 악천후 할증을 누가 켜고 끌지 정한다 (설정값 직접 수정 / 관리자 웹에 토글 추가).
- [ ] Stamp 등급 구간·할인율과 매장 도착 반경(제안 200m)을 확정한다.
