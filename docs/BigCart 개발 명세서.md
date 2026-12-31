# BigCart 개발 명세서

회원권 없는 고객이 앱으로 주문하면 인증 쇼퍼가 창고형 매장에서 대신 장을 봐 문 앞까지 배송하는 장보기 대행 앱의 명세서다. 이 문서는 간단 버전이고, 2026-12-24 최종 코드를 기준으로 맞췄다.

자세한 내용은 아래 문서에 있다.

| 내용 | 문서 |
| --- | --- |
| 서버 구조, 설정, 설계 이유 | [BigCart 서버 구조](<BigCart 서버 구조.md>) |
| 테이블, ERD, 시드 데이터 | [BigCart DB 설계](<BigCart DB 설계.md>) |
| 소분 구매 규칙 | [BigCart 소분 구매 서버 작업](<BigCart 소분 구매 서버 작업.md>) |
| AI 장보기 검색·선택 설계 | [A01 RAG 설계](ai/A01_RAG_design.md) |
| 화면, 시나리오, 측정 결과 | [BigCart 최종 발표 레포트](<BigCart 최종 발표 레포트.md>) |
| 요청·응답 필드 | 로컬 서버의 Swagger (`/swagger-ui/index.html`, 운영 서버에서는 꺼져 있다) |

## 1. 프로젝트 개요

| 항목 | 내용 |
| --- | --- |
| 기간 | 2026.12.11 ~ 12.24 (SSAFY 최종 관통 프로젝트) |
| 팀 | 국가희(Android 앱, 온디바이스 AI), 박도형(서버, 관리자 웹) |
| 대상 매장 | 코스트코 대구점, 대구혁신도시점. 두 매장이 같은 상품 목록을 쓴다 |
| 구성 | Android 앱(고객·쇼퍼 공용), Spring Boot 서버, 관리자 웹 |
| 사용자 역할 | 고객(CUSTOMER), 쇼퍼(SHOPPER), 관리자(ADMIN, 관리자 웹만) |

범위 밖: 실제 PG 결제(모의 결제만 한다), 경로 기반 배송 거리(직선거리로 판정한다), 웹소켓, 픽업존·NFC 수령, Beacon, 품절 대체 추천.

## 2. 개발 환경 및 시스템 구조

| 구분 | 기술 |
| --- | --- |
| Android | Kotlin, Jetpack Compose(Material 3), MVVM, Hilt, Coroutines/Flow, Retrofit2, Room, DataStore |
| 온디바이스 AI | LiteRT-LM + Gemma 4 E2B(A01), ML Kit Text Recognition 한국어(A03) |
| 모바일 기능 | 위치·지오펜스, FCM, 카메라, 카카오 지도 |
| 서버 | Java 21, Spring Boot 4.2, MyBatis, JWT, Swagger(springdoc), FCM HTTP v1 |
| 관리자 웹 | Thymeleaf (서버에 포함) |
| DB | MySQL 8.4 |
| 생성형 AI API | OpenAI 호환 Chat Completions, 기본 모델 gpt-5.4-nano (A02) |
| 협업·배포 | GitHub, GitHub Actions, GCP VM(Docker Compose + Caddy) |

- 앱은 REST(JWT)로 서버와 통신하고, 서버는 주문 상태가 바뀔 때마다 FCM 으로 알린다.
- 금액 계산과 상태 전이는 서버만 한다. 앱은 서버가 준 값을 표시만 한다.
- AI 장보기 대화는 기기 밖으로 나가지 않는다. 영수증은 사진을 올리지 않고 기기가 읽은 숫자만 보낸다.

## 3. 요구사항 명세

| 번호 | 요구사항 | 내용 |
| --- | --- | --- |
| A01 | 온디바이스 AI 장보기 | 자연어 요청을 기기 안의 Gemma 가 매장 상품 후보로 바꾼다 |
| A02 | AI 후기 3줄 요약 | 후기 5개 이상인 상품의 후기를 생성형 AI API 로 3줄 요약한다 |
| A03 | 영수증 인식 | 기기에서 영수증을 읽어 주문과 대조하고 숫자만 서버에 기록한다 |
| F01, F09 | 상품 목록·상세 | 매장을 고르고 카테고리·검색·인기 상품, 상품 상세를 본다 |
| F02~F05 | 회원 | 가입(이메일 중복 확인), 로그인 유지, 로그아웃 |
| F06 | 장바구니·주문 | 배송지를 정하고 결제 예정 금액을 모의 승인해 주문한다 |
| F07 | 내 정보 | 회원 정보, 등급·Stamp, 최근 주문 |
| F08 | 주문 상세 | 상태, 품목별 진행, 금액 내역 |
| F10~F13 | 상품평 | 수령 완료한 품목에 별점·후기를 쓰고 고치고 지운다. 쓰기는 배달 완료일부터 30일, 고치기는 90일까지이고 지우기는 기한이 없다 |
| — | 상품평 신고 | 로그인한 회원이 상품평을 신고하고, 관리자 웹에서 신고된 상품평을 지우거나 신고를 기각한다 (2026-12-30 추가) |
| F14 | Stamp 등급 | 수령 완료 1건마다 Stamp 1개, 등급별 수수료 할인 |
| F15 | API 문서 | Swagger |
| F16 | 위치 판정 | 매장 거리 표시, 직선 20km 이내만 배송 |
| F17 | FCM 알림 | 상태 변경·품절·자동 취소 알림, 알림함은 서버에 저장 |
| F18 | 길 찾기·전화 | 지도 앱과 전화 앱 열기 |
| F22 | 재주문 | 지난 주문을 장바구니에 다시 담는다 |
| O01 | 6단계 상태 공유 | 접수→배정→장보기→결제→배송→수령 |
| O02, O03 | 품절 처리 | 품절 품목은 차액 환불, 전 품목 품절이면 자동 취소·전액 환불 |
| O04 | 주문 취소 | 접수 상태에서만 고객이 취소 |
| S01~S04 | 쇼퍼 | 주문 수락, 매장 도착, 품목별 담음·품절, 결제 완료 |
| M01 | 회원권 인증 | 관리자 웹에서 쇼퍼 회원권 사진을 승인·반려, 승인된 회원권의 취소(대비 기간 뒤 효력)와 되돌리기 |
| — | 소분 구매 | 묶음 상품을 여러 고객이 낱개로 나눠 산다 (2026-12-22 추가) |

F19·F20(픽업존 NFC)과 F21(Beacon)은 제외했다.

## 4. AI 기능 상세

### A01. 온디바이스 AI 장보기

"일주일 아침거리, 5만 원 이내로 담아줘" 같은 요청을 기기 안의 Gemma 가 장바구니 후보로 바꾼다. 작은 모델의 실수는 앞뒤 단계(하네스)가 막는다.

1. **카탈로그 동기화**: `GET /api/catalog?version=` 으로 받아 Room 에 캐시한다. 버전이 같으면 304.
2. **입력 가드**: 200자 제한, 장보기와 무관한 요청 거절, 예산·기간·인원은 정규식으로 먼저 추출한다.
3. **검색(RAG)**: 요청을 채울 칸(슬롯)으로 나누고, 슬롯마다 기기 카탈로그에서 키워드 검색으로 후보를 찾는다.
4. **모델 선택**: 후보표(최대 20행)를 주면 모델은 번호와 수량만 고른다. 하네스가 번호를 상품 id 로 바꾼다.
5. **출력 검증**: 카탈로그에 없는 상품은 빼고, 이름·가격은 카탈로그 값으로 덮어쓴다. 예산을 넘으면 마지막 후보부터 뺀다.
6. **사용자 확인**: 후보 카드에서 고른 것만 장바구니에 담는다.
7. **후속 요청**: "다른 거", "더 저렴하게", "과일 추가" 는 앞 대화를 이어서 다시 고른다.
8. **실패 처리**: 형식 오류가 3회 나거나 모델 파일이 없으면 규칙 기반 추천으로 대신한다.

완료 기준:

- 비행기 모드에서도 추천이 된다(카탈로그 캐시가 있을 때).
- 후보는 모두 카탈로그 상품이고, 표시 가격은 카탈로그 가격이며, 합계는 예산을 넘지 않는다.
- 화면에 "기기 안에서 처리돼요 · 대화 내용은 서버로 보내지 않아요" 를 표시한다.

### A02. AI 후기 3줄 요약

- 상품 상세에 제품 특징 두 줄과 추천 대상 한 줄을 보여준다. 특징 둘째 줄은 사기 전에 알아 둘 점이다.
- 서버가 만들어 `review_summary` 에 캐시하고, `GET /api/products/{id}` 응답의 `reviewSummary` 로 준다. API 키는 서버에만 둔다.
- 후기가 5개 미만이면 요약하지 않는다. 지워서 5개 아래로 내려가면 저장된 요약도 보여 주지 않는다.
- 후기가 5개 늘 때마다, 그리고 후기를 고치거나 지웠을 때 비동기로 다시 만든다. 같은 상품은 10분에 한 번까지만 다시 만들어서, 고치거나 지운 직후에는 길면 10분 동안 옛 요약이 보인다.
- 입력은 상품 이름과 최근 후기 최대 100개, 출력은 JSON 스키마 응답이다. 실패하면 1회 재시도하고, 그래도 실패하면 요약 카드를 숨긴다.
- AI API 호출에는 상한이 있다. 하루 1,000번(재시도 포함)까지 부른다. 한 상품이 실패하면 10분 뒤부터 다시 해 보고 실패할 때마다 간격을 두 배로 늘린다(최대 24시간). 다섯 번 연달아 실패하면 30분 동안 모든 상품의 생성을 멈춘다.
- 프롬프트 원문은 `docs/prompts/` 에 있다.

### A03. 영수증 인식

- 쇼퍼가 영수증을 찍으면 기기에서 ML Kit 로 글자를 읽어 주문 품목과 이름·수량으로 대조한다. 가격은 참고로만 보여준다.
- 사진은 기기 밖으로 보내지 않는다. 서버에는 일치 품목 수, 품목별 영수증 금액, 영수증 합계만 기록한다.
- 서버는 대조나 검증을 하지 않는다. 기록한 숫자는 참고용이라 결제·환불 계산에 쓰지 않고, 저장에 실패해도 결제는 진행한다.

## 5. 기본 기능 상세

### 회원·쇼퍼 인증

- 가입은 이메일·비밀번호·이름·휴대폰·역할과 닉네임(선택, 2~20자, 비속어 불가, 중복 불가)을 받는다. 휴대폰 번호는 01 로 시작하는 숫자 10~11자리여야 한다(하이픈이나 빈칸으로 끊어 써도 된다). 역할은 고객과 쇼퍼만 고를 수 있다.
- 로그인하면 서버가 JWT 와 `role` 을 주고, 앱은 다시 켤 때 역할별 홈으로 바로 간다.
- 같은 계정에 같은 접속 주소(IP)에서 로그인을 10분에 5번 넘게 시도하면 그 주소에서는 10분 동안 그 계정으로 로그인할 수 없다(429). 관리자 웹 로그인도 같다.
- 비밀번호를 재설정하면 그전에 받은 JWT 는 만료 전이어도 쓸 수 없다(401). 모든 기기에서 다시 로그인해야 한다.
- 로그아웃하면 서버는 그 기기의 푸시 토큰만 지운다. 같은 계정으로 로그인한 다른 기기의 알림은 그대로 간다.
- 닉네임에는 화면을 깨뜨리는 글자를 쓸 수 없다(400 `INVALID_INPUT`): 보이지 않는 글자, 제어 문자와 줄바꿈, 글자 방향을 바꾸는 문자, 보통 빈칸이 아닌 빈칸, 한 글자에 4개 넘게 겹쳐 쌓은 결합 문자. 보이는 글자가 하나도 없는 닉네임도 받지 않는다. 이모지는 쓸 수 있다. 모양이 비슷한 다른 문자와 사칭 단어는 막지 않는다.
- 내 정보 수정으로 이름과 휴대폰 번호를 고칠 수 있다(가입할 때와 같은 형식). 이메일은 고칠 수 없다.
- 프로필 사진은 JPG·PNG 를 2MB 까지 받는다. 서버는 받은 사진을 긴 변 720px 이하의 JPG 로 다시 만들어 저장한다(촬영 위치 같은 사진 정보는 빠진다).
- 아이디 찾기는 같은 접속 주소(IP)에서 10분에 5번까지 할 수 있다. 찾았든 못 찾았든 센다. 넘으면 429 다.
- 회원 탈퇴는 비밀번호를 다시 확인한다. 틀리면 400 `INVALID_PASSWORD` 이고, 틀린 횟수는 로그인 시도와 같이 세어 10분에 5번을 넘기면 429 다. 끝나지 않은 주문(고객이 한 주문과 소분 주문, 쇼퍼가 맡은 주문)이나 방장으로 모집 중인 소분 방이 있으면 탈퇴할 수 없다(409 `WITHDRAWAL_BLOCKED`). 관리자 계정은 이 API 로 탈퇴할 수 없다.
- 탈퇴하면 회원 행은 남기고 개인정보를 비운다. 이름은 "탈퇴한 회원"이 되고 이메일·휴대폰 번호·닉네임·프로필 사진·푸시 토큰이 지워진다. 배송지·장바구니·찜·알림도 지운다. 쇼퍼가 심사 대기 중인 회원권 사진을 냈으면 그 심사를 닫고 사진을 지우며, 승인된 회원권은 관리자의 승인 목록에서 빠진다. 주문 기록(주문에 복사된 배송 주소 포함)과 후기는 남고, 다른 사람 화면에는 "탈퇴한 회원"으로 보인다. 탈퇴한 계정은 로그인·아이디 찾기·비밀번호 재설정에서 없는 계정과 같고, 그전에 받은 JWT 는 쓸 수 없다(401). 같은 이메일로 다시 가입할 수 있지만 새 계정이다. `TODO:` 탈퇴한 회원의 주문 기록을 언제까지 둘지는 정해지지 않았다.
- 관리자 계정은 앱으로 가입할 수 없다. 서버 환경 변수(`BIGCART_ADMIN_EMAIL`·`BIGCART_ADMIN_PASSWORD`)를 넣어 두면 서버가 뜰 때 만든다.
- 관리자 계정은 관리자 웹으로만 쓴다. 앱 로그인·아이디 찾기·비밀번호 재설정은 관리자 계정을 없는 계정과 똑같이 답한다. 관리자 웹은 열려 있는 세션도 요청마다 다시 확인해, 관리자 역할이 아니게 됐거나 비밀번호가 바뀌었으면 다시 로그인하게 한다.
- 쇼퍼는 회원권 사진을 제출하고 관리자가 승인해야 주문을 받을 수 있다. 승인 전에는 "인증 대기 중" 화면만 보인다.
- 승인은 1년 유효하다. 만료 30일 전부터 새 사진을 내 갱신할 수 있고, 심사하는 동안과 반려된 뒤에도 기존 승인은 만료일까지 유효하다. 갱신이 승인되면 기존 만료일에서 1년이 이어진다.
- 관리자가 승인을 취소하면 바로 끊기지 않는다. 쇼퍼에게 사유와 효력일을 바로 알리고, 취소한 날부터 7일 동안은 그대로 주문을 받으며 그다음 날부터 새 주문을 보거나 수락할 수 없다(맡은 주문은 끝까지 배달한다). 그 전에 사진을 다시 내 승인받으면 새 회원권이 되고, 관리자는 효력일 전에 취소를 되돌릴 수 있다.
- 승인은 1년 동안 유효하다. 만료되면 다시 제출해야 하고, 이미 맡은 주문은 끝까지 처리할 수 있다. 심사가 끝나면 사진 파일을 지운다.

### 금액 규칙

```
상품 금액      = Σ(단가 × 수량)
대행 수수료    = 상품 금액 × 10% × (1 − 등급 할인율), 100원 단위로 올림
배송비        = 3,500원 (할증 시 4,500원)
결제 예정 금액 = 상품 금액 + 대행 수수료 + 배송비
최종 결제 금액 = 결제 예정 금액 − 품절 차액
```

- 수수료율·배송비·할증은 서버 설정값(`app_setting`)이다.
- 주문할 때 결제 예정 금액을 모의 승인하고, 결제 완료(`PAID`)에서 최종 금액으로 확정한다.
- 일부 품절은 그 품목 금액만 환불한다(수수료는 다시 계산하지 않는다). 전 품목 품절은 수수료·배송비까지 전액 환불한다.
- 주문서 금액은 `POST /api/orders/quote` 응답을 그대로 보여준다.

| 등급 | 누적 Stamp | 수수료 할인 |
| --- | --- | --- |
| 웰컴(WELCOME) | 0~2 | 0% |
| 실버(SILVER) | 3~9 | 10% |
| 골드(GOLD) | 10~19 | 20% |
| VIP | 20 이상 | 30% |

### 장바구니·주문

- 장바구니는 회원별로 서버(`/api/cart`)에 저장하고, 앱은 기기(Room)에 사본을 둔다. 연결이 안 되면 기기에 남겼다가 다시 보낸다.
- 장바구니에는 상품을 100가지까지 담을 수 있다. 가득 차면 새 상품은 담기지 않고(`CART_FULL`) 담긴 상품의 수량 바꾸기와 빼기는 된다.
- 한 번에 주문할 수 있는 것은 상품 100가지, 상품 금액 1,000만 원까지다. 넘으면 견적과 주문이 `ORDER_ITEM_LIMIT_EXCEEDED`·`ORDER_AMOUNT_LIMIT_EXCEEDED` 로 거절되고, 응답 문구에 한도가 들어 있다. 앱은 장바구니와 주문서에 그 문구를 보여 주고 장바구니의 주문 버튼을 막는다. 금액은 가격이 바뀔 수 있어 장바구니에 담을 때는 막지 않는다.
- 주문이 저장되면 서버가 주문한 상품을 그 고객의 장바구니에서 뺀다(같은 트랜잭션). 소분 구매 주문은 장바구니를 거치지 않으므로 빼지 않는다.
- 배송지는 회원별로 최대 10개다(`/api/addresses`). 배송지 이름·도로명 주소·상세 주소와 주문의 주소·요청 사항에는 줄바꿈이나 보이지 않는 글자를 쓸 수 없다(400 `INVALID_INPUT`). 받는 사람 이름·전화번호는 받지 않는다.
- 수령은 문 앞 배송 하나다. 배송지가 매장에서 직선 20km 이내일 때만 주문할 수 있다(`OUT_OF_DELIVERY_RANGE`).
- 품절은 대체 상품 없이 주문에서 빼고 환불한다. 품목은 대기에서 담음·품절로 한 번만 처리한다.
- 고객은 접수(`PLACED`) 상태에서만 취소할 수 있다.
- 주문 요청에 고객이 본 결제 예정 금액(`expectedAmount`)을 함께 보낸다. 서버가 계산한 금액과 다르면 주문을 만들지 않고 `ORDER_AMOUNT_CHANGED` 로 답하고, 앱은 견적을 다시 받아 바뀐 금액을 보여준다. 안 보내면 비교하지 않는다.
- 앱은 주문서마다 값(`clientOrderKey`, UUID)을 하나 만들어 주문 요청에 넣는다. 같은 고객이 같은 값으로 다시 보내면 서버는 주문을 새로 만들지 않고 처음 만든 주문 번호를 돌려준다(응답을 못 받아 다시 보낸 경우).
- 주문 목록은 최근 주문부터 `size` 건(기본 50, 최대 100)씩 준다. `beforeId` 에 앞에서 받은 마지막 주문 번호를 보내면 그보다 오래된 주문을 준다. 응답은 배열이다.
- 주문 상세의 담당 쇼퍼 이름(`shopperName`)은 표시 이름(닉네임, 없으면 가린 실명)이다. 전화번호(`shopperPhone`)는 쇼퍼가 맡아 일하는 동안(`ASSIGNED`~`DELIVERING`)에만 주고, 배정 전·수령 완료·취소 상태에서는 주지 않는다.
- 배송 중인 주문 상세에는 배달 현황 막대를 보여준다. 위치(%)는 서버가 정하고, 쇼퍼의 좌표와 다른 고객의 정보는 고객에게 주지 않는다.
- 화면 갱신은 FCM 이 기본이다. 고객 주문 상세와 소분 구매 탭은 화면이 보이는 동안 10초마다도 다시 조회한다.
- 알림함에는 최근 90일의 알림만 둔다. 서버가 매일 새벽에 그보다 오래된 알림을 지운다.
- 푸시는 서버가 한 번(일시적인 오류면 한 번 더) 보내고 끝이다. FCM 이 느려 밀리면 화면 갱신 신호부터, 그다음 알림 푸시를 버린다. 버려도 알림함에는 남고 화면은 다시 열거나 10초 갱신으로 맞춰진다. FCM 이 쓸 수 없다고 답한 푸시 토큰은 서버가 지운다.

### 상품평

- 수령 완료한 주문의 담은 품목마다 하나씩 쓴다. 같은 상품을 여러 번 주문했으면 주문한 만큼 쓸 수 있다.
- 기한은 배달을 완료한 날부터 센다(한국 시간). 쓰기는 30일째 되는 날의 끝까지, 고치기는 90일째 되는 날의 끝까지다. 12월 1일에 받았으면 12월 31일 23:59 까지 쓸 수 있고 1월 1일 0시부터는 쓸 수 없다. 지우기는 기한이 없다. 지운 품목에는 쓰기 기한 안에서 다시 쓸 수 있다.
- 기한이 지난 요청은 409 `REVIEW_WRITE_EXPIRED`·`REVIEW_EDIT_EXPIRED` 다.
- 기한은 서버가 계산해 내려 준다. 주문 상세의 받은 품목마다 `reviewableUntil`(쓸 수 있는 마지막 날)과 `reviewable`(지금 쓸 수 있는지)이 있고, 내 상품평 한 건 조회에 `editableUntil`·`editable` 이 있다. 앱은 이 값으로 버튼을 숨기고 날짜를 보여 주며 스스로 계산하지 않는다.
- 완료 시각이 없는 옛 주문은 주문한 시각을, 주문 품목이 없는 시드 후기는 쓴 시각을 기준으로 삼는다.
- 본문은 1~1,000자이고 줄바꿈을 쓸 수 있다. 저장할 때 줄 끝 공백과 앞뒤 빈 줄을 지우고 이어진 빈 줄은 하나로 줄인다. 그러고도 20줄을 넘으면 받지 않는다(400 `INVALID_INPUT`).
- 본문에 탭 같은 제어 문자, 글자 방향을 바꾸는 문자, 보이지 않는 글자는 쓸 수 없고 보이는 글자가 하나는 있어야 한다(400 `INVALID_INPUT`). 이모지를 잇는 결합자는 이모지 사이에서만 쓸 수 있다.
- 상품 상세의 상품평은 4줄까지만 보이고, 넘으면 "더 보기"로 편다.

### 소분 구매

- 고객이 매장과 나눌 상품 1~5개를 골라 방을 만든다. 낱개 수(`share_unit_count`)가 있는 상품만 나눌 수 있다.
- 방 제목은 30자까지이고 줄바꿈이나 보이지 않는 글자를 쓸 수 없다(400 `INVALID_INPUT`. 방이 다 찼을 때 다른 참여자의 알림에 들어가는 글자다). 비우거나 빈칸만 적으면 "함께 나눠요"가 된다. 앱은 보내기 전에 같은 규칙으로 보고 "방 제목에 쓸 수 없는 글자가 있어요"로 안내한다.
- 방이 바뀌면(참여·수량 수정·나가기·취소) 서버가 그 방의 방장과 참여자에게만 화면 갱신 신호(FCM)를 보낸다. 방에 없는 고객은 소분 구매 탭의 10초 갱신으로 바뀐 목록을 본다.
- 개당 가격은 묶음 가격 ÷ 낱개 수를 100원 단위로 올린 값이고, 방을 만든 때의 값으로 고정한다.
- 주문하면 참여한다. 한 사람은 한 방에 주문 하나만 가진다. 모든 상품의 주문 수량이 낱개 수와 같아지면 방이 다 찬다.
- 참여 요청에도 고객이 본 결제 금액(`expectedAmount`)을 함께 보낸다. 서버가 계산한 금액과 다르면 참여시키지 않고 `ORDER_AMOUNT_CHANGED` 로 답하고, 앱은 금액을 다시 받아 바뀐 금액을 보여준다. 안 보내면 비교하지 않는다.
- 금액 확인·참여·수량 수정 요청의 품목(`items`)은 방의 상품 수와 같은 5개까지 받는다(넘으면 `INVALID_INPUT`).
- 모집 중에는 수량을 고치거나 나갈 수 있다(전액 환불). 다 차면 둘 다 할 수 없다.
- 배송일은 방을 만든 날의 2일 뒤부터 처음 오는 토요일이다. 모집은 전날 밤 12시에 끝나고, 그때까지 안 찼거나 배송일 낮 12시까지 수락한 쇼퍼가 없으면 자동 취소·전액 환불한다.
- 쇼퍼에게는 다 찬 방만 1건으로 보이고, 수락하면 방의 주문을 모두 맡는다.

### 쇼퍼

- 수락 대기 주문을 수락하면 `ASSIGNED` 가 된다. 동시에 수락하면 한 명만 성공한다.
- 매장 반경(200m) 안에서 [장보기 시작]을 누르면 서버가 좌표를 검증하고 `SHOPPING` 으로 바꾼다.
- 품목마다 [담음]·[품절]을 누른다. 모두 처리하면 영수증을 찍고 [결제 완료 처리]로 `PAID` 가 된다.
- [배송 출발]로 `DELIVERING`, 문 앞 사진과 함께 [배달 완료]로 `COMPLETED` 가 된다.
- 배송 중에는 쇼퍼 앱이 10초마다 위치를 서버로 보낸다. 서버는 메모리에만 두고 DB 에 저장하지 않는다.

### 상품평 신고

- 로그인한 회원(고객·쇼퍼)은 상품 상세의 상품평 행에 있는 메뉴에서 그 글을 신고한다. 사유는 `SPAM` 광고·도배, `ABUSE` 욕설·비방, `PRIVACY` 개인정보 노출, `IRRELEVANT` 상품과 관계없는 내용, `FALSE_INFO` 사실과 다른 내용, `OTHER` 기타 중 하나를 고르고, 설명은 한 줄 200자까지 적을 수 있다(기타는 설명을 꼭 적는다).
- 같은 글은 한 사람이 한 번만 신고할 수 있고(`REVIEW_ALREADY_REPORTED`), 내가 쓴 글은 신고할 수 없다(`REVIEW_REPORT_OWN`). 한 사람이 최근 24시간 동안 할 수 있는 신고는 10건이다(`REVIEW_REPORT_LIMIT_EXCEEDED`, 설정값 `bigcart.review.report-daily-limit`).
- 신고해도 글은 그대로 보인다. 몇 번 신고됐는지는 관리자 웹에서만 보이고, 누가 신고했는지는 관리자 웹에도 나오지 않는다.
- 관리자 웹의 "신고된 후기"(`/admin/reviews/reports`)는 처리되지 않은 신고가 있는 글을 신고가 많은 순으로 20건씩 보여 준다(신고 수, 사유별 수, 최근 설명 5개, 글 내용, 작성자 표시 이름, 상품). 관리자는 글을 지우거나 신고를 기각한다.
  - 지우려면 사유(한 줄 1~200자)를 적는다. 상품의 평점 평균과 후기 수를 다시 계산하고, 지운 글과 사유를 `review_removal` 에 남기고, 작성자에게 "작성하신 후기가 삭제됐어요" 알림(본문에 상품 이름과 사유)을 보낸다. 탈퇴한 회원의 글도 지울 수 있고 그때는 알림을 보내지 않는다.
  - 기각하면 그 글의 처리되지 않은 신고가 모두 닫히고 목록에서 빠진다. 글은 그대로 보인다. 기각된 신고를 한 사람은 그 글을 다시 신고할 수 없고, 다른 사람이 새로 신고하면 목록에 다시 나온다.
- 작성자가 글을 스스로 지우면 그 글의 신고도 함께 지워진다.
- `TODO:` 지운 글 기록(`review_removal`)의 보관 기간은 정해지지 않았다.

## 6. 주문 상태 흐름

```
PLACED → ASSIGNED → SHOPPING → PAID → DELIVERING → COMPLETED
(접수)    (배정)     (장보기)   (결제)  (배송)       (수령)

취소 CANCELED: 고객 취소(PLACED 에서만), 전 품목 품절, 소분 방 자동 취소
```

- 주문 상태는 서버의 `orders.status` 하나로 관리하고, 앱의 6단계 진행 바는 이 값을 그대로 표시한다.
- 품목 상태는 `PENDING / PICKED / SOLD_OUT` 이다.
- 상태가 바뀌면 서버가 `order_status_history` 에 쌓고, 저장이 끝난 뒤 FCM 을 보내고 알림함에 기록한다.

## 7. 추가·심화 기능

길 찾기·전화(F18), 상품평(F10~F13), 재주문(F22), Stamp 등급(F14), 소분 구매를 넣었다. 그 밖에 찜 목록, 배송 날짜·시간 선택, 쇼퍼 배달비 정산 내역, 아이디 찾기·비밀번호 재설정이 있다.

다음 단계: 실제 PG 결제, 경로 기반 배송 거리, 영수증의 날짜·매장 확인, 다른 창고형 매장.

## 8. 데이터 모델 (MySQL)

테이블은 23개다. 테이블 목록과 ERD, 코드 값은 [BigCart DB 설계](<BigCart DB 설계.md>)에, 컬럼과 제약은 `server/src/main/resources/db/migration/` 의 Flyway 파일에 있다.

- 회원: `users`, `shopper_membership`, `user_address`
- 매장·상품: `store`, `product`, `product_description`, `product_notice`
- 주문: `orders`, `order_item`, `order_status_history`
- 소분 구매: `split_room`, `split_room_product`
- 후기: `review`, `review_summary`, `review_summary_state`, `review_summary_daily_call`, `review_report`(신고), `review_removal`(관리자가 지운 글 기록)
- 그 밖: `stamp_history`, `notification`, `wishlist`, `cart_item`, `app_setting`

기기(Room)에는 `catalog_cache`(상품 스냅샷)와 `cart_item`(장바구니 사본)을 둔다.

## 9. REST API 명세

모든 API 는 `/api` 아래 JSON 이고, 인증은 `Authorization: Bearer {JWT}` 다. 요청·응답 필드는 로컬 서버의 Swagger(`/swagger-ui.html`, OpenAPI JSON `/v3/api-docs`)를 본다. 운영 서버에서는 두 주소가 꺼져 있다(404). 응답은 JSON 으로만 준다. `Accept` 헤더가 JSON 을 받지 않는 요청은 406 이고, 이때도 오류 본문은 JSON 이다.

로그인 열: `-` 필요 없음, `로그인` 역할 상관없음, `고객`·`쇼퍼` 그 역할만.

| 구분 | 메서드·경로 | 로그인 | 요구사항 |
| --- | --- | --- | --- |
| 인증 | `POST /api/auth/signup`, `GET /api/auth/email-check`(이메일 형식이 아니면 400), `GET /api/auth/nickname-check`, `POST /api/auth/login`(같은 계정·같은 접속 주소에서 10분에 5번을 넘기면 429) | - | F02~F04 |
| 인증 | `POST /api/auth/find-email`(같은 접속 주소에서 10분에 5번을 넘기면 429), `POST /api/auth/password-reset/code`, `POST /api/auth/password-reset/verify`, `POST /api/auth/password-reset` | - | — |
| 인증 | `POST /api/auth/logout`(본문 `fcmToken`: 서버에 저장된 푸시 토큰이 이 값과 같을 때만 지운다) | 로그인 | F05 |
| 인증 | `POST /api/auth/withdraw`(회원 탈퇴. 본문 `password`, 성공하면 204) | 로그인 | — |
| 회원 | `GET /api/members/me`, `PUT /api/members/me`(이름·휴대폰 번호 수정. 본문 `name`, `phone`), `PUT /api/members/me/nickname`, `PUT /api/members/me/profile-image`(multipart `image`, JPG·PNG 2MB 까지), `DELETE /api/members/me/profile-image`, `PUT /api/members/me/fcm-token`(본문 `token`: 255자까지, 빈칸·제어 문자가 없는 ASCII 글자) | 로그인 | F07, F14, F17 |
| 매장·상품 | `GET /api/stores`, `GET /api/products`(`storeId`, `category` 30자까지, `keyword`, `page`, `size` 1~100. `keyword` 는 앞뒤 공백을 뗀 뒤 50자까지이고 상품명·태그에서 글자 그대로 찾는다. 넘으면 `INVALID_INPUT`), `GET /api/products/{productId}` | - | F01, F09, F16, A02 |
| 카탈로그 | `GET /api/catalog?version=` (최신이면 304. 서버는 스냅샷을 버전마다 한 번만 만들어 두므로 상품 데이터를 바꾸면 버전도 올린다) | - | A01 |
| 후기 | `GET /api/products/{productId}/reviews`(`sort` = `LATEST` 기본, `HIGHEST`, `LOWEST`) | - | F11 |
| 후기 | `POST /api/products/{productId}/reviews`, `GET /api/reviews/{reviewId}`(내가 쓴 한 건. `editableUntil`·`editable` 포함), `PUT /api/reviews/{reviewId}`, `DELETE /api/reviews/{reviewId}` (한 건 읽기·고치기·지우기는 작성자만. 쓰기 기한은 `GET /api/orders/{orderId}` 품목의 `reviewableUntil`·`reviewable`) | 고객 | F10, F12, F13 |
| 후기 신고 | `POST /api/reviews/{reviewId}/reports`(`reason` = `SPAM`·`ABUSE`·`PRIVACY`·`IRRELEVANT`·`FALSE_INFO`·`OTHER`, `detail` 한 줄 200자까지, `OTHER` 는 필수. 성공하면 204) | 로그인 | — |
| 주문 | `POST /api/orders/quote`, `POST /api/orders`(선택 `expectedAmount`, `clientOrderKey`), `GET /api/orders`(`size` 기본 50·최대 100, `beforeId`), `GET /api/orders/{orderId}`, `POST /api/orders/{orderId}/cancel`, `GET /api/delivery-slots` | 고객 | F06, F08, O01, O04 |
| 소분 구매 | `GET /api/split-rooms/products`, `GET /api/split-rooms`(`size` 기본 50·최대 100, `afterStatus`·`afterId`. 내 방은 첫 응답에 모두, 그 밖의 방만 나눠 준다), `POST /api/split-rooms`, `GET·DELETE /api/split-rooms/{roomId}`, `POST /api/split-rooms/{roomId}/quote`, `POST /api/split-rooms/{roomId}/orders`(선택 `expectedAmount`), `PATCH·DELETE /api/split-rooms/{roomId}/orders/me` | 고객 | — |
| 알림 | `GET /api/notifications`, `POST /api/notifications/read-all`, `DELETE /api/notifications/{notificationId}` (본인 알림만) | 로그인 | F17 |
| 찜 | `GET /api/wishlist`, `PUT /api/wishlist/{productId}`, `DELETE /api/wishlist/{productId}` | 고객 | — |
| 장바구니 | `GET /api/cart`, `PUT /api/cart/{productId}`, `DELETE /api/cart/{productId}` | 고객 | F06 |
| 배송지 | `GET /api/addresses`, `POST /api/addresses`, `PUT /api/addresses/{addressId}`, `DELETE /api/addresses/{addressId}`, `PUT /api/addresses/{addressId}/default` | 고객 | F06 |
| 회원권 | `POST /api/shoppers/membership`(multipart `image`. JPEG·PNG 만 받고 긴 변 1600px JPEG 로 다시 만들어 저장한다. 승인이 유효한 동안에는 만료 30일 전부터나 승인 취소가 예정됐을 때만 낼 수 있다), `GET /api/shoppers/membership`(`status` 는 `PENDING`·`APPROVED`·`REJECTED`·`EXPIRED`·`REVOKED`, 그 밖에 `validUntil`·`canSubmit`·`renewableFrom`·`renewal`·`revocation`) | 쇼퍼 | F02, M01 |
| 쇼퍼 조회 | `GET /api/shopper/orders/available`(`size` 기본 50·최대 100, `afterId`), `GET /api/shopper/orders`(`size` 기본 50·최대 100, `beforeId`. 진행 중인 주문은 첫 응답에 모두, 끝난 주문만 나눠 준다), `GET /api/shopper/orders/{orderId}`, `GET /api/shopper/settlements` | 쇼퍼 (수락 대기 목록은 승인 필요) | S01~S03 |
| 쇼퍼 동작 | `POST /api/shopper/orders/{orderId}/` + `accept`(승인 필요), `arrive`, `items/{orderItemId}/pick`, `items/{orderItemId}/sold-out`, `receipt`(JSON), `pay`, `depart`, `door-delivered`(multipart) | 쇼퍼 | S01~S04, O01~O03, A03 |
| 쇼퍼 위치 | `POST /api/shopper/location` (배송 중에만 기억, 응답 `{delivering}`) | 쇼퍼 | O01 |
| 관리자 웹 | `GET /admin`, `GET·POST /admin/login`, `POST /admin/logout`, `GET /admin/memberships`(`page`, 20건씩), `GET /admin/memberships/{id}/photo`, `POST /admin/memberships/{id}/approve`, `POST /admin/memberships/{id}/reject`, `GET /admin/memberships/approved`(`page`, 20건씩), `POST /admin/memberships/{id}/revoke`, `POST /admin/memberships/{id}/revoke/undo` | 관리자 세션 | M01 |
| 관리자 웹 | `GET /admin/reviews/reports`(`page`, 20건씩), `POST /admin/reviews/{reviewId}/delete`(`reason` 한 줄 1~200자), `POST /admin/reviews/{reviewId}/dismiss` | 관리자 세션 | — |

쇼퍼 조회·동작 응답의 고객 전화번호(`customerPhone`)·요청 사항(`requestNote`)·전체 주소는 담당 쇼퍼가 맡아 일하는 동안(`ASSIGNED`~`DELIVERING`)에만 준다. 수락 전과 수령 완료·취소 뒤에는 전화번호와 요청 사항은 null, 주소는 동네까지만 준다. 소분 방의 배송지(`splitRoom.orders`)는 주문마다 따로 판단하고, 주소를 동네까지만 줄 때는 매장 거리(`distanceFromStoreM`)도 null 이다.

### 오류 코드

오류 응답 본문은 `{ "code": "...", "message": "..." }` 다. 앱은 `code` 로 분기한다.

| 코드 | HTTP | 의미 |
| --- | --- | --- |
| INVALID_INPUT | 400 | 요청 값 검증 실패. 사진 올리기가 아닌 요청의 본문이 64KB 를 넘거나, 올린 파일이 JPEG·PNG 사진이 아닐 때도 이 코드다. JSON 을 받지 않는 `Accept` 로 부르면 같은 코드에 406 |
| UNAUTHORIZED | 401 | 로그인 필요·토큰 만료 |
| FORBIDDEN | 403 | 권한 없음 |
| NOT_FOUND | 404 | 대상 없음 |
| INTERNAL_ERROR | 500 | 서버 내부 오류 |
| SERVER_BUSY | 503 | 서버가 지금 일을 더 받지 못함. 사진 올리기가 몰려 3초 안에 사진을 열지 못할 때다. 요청은 잘못이 없고 잠시 뒤 다시 보내면 된다 |
| EMAIL_DUPLICATED | 409 | 이미 가입된 이메일 |
| NICKNAME_DUPLICATED | 409 | 다른 회원이 쓰는 닉네임 |
| NICKNAME_NOT_ALLOWED | 400 | 비속어가 든 닉네임 |
| INVALID_CREDENTIALS | 401 | 이메일 또는 비밀번호 불일치 |
| MEMBER_NOT_FOUND | 404 | 일치하는 회원 없음 |
| INVALID_PASSWORD | 400 | 회원 탈퇴에서 다시 입력한 비밀번호가 틀림. 토큰은 그대로 쓸 수 있다(401 이 아니다) |
| WITHDRAWAL_BLOCKED | 409 | 끝나지 않은 주문이나 모집 중인 소분 방이 있어 탈퇴할 수 없음 |
| INVALID_VERIFICATION_CODE | 400 | 인증번호 불일치 |
| VERIFICATION_CODE_EXPIRED | 400 | 인증 시간 초과 |
| TOO_MANY_REQUESTS | 429 | 10분 안에 로그인을 5번 넘게 시도함. 또는 비밀번호 재설정 인증번호를 이미 3번 받았거나 5번 틀린 뒤에 다시 요청함. 또는 아이디 찾기를 10분에 5번 넘게 함. 또는 회원 탈퇴에서 비밀번호를 5번 넘게 틀림 |
| MEMBERSHIP_NOT_APPROVED | 403 | 승인이 없거나 만료된 쇼퍼, 승인 취소의 효력이 생긴 쇼퍼 |
| MEMBERSHIP_REVIEW_BUSY | 503 | 전체 회원권 심사 대기가 상한(500건)에 닿아 새 사진을 받지 않음 |
| ADDRESS_LIMIT_EXCEEDED | 409 | 배송지가 이미 10개 |
| ORDER_NOT_CANCELABLE | 409 | 취소할 수 없는 주문 |
| OUT_OF_DELIVERY_RANGE | 400 | 배송 거리(20km) 밖 |
| INVALID_STATUS | 409 | 허용되지 않는 상태 전이 |
| DELIVERY_SLOT_CLOSED | 409 | 3시간이 안 남은 배송 시간 |
| ORDER_AMOUNT_CHANGED | 409 | 고객이 본 금액(`expectedAmount`)과 서버가 계산한 금액이 다름 |
| ORDER_ITEM_LIMIT_EXCEEDED | 400 | 견적·주문의 품목이 100가지를 넘음. `message` 에 한도가 들어 있다 |
| ORDER_AMOUNT_LIMIT_EXCEEDED | 400 | 견적·주문(소분 구매 포함)의 상품 금액이 1,000만 원을 넘음. `message` 에 한도가 들어 있다 |
| CART_FULL | 400 | 장바구니에 이미 100가지가 담겨 있는데 새 상품을 담음 |
| SPLIT_ROOM_CLOSED | 409 | 모집이 끝난 소분 방 |
| SPLIT_QUANTITY_EXCEEDED | 409 | 소분 방에 남은 수량보다 많이 고름 |
| SPLIT_ALREADY_JOINED | 409 | 이미 참여한 소분 방 |
| SPLIT_ROOM_HAS_MEMBERS | 409 | 다른 참여자가 있는 방을 삭제 |
| ORDER_ALREADY_ASSIGNED | 409 | 다른 쇼퍼가 먼저 수락 |
| NOT_AT_STORE | 400 | 매장 반경 밖에서 장보기 시작 |
| ITEMS_PENDING | 409 | 처리하지 않은 품목이 남은 채 결제 |
| RECEIPT_MISMATCH | 400 | 영수증과 주문 불일치 (지금은 쓰는 곳 없음) |
| REVIEW_WRITE_EXPIRED | 409 | 후기를 쓸 수 있는 기간(배달 완료일부터 30일)이 지남 |
| REVIEW_EDIT_EXPIRED | 409 | 후기를 고칠 수 있는 기간(배달 완료일부터 90일)이 지남. 지우기는 된다 |
| REVIEW_ALREADY_WRITTEN | 409 | 이미 후기를 쓴 품목 |
| REVIEW_ALREADY_REPORTED | 409 | 이미 신고한 후기 |
| REVIEW_REPORT_OWN | 400 | 내가 쓴 후기를 신고 |
| REVIEW_REPORT_LIMIT_EXCEEDED | 429 | 최근 24시간 동안 할 수 있는 신고 수(10건)를 넘음 |

## 10. 비기능 요구사항

- **오프라인**: 네트워크가 끊겨도 AI 장보기와 장바구니는 동작한다.
- **응답성**: 후기 요약은 캐시를 먼저 주고 비동기로 만든다. 온디바이스 추론은 메인 스레드를 막지 않는다.
- **개인정보**: AI 장보기 대화와 영수증 사진은 기기 밖으로 보내지 않는다. 다른 사람에게 보이는 이름은 가린다.
- **보안**: JWT 유효 기간 7일(비밀번호를 재설정하면 그전 토큰은 무효), 로그인 시도 제한, 비밀번호 BCrypt. API 키와 Firebase 서비스 계정 키는 서버 환경 변수로만 두고 Git 에 올리지 않는다.
- **정합성**: 상태 전이와 금액 계산은 서버에서만 한다. FCM 은 DB 저장이 끝난 뒤 보낸다.
