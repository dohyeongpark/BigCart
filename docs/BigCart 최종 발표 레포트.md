# BigCart 최종 발표 레포트

> 회원권이 없어도 앱으로 주문하면, 인증된 쇼퍼가 창고형 매장에서 대신 장을 봐 문 앞까지 배송하는 장보기 대행 앱

- SSAFY 최종 관통 프로젝트, 2026.12.11 ~ 12.24, 2인 팀
- 작성 기준: 2026-12-23 저장소의 코드와 DB 스키마. 문서와 코드가 다르면 코드를 따랐고, 다른 점은 [13장](#13-문서와-코드가-다른-점)에 모았다.
- 코드 기준은 12-23 master `cb82204`다. 희망 배송 시간, 품절 확인 팝업, AI 장보기 알레르기 처리까지 들어 있다.

## 목차

1. [프로젝트 소개](#1-프로젝트-소개)
2. [구현 현황](#2-구현-현황)
3. [전체 시나리오](#3-전체-시나리오)
4. [시스템 구성](#4-시스템-구성)
5. [앱 구조와 화면 흐름](#5-앱-구조와-화면-흐름)
6. [핵심 흐름 다이어그램](#6-핵심-흐름-다이어그램)
7. [ERD와 DB 설계](#7-erd와-db-설계)
8. [API](#8-api)
9. [AI 기능](#9-ai-기능)
10. [기술적으로 신경 쓴 점](#10-기술적으로-신경-쓴-점)
11. [테스트와 측정 결과](#11-테스트와-측정-결과)
12. [한계와 다음 단계](#12-한계와-다음-단계)
13. [문서와 코드가 다른 점](#13-문서와-코드가-다른-점)
14. [발표 순서와 예상 질문](#14-발표-순서와-예상-질문)

---

## 1. 프로젝트 소개

### 풀려는 문제

| 고객이 겪는 문제 | BigCart의 답 |
| --- | --- |
| 창고형 매장은 회원권이 있어야 살 수 있다 | 회원권을 인증받은 쇼퍼가 대신 산다 |
| 매장이 멀고 짐이 무겁다 | 매장에서 직선거리 20km 안이면 문 앞까지 배송한다 |
| 상품이 대용량이라 혼자 다 쓰기 어렵다 | 소분 구매 방에서 여러 명이 필요한 개수만 나눠 산다 |
| 무엇을 얼마나 사야 할지 모르겠다 | AI 장보기가 예산과 인원에 맞춰 매장 상품을 골라 준다 |
| 대용량이라 실패하면 손해가 크다 | AI가 후기를 3줄로 요약해 준다 |

### 사용자

| 사용자 | 하는 일 | 쓰는 화면 |
| --- | --- | --- |
| 고객 | 상품을 고르고 주문한 뒤 진행 상황을 본다 | Android 앱(고객 홈) |
| 쇼퍼 | 주문을 수락하고 장보기, 영수증 확인, 배송을 한다 | 같은 앱(쇼퍼 홈) |
| 관리자 | 쇼퍼의 회원권 사진을 보고 승인하거나 반려한다 | 관리자 웹 |

대상 매장은 코스트코 대구점과 대구혁신도시점이다.

### 팀과 역할

| 이름 | 담당 |
| --- | --- |
| 국가희 | Android 앱 전체(고객, 쇼퍼), 온디바이스 AI 장보기, 카드와 영수증 인식 |
| 박도형 | Spring Boot 서버, DB, 후기 요약, 관리자 웹, 배포 |

---

## 2. 구현 현황

"구현"은 코드가 있다는 뜻이다. 어디까지 확인했는지는 오른쪽 칸에 따로 적었다.

| 기능 | 상태 | 확인한 범위 |
| --- | --- | --- |
| 회원가입, 로그인, 아이디·비밀번호 찾기 | 구현 | 자동 테스트 |
| 매장 선택, 상품 목록·검색·상세 | 구현 | 자동 테스트, 화면 이미지 |
| 장바구니(고른 상품만 주문) | 구현 | 자동 테스트 |
| 주문서, 배송비·수수료 견적, 모의 결제 | 구현 | 에뮬레이터에서 주문 1건 성공(17,590원) |
| 희망 배송 날짜와 시간 | 구현 | 운영 서버에 연결해 확인. 고객 화면은 에뮬레이터와 Galaxy S23, 쇼퍼의 새 배송과 주문 상세는 S23. 배달 탭은 S23에서 가짜 데이터로 확인 |
| 쇼퍼 수락, 매장 도착, 담음·품절, 배송 | 구현 | 자동 테스트 |
| 품절 확인 팝업 | 구현 | Galaxy S23에서 가짜 데이터로 버튼 동작 확인. 실제 알림과 환불은 확인 전 |
| 영수증 인식과 주문 대조 | 구현 | 영수증 9장으로 측정 |
| 소분 구매(방 만들기, 참여, 나눠 배송) | 구현 | 자동 테스트, 진행 상황 갱신은 에뮬레이터 확인 |
| AI 장보기 | 구현 | 자동 테스트, 에뮬레이터에서 실제 모델로 대화 28마디와 땅콩 알레르기 4마디 |
| AI 후기 3줄 요약 | 구현 | 배포 서버에서 생성 확인 |
| 후기, 스탬프 등급, 알림함 | 구현 | 자동 테스트 |
| 쇼퍼 회원권 인증, 관리자 승인 | 구현 | 자동 테스트 |
| 푸시 알림(FCM) | 구현 | 실기기 수신 확인 전 |
| 매장 근처 도착 감지(지오펜스) | 구현 | 실제 매장 방문 확인 전 |
| 찜 | 일부 구현 | 서버 API는 있으나 앱은 아직 기기에만 저장 |
| 실제 결제(PG), 쇼퍼 실시간 위치 | 만들지 않음 | 프로젝트 범위 밖 |

---

## 3. 전체 시나리오

아래 주문은 화면 이미지에 나온 예시 주문 #1024를 따라간다. 화면 이미지는 앱의 스냅샷 테스트가 현재 화면 코드를 예시 데이터로 그린 것이다. 그래서 상품 사진 자리에 아이콘이 보이고, 화면마다 날짜와 상품이 조금씩 다르다. 실제 앱은 서버가 준 상품 사진을 보여 준다. 예시 주소는 회색으로 가렸다.

> **주인공 민지(29세, 1인 가구).** 토요일 저녁까지 달걀과 요거트가 필요하다. 회원권도 차도 없고, 대용량이 부담스럽다.

### 한눈에 보기

```mermaid
flowchart LR
    A["1 매장 선택"] --> B["2 AI 추천<br/>또는 상품 검색"]
    B --> C["3 장바구니"]
    C --> D["4 날짜·시간·주소<br/>모의 결제"]
    D --> E["5 쇼퍼 수락"]
    E --> F["6 매장 도착<br/>장보기"]
    F --> G["7 영수증 대조<br/>결제 완료"]
    G --> H["8 문 앞 배송"]
    H --> I["9 스탬프·후기"]
```

### 장면 1. 매장을 고르고 상품을 찾는다 (고객)

민지는 로그인한 뒤 가까운 대구점을 고른다. 홈에서 인기 상품을 보고, 상품 상세에서 AI 후기 요약을 읽는다.

| 로그인 | 매장 선택 | 홈 | 상품 목록 | 상품 상세 |
| --- | --- | --- | --- | --- |
| <img src="final-report/images/c01_login.png" width="150" alt="로그인 화면"> | <img src="final-report/images/c02_store.png" width="150" alt="가까운 매장을 고르는 화면"> | <img src="final-report/images/c03_home.png" width="150" alt="고객 홈"> | <img src="final-report/images/c04_category.png" width="150" alt="상품 목록"> | <img src="final-report/images/c05_product.png" width="150" alt="후기 요약이 있는 상품 상세"> |

### 장면 2. AI에게 장보기를 맡긴다 (고객)

"1인 일주일 장보기 10만원으로 해줘"라고 말하면, AI가 매장에 있는 상품만 골라 이유와 함께 보여 준다. 매장에 없는 상품은 없다고 알려 준다. 담을지는 민지가 직접 정한다. 대화는 기기 안에서만 처리한다.

| 첫 화면 | 추천 결과 | 없는 상품 안내 | 담은 상품 확인 |
| --- | --- | --- | --- |
| <img src="final-report/images/a01_start.png" width="180" alt="AI 장보기 첫 화면"> | <img src="final-report/images/a02_result.png" width="180" alt="예산 안에서 고른 추천 목록"> | <img src="final-report/images/a03_missing.png" width="180" alt="매장에 없는 상품을 알려 주는 화면"> | <img src="final-report/images/a04_cart.png" width="180" alt="추천 화면에서 펼친 장바구니"> |

### 장면 3. 날짜와 시간을 정하고 주문한다 (고객)

장바구니에서 주문할 상품만 체크한다. 배송 날짜(오늘부터 14일 뒤까지)와 시간(오전 11시부터 오후 8시까지 1시간 단위, 주문 3시간 뒤부터)을 고르고 모의 결제를 한다. 금액은 모두 서버가 계산한다.

| 장바구니 | 날짜 선택 | 시간 선택 | 주문서 | 접수 |
| --- | --- | --- | --- | --- |
| <img src="final-report/images/c06_cart.png" width="150" alt="주문할 상품을 고른 장바구니"> | <img src="final-report/images/c07_date.png" width="150" alt="배송 날짜 달력"> | <img src="final-report/images/c08_time.png" width="150" alt="배송 시간 선택 팝업"> | <img src="final-report/images/c09_checkout.png" width="150" alt="금액이 나온 주문서"> | <img src="final-report/images/c10_placed.png" width="150" alt="주문이 접수된 화면"> |

예시 주문의 금액은 이렇게 나온다.

| 항목 | 계산 | 금액 |
| --- | --- | ---: |
| 상품가 | 4개 합계 | 34,440원 |
| 대행 수수료 | 상품가의 10%, 100원 단위로 올림 | 3,500원 |
| 배송비 | 기본 | 3,500원 |
| 등급 할인 | 웰컴 등급 0% | 0원 |
| **모의 결제 금액** |  | **41,440원** |

### 장면 4. 쇼퍼가 수락하고 매장으로 간다 (쇼퍼)

쇼퍼에게 새 주문이 뜬다. 희망 배송 시간을 보고 수락한다. 매장 반경 200m 안에 들어와야 장보기를 시작할 수 있다. 두 명이 동시에 수락해도 한 명만 배정된다.

| 쇼퍼 홈 | 새 배송 | 주문 수락 | 매장 도착 |
| --- | --- | --- | --- |
| <img src="final-report/images/s02_home.png" width="180" alt="진행 중인 주문이 보이는 쇼퍼 홈"> | <img src="final-report/images/s03_new.png" width="180" alt="받을 수 있는 배송 목록"> | <img src="final-report/images/s04_accept.png" width="180" alt="주문 내용과 수락 버튼"> | <img src="final-report/images/s05_arrive.png" width="180" alt="매장 도착과 장보기 시작 버튼"> |

### 장면 5. 장을 보다가 품절을 만난다 (쇼퍼, 고객)

쇼퍼가 품목마다 담음 또는 품절을 누른다. 품절은 고객 알림과 환불로 이어져 팝업으로 한 번 더 묻는다. [확인]을 눌러야 품절로 처리하고, [취소]를 누르거나 바깥을 누르면 팝업만 닫힌다. 예시에서는 베이글이 품절이라 8,990원이 자동으로 환불된다. 민지의 화면에도 이어서 반영되고 알림이 온다.

| 쇼퍼: 장보기 | 쇼퍼: 품절 확인 | 고객: 장보는 중 | 고객: 알림함 |
| --- | --- | --- | --- |
| <img src="final-report/images/s06_picking.png" width="180" alt="품목별 담음과 품절 버튼"> | <img src="final-report/images/s07_soldout.png" width="180" alt="품절 처리를 다시 묻는 팝업"> | <img src="final-report/images/c11_shopping.png" width="180" alt="품목별 진행 현황과 품절 환불"> | <img src="final-report/images/c15_notifications.png" width="180" alt="품절 안내가 온 알림함"> |

- 일부만 품절이면 그 상품값만 환불한다.
- 모두 품절이면 주문을 자동으로 취소하고 전액 환불한다.

### 장면 6. 영수증을 찍어 맞춰 본다 (쇼퍼)

쇼퍼가 영수증을 찍으면 기기 안에서 글자를 읽어 주문과 비교한다. 다른 품목은 빨간색으로 표시하고 직접 확인하게 한다. 사진은 서버로 보내지 않고 품목, 가격, 합계만 보낸다.

| 일치 | 확인 필요 | 결제 완료 |
| --- | --- | --- |
| <img src="final-report/images/s08_receipt.png" width="200" alt="영수증과 주문이 일치한 화면"> | <img src="final-report/images/s09_mismatch.png" width="200" alt="한 품목이 다른 화면"> | <img src="final-report/images/s10_paid.png" width="200" alt="결제 완료와 배송 출발"> |

### 장면 7. 문 앞에 배송하고 후기를 남긴다 (쇼퍼, 고객)

쇼퍼가 문 앞 사진을 올리면 배달이 끝난다. 민지는 스탬프를 받고 산 상품에 후기를 쓴다. 후기가 쌓이면 장면 1에서 본 AI 요약에 쓰인다.

| 쇼퍼: 문 앞 배송 | 고객: 배송 중 | 고객: 배달 완료 | 고객: 후기 | 고객: 스탬프 |
| --- | --- | --- | --- | --- |
| <img src="final-report/images/s11_door.png" width="150" alt="문 앞 사진을 찍고 완료하는 화면"> | <img src="final-report/images/c12_delivering.png" width="150" alt="배송 중 단계"> | <img src="final-report/images/c13_completed.png" width="150" alt="배달 완료와 스탬프 적립"> | <img src="final-report/images/c14_review.png" width="150" alt="별점과 후기 쓰기"> | <img src="final-report/images/c16_stamp.png" width="150" alt="마이 화면의 스탬프"> |

### 곁가지 1. 소분 구매

방장이 나눌 상품으로 방을 만들고, 참여자는 필요한 개수만 고른다. 모든 상품의 수량이 다 차면 쇼퍼가 수락할 수 있고, 토요일에 참여자마다 나눠 배송한다. 마감까지 다 차지 않으면 취소하고 전액 환불한다.

| 방 목록 | 방 상세 | 모집 완료 | 쇼퍼: 나눠 배송 |
| --- | --- | --- | --- |
| <img src="final-report/images/g01_list.png" width="180" alt="소분 구매 방 목록"> | <img src="final-report/images/g02_detail.png" width="180" alt="모인 수량이 보이는 방 상세"> | <img src="final-report/images/g03_full.png" width="180" alt="모집이 끝난 방"> | <img src="final-report/images/g04_delivery.png" width="180" alt="배송지가 두 곳인 소분 배달"> |

### 곁가지 2. 쇼퍼 인증과 정산

쇼퍼는 가입할 때 회원권 카드를 카메라로 찍어 낸다. 관리자가 승인해야 주문을 받을 수 있고, 승인은 1년 동안 유효하다. 카드 사진은 심사가 끝나면 지운다. 배송을 마치면 건당 3,500원이 정산 내역에 쌓인다.

| 승인 대기 | 정산 내역 |
| --- | --- |
| <img src="final-report/images/s01_pending.png" width="180" alt="관리자 확인을 기다리는 화면"> | <img src="final-report/images/s12_settlement.png" width="180" alt="일주일 정산 내역"> |

관리자 웹(2026-12-17 촬영, 쇼퍼 정보는 가림)

<img src="final-report/images/w01_admin.png" width="600" alt="회원권 승인 대기 목록">

---

## 4. 시스템 구성

### 전체 구성도

```mermaid
flowchart LR
    subgraph PHONE["Android 앱"]
        LLM["AI 장보기<br/>Gemma 4 E2B"]
        OCR["카드 · 영수증 인식<br/>ML Kit"]
        UI["고객 · 쇼퍼 화면<br/>Compose"]
        LOCAL[("기기 저장소<br/>Room, DataStore")]
        LLM --- UI
        OCR --- UI
        LOCAL --- UI
    end
    ADMIN["관리자 브라우저"]
    subgraph VM["GCP VM 1대, Docker Compose"]
        CADDY["Caddy<br/>HTTPS"]
        APP["Spring Boot<br/>API + 관리자 웹"]
        DB[("MySQL 8.4")]
        CADDY --> APP
        APP --> DB
    end
    EXT["외부 서비스<br/>FCM: 푸시<br/>SSAFY GMS: 후기 요약<br/>Gmail: 비밀번호 재설정"]
    KAKAO["카카오<br/>지도, 우편번호"]
    UI -->|"HTTPS, JWT"| CADDY
    UI --> KAKAO
    ADMIN -->|HTTPS| CADDY
    APP --> EXT
```

FCM은 서버가 보낸 주문, 품절, 승인 알림을 앱으로 전달한다.

### 데이터가 나가는 곳

| 데이터 | 처리하는 곳 | 밖으로 나가는 것 |
| --- | --- | --- |
| AI 장보기 대화 | 기기 | 없음 |
| 영수증 사진 | 기기 | 품목, 가격, 합계만 서버로 |
| 회원권 카드 사진 | 기기에서 읽고 서버로 제출 | 관리자가 심사한 뒤 삭제 |
| 상품 후기 | 서버 | 상품 이름과 후기 글을 GMS로. 작성자 이름과 주문 정보는 보내지 않음 |

### 기술 스택

| 영역 | 기술 |
| --- | --- |
| 앱 | Kotlin 2.2, Jetpack Compose Material 3, MVVM, Hilt, Navigation, Coroutines/Flow |
| 앱 데이터 | Retrofit 3, OkHttp 5, Room, DataStore, Coil |
| 앱 기기 기능 | CameraX, ML Kit, 위치·지오펜스, FCM, LiteRT-LM |
| 서버 | Java 21, Spring Boot 4.2, MyBatis 4.1, Thymeleaf(관리자 웹) |
| 인증 | JWT(HS256, 7일), BCrypt |
| DB | MySQL 8.4 |
| 테스트 | JUnit, Paparazzi(화면 이미지), Testcontainers |
| 배포 | GitLab CI, Docker Compose, Caddy, GCP VM |

앱은 Android 8.0(API 26) 이상에서 설치된다.

### 배포 흐름

```mermaid
flowchart LR
    DEV["개발자"] -->|"MR을 master에 합침"| GL["GitLab"]
    GL --> T["test-server<br/>서버 테스트"]
    T -->|통과| D["deploy-server<br/>VM의 러너가 실행"]
    D --> C["Docker Compose<br/>caddy · app · mysql"]
```

---

## 5. 앱 구조와 화면 흐름

### 모듈

```mermaid
flowchart TB
    app["app<br/>시작점, 전체 화면 이동"]
    customer["customer<br/>고객 화면과 데이터"]
    shopper["shopper<br/>쇼퍼 화면과 데이터"]
    ai["ai<br/>AI 장보기"]
    core["core<br/>디자인 시스템, 네트워크, 공통 기능"]
    app --> customer
    app --> shopper
    app --> ai
    app --> core
    customer --> ai
    customer --> core
    shopper --> core
    ai --> core
```

고객과 쇼퍼 모듈은 서로를 모른다. 한쪽을 고쳐도 다른 쪽에 영향이 적고, 공통 화면 요소는 core 한 곳에서 관리한다.

### 화면 하나가 움직이는 방식 (MVVM)

```mermaid
flowchart LR
    S["화면<br/>Composable"] -->|"버튼 누름"| V["ViewModel"]
    V -->|"화면 상태 StateFlow"| S
    V --> R["Repository<br/>인터페이스"]
    R --> RM["Remote 구현<br/>실제 서버"]
    R -.-> FK["Fake 구현<br/>서버 없이 확인"]
    RM --> API["Retrofit"]
```

서버가 없을 때는 Fake로 모든 버튼 흐름을 먼저 만들었다. 지금은 모두 Remote에 연결돼 있다.

### 고객 화면 흐름

```mermaid
flowchart TB
    SP["시작"] --> LG["로그인"]
    LG --> SU["회원가입"]
    LG --> FI["아이디 · 비밀번호 찾기"]
    LG -->|고객| HM["고객 홈"]
    HM --> PL["상품 둘러보기"]
    HM --> AI["AI 장보기"]
    HM --> GB["소분 구매"]
    HM --> MY["마이"]
    HM --> NT["알림함"]
    PL --> PD["상품 상세"]
    PD --> CT["장바구니"]
    AI --> CT
    CT --> CO["주문서"]
    CO --> OD["주문 상세"]
    GB --> OD
    MY --> OL["주문 내역"]
    OL --> OD
    NT --> OD
    OD --> DC["배달 완료"]
    DC --> RV["후기 쓰기"]
```

### 쇼퍼 화면 흐름

```mermaid
flowchart TB
    LG["로그인"] -->|"승인 전"| PD["승인 대기"]
    LG -->|"승인됨"| HM["오늘 주문"]
    SU["쇼퍼 가입<br/>회원권 촬영"] --> PD
    PD -->|"관리자 승인"| HM
    HM --> NW["새 배송"]
    HM --> DV["배달"]
    HM --> MY["마이"]
    NW --> OR["주문 처리"]
    DV --> OR
    OR --> RC["영수증 확인"]
    RC --> OR
    MY --> ST["정산 내역"]
    MY --> CP["완료한 배달"]
```

---

## 6. 핵심 흐름 다이어그램

### 주문 상태

```mermaid
stateDiagram-v2
    [*] --> PLACED: 고객 주문
    PLACED --> ASSIGNED: 쇼퍼 수락
    PLACED --> CANCELED: 고객 취소
    ASSIGNED --> SHOPPING: 매장 도착 (200m 안)
    SHOPPING --> PAID: 영수증 확인 뒤 결제 완료
    SHOPPING --> CANCELED: 모든 품목 품절
    PAID --> DELIVERING: 배송 출발
    DELIVERING --> COMPLETED: 문 앞 사진 등록
    COMPLETED --> [*]
    CANCELED --> [*]
```

상태는 서버만 바꾼다. 앱은 서버가 돌려준 상태를 그대로 보여 준다.

### 주문부터 배송까지

```mermaid
sequenceDiagram
    autonumber
    actor C as 고객 앱
    participant S as 서버
    participant D as MySQL
    actor P as 쇼퍼 앱
    C->>S: 견적 요청 (상품, 주소)
    S-->>C: 상품가, 수수료, 배송비, 할인
    C->>S: 주문 (날짜, 시간, 주소)
    S->>D: 주문과 품목 저장, 가격과 요율도 함께 기록
    S-->>P: 새 주문 알림
    P->>S: 수락
    S->>D: 아직 PLACED일 때만 배정
    S-->>C: 쇼퍼 배정 알림
    P->>S: 매장 도착 (현재 위치)
    S->>S: 매장과의 거리 확인 (200m)
    loop 품목마다
        P->>S: 담음 또는 품절
        S-->>C: 진행 상황 반영, 품절이면 환불 알림
    end
    P->>P: 영수증 촬영, 기기에서 인식
    P->>S: 인식 결과 전송, 결제 완료
    P->>S: 배송 출발
    P->>S: 문 앞 사진
    S->>D: 완료, 스탬프 적립
    S-->>C: 배달 완료 알림
```

### 소분 구매 방 상태

```mermaid
stateDiagram-v2
    [*] --> OPEN: 방 만들기
    OPEN --> FULL: 모든 상품의 수량이 다 참
    OPEN --> CANCELED: 방장이 삭제하거나 마감까지 안 참
    FULL --> CANCELED: 배송일 낮 12시까지 쇼퍼 없음, 또는 모두 품절
    FULL --> [*]: 배송 완료
```

- 배송일은 방을 만든 날부터 2일 이상 지난 첫 토요일이다.
- 모집은 배송일 0시에 마감한다.
- 낱개 값은 묶음 가격을 개수로 나눠 100원 단위로 올린다. 예: 25,000원 ÷ 12개 → 2,100원

### 쇼퍼 회원권 인증

```mermaid
sequenceDiagram
    actor P as 쇼퍼 앱
    participant S as 서버
    actor A as 관리자 웹
    P->>P: 카드 촬영, 기기에서 이름과 번호 확인
    P->>S: 회원권 사진 제출
    S->>S: 승인 대기로 저장
    A->>S: 대기 목록과 사진 확인
    A->>S: 승인 또는 반려(사유)
    S->>S: 카드 사진 삭제
    S-->>P: 결과 알림
```

### 알림

```mermaid
sequenceDiagram
    participant O as 주문 처리
    participant D as MySQL
    participant E as 발송 전용 스레드
    participant F as FCM
    O->>D: 주문 변경과 알림을 함께 저장
    Note over O,D: 저장이 확정된 뒤에만 다음으로 간다
    O->>E: 발송 요청
    E->>F: 푸시
    F-->>E: 실패하면 한 번 더 시도
```

푸시를 놓쳐도 알림함에는 남는다. 고객의 주문 상세 화면은 열려 있는 동안 10초마다 다시 조회한다.

---

## 7. ERD와 DB 설계

서버 테이블은 19개다. 아래 ERD는 관계를 읽기 쉽게 키와 중요한 칸만 넣었다. 모든 칸이 있는 ERD는 [BigCart DB 설계](<BigCart DB 설계.md>) 2장에 있다.

### 전체 관계

```mermaid
erDiagram
    users ||--o{ shopper_membership : "제출, 심사"
    users ||--o{ user_address : "배송지"
    users ||--o{ orders : "주문"
    users |o--o{ orders : "쇼퍼 배정"
    users ||--o{ cart_item : "담기"
    users ||--o{ wishlist : "찜"
    users ||--o{ review : "작성"
    users ||--o{ stamp_history : "적립"
    users ||--o{ notification : "수신"
    users ||--o{ split_room : "방장"
    users |o--o{ order_status_history : "변경한 사람"
    store ||--o{ orders : "매장"
    store ||--o{ split_room : "매장"
    orders ||--|{ order_item : "품목"
    orders ||--|{ order_status_history : "상태 이력"
    orders ||--o| stamp_history : "주문당 1회"
    orders |o--o{ notification : "관련 주문"
    split_room ||--|{ split_room_product : "나눌 상품"
    split_room |o--o{ orders : "참여 주문"
    product ||--o{ order_item : "주문된 상품"
    product ||--o{ split_room_product : "나눌 상품"
    product ||--o{ cart_item : "담은 상품"
    product ||--o{ wishlist : "찜한 상품"
    product ||--o{ review : "후기"
    product ||--o| review_summary : "AI 요약"
    product ||--o| product_description : "설명"
    product ||--o{ product_notice : "고시 정보"
    order_item |o--o| review : "구매 확인"
    app_setting {
        varchar setting_key PK
        varchar setting_value
    }
```

### 주문과 소분 구매

```mermaid
erDiagram
    users ||--o{ orders : "customer_id"
    users |o--o{ orders : "shopper_id"
    store ||--o{ orders : "store_id"
    split_room |o--o{ orders : "split_room_id"
    orders ||--|{ order_item : "order_id"
    orders ||--|{ order_status_history : "order_id"
    split_room ||--|{ split_room_product : "split_room_id"
    product ||--o{ order_item : "product_id"
    product ||--o{ split_room_product : "product_id"

    users {
        bigint id PK
        varchar email UK
        varchar password_hash "BCrypt"
        varchar nickname UK
        varchar role "CUSTOMER, SHOPPER, ADMIN"
        int stamp_count
        varchar fcm_token
    }
    store {
        bigint id PK
        varchar name
        decimal lat
        decimal lng
        int arrive_radius_m "200"
        int delivery_radius_km "20"
    }
    product {
        bigint id PK
        varchar name
        varchar category
        int price
        int share_unit_count "소분할 수 있는 낱개 수"
        int total_order_count
        decimal rating_avg
    }
    orders {
        bigint id PK
        bigint customer_id FK
        bigint shopper_id FK "배정 전에는 NULL"
        bigint store_id FK
        bigint split_room_id FK "일반 주문은 NULL"
        varchar status
        date delivery_date
        time delivery_time "소분 주문은 NULL"
        decimal fee_rate "주문할 때의 수수료율"
        decimal discount_rate "주문할 때의 할인율"
        int item_amount
        int fee
        int delivery_fee
        int approved_amount
        int refund_amount
        int final_amount
        varchar cancel_reason
    }
    order_item {
        bigint id PK
        bigint order_id FK
        bigint product_id FK
        varchar product_name "주문할 때의 이름"
        int unit_price "주문할 때의 가격"
        int quantity
        varchar status "PENDING, PICKED, SOLD_OUT"
    }
    order_status_history {
        bigint id PK
        bigint order_id FK
        varchar status
        bigint changed_by FK "자동 변경은 NULL"
        datetime changed_at
    }
    split_room {
        bigint id PK
        bigint store_id FK
        bigint host_id FK
        varchar title
        varchar status "OPEN, FULL, CANCELED"
        date delivery_date
        datetime closes_at
    }
    split_room_product {
        bigint id PK
        bigint split_room_id FK
        bigint product_id FK
        int bundle_price
        int bundle_count
        int unit_price
    }
```

### 회원, 후기, 개인화

```mermaid
erDiagram
    users ||--o{ shopper_membership : "user_id"
    users ||--o{ user_address : "user_id"
    users ||--o{ review : "user_id"
    users ||--o{ cart_item : "user_id"
    users ||--o{ stamp_history : "user_id"
    users ||--o{ notification : "user_id"
    product ||--o{ review : "product_id"
    product ||--o| review_summary : "product_id"
    product ||--o{ cart_item : "product_id"

    shopper_membership {
        bigint id PK
        bigint user_id FK
        varchar card_image_url
        varchar status "PENDING, APPROVED, REJECTED"
        varchar reject_reason
        bigint reviewed_by FK "심사한 관리자"
    }
    user_address {
        bigint id PK
        bigint user_id FK
        varchar label
        char zonecode
        varchar road_address
        varchar detail
        boolean is_default
    }
    review {
        bigint id PK
        bigint user_id FK
        bigint product_id FK
        bigint order_item_id FK "산 품목, UNIQUE"
        tinyint rating "1~5"
        varchar content
        boolean is_seed "시연용 후기"
    }
    review_summary {
        bigint product_id PK
        varchar features "제품 특징 두 문장"
        varchar recommended_for
        int based_on_count
        varchar model
    }
    cart_item {
        bigint user_id PK
        bigint product_id PK
        int quantity
    }
    stamp_history {
        bigint id PK
        bigint user_id FK
        bigint order_id FK "UNIQUE"
    }
    notification {
        bigint id PK
        bigint user_id FK
        varchar type
        varchar title
        varchar body
        bigint order_id FK
        datetime read_at "NULL이면 안 읽음"
    }
```

`wishlist`는 `cart_item`에서 수량만 뺀 모양이다.

### 테이블 설명

| 묶음 | 테이블 | 담는 것 |
| --- | --- | --- |
| 회원 | `users` | 고객, 쇼퍼, 관리자 계정 |
|  | `shopper_membership` | 회원권 제출과 심사 결과 |
|  | `user_address` | 저장한 배송지 |
| 매장·상품 | `store` | 매장 위치, 도착 반경, 배송 반경 |
|  | `product` | 상품, 가격, 누적 주문 수, 평점 |
|  | `product_description`, `product_notice` | 상품 설명과 고시 정보 |
| 주문 | `orders`, `order_item` | 주문과 품목 |
|  | `order_status_history` | 상태가 언제 누구에 의해 바뀌었는지 |
| 소분 구매 | `split_room`, `split_room_product` | 방과 나눌 상품 |
| 후기 | `review`, `review_summary` | 후기와 AI 요약 |
| 개인화 | `cart_item`, `wishlist` | 장바구니와 찜 |
|  | `stamp_history`, `notification` | 스탬프 적립과 알림함 |
| 설정 | `app_setting` | 수수료율, 상품 목록 버전 등 |

### 설계에서 고른 것

| 결정 | 이유 |
| --- | --- |
| 주문에 상품 이름, 가격, 수수료율을 복사해 둔다 | 나중에 가격이나 요율이 바뀌어도 지난 주문 금액이 그대로다 |
| 상태가 바뀔 때마다 이력을 한 줄 남긴다 | 누가 언제 바꿨는지 따라갈 수 있다 |
| 스탬프 이력은 주문마다 한 줄만 허용한다 | 완료 요청이 두 번 와도 한 번만 적립된다 |
| 소분 참여도 `orders`에 저장한다 | 일반 주문의 결제, 배송, 환불 흐름을 다시 쓴다 |
| 평점과 주문 수를 `product`에 미리 계산해 둔다 | 목록을 열 때마다 세지 않는다 |

기기 안에는 Room 테이블 3개가 있다. `catalog_cache`와 `catalog_meta`는 AI 장보기용 상품 사본과 버전이고, `cart_item`은 장바구니 사본이다.

---

## 8. API

앱이 쓰는 REST API는 65개이고, 관리자 웹 주소 8개가 따로 있다. 컨트롤러의 매핑을 세어 확인했다. 상세 요청과 응답은 서버의 Swagger에서 볼 수 있다.

| 영역 | 개수 | 주요 경로 |
| --- | ---: | --- |
| 인증 | 9 | `/api/auth/signup`, `/login`, `/password-reset` |
| 내 정보 | 5 | `/api/members/me`, `/nickname`, `/fcm-token` |
| 배송지 | 5 | `/api/addresses` |
| 매장, 상품, 카탈로그 | 4 | `/api/stores`, `/api/products`, `/api/catalog` |
| 후기 | 4 | `/api/products/{id}/reviews`, `/api/reviews/{id}` |
| 장바구니, 찜 | 6 | `/api/cart`, `/api/wishlist` |
| 주문, 배송 시간 | 6 | `/api/orders`, `/api/orders/quote`, `/api/delivery-slots` |
| 소분 구매 | 9 | `/api/split-rooms`, `/{id}/orders` |
| 쇼퍼 주문 | 11 | `/api/shopper/orders/{id}/accept`, `/arrive`, `/pay`, `/depart` |
| 쇼퍼 인증, 정산 | 3 | `/api/shoppers/membership`, `/api/shopper/settlements` |
| 알림 | 3 | `/api/notifications` |

오류는 코드와 메시지를 담은 JSON으로 돌려준다. 코드는 28가지이고, 앱이 코드에 맞는 안내를 보여 준다.

---

## 9. AI 기능

| 기능 | 처리 위치 | 기술 | 이렇게 정한 이유 |
| --- | --- | --- | --- |
| AI 장보기 | 기기 | Gemma 4 E2B + 상품 검색 + 규칙 검사 | 대화가 밖으로 나가지 않는다 |
| 영수증·회원권 인식 | 기기 | ML Kit + 규칙 | 0.2초로 빠르고 없는 값을 지어내지 않는다 |
| 후기 3줄 요약 | 서버 | GMS gpt-5.4-nano | 공개된 후기라 서버에서 한 번 만들어 모두에게 보여 준다 |

### 9.1 AI 장보기

```mermaid
flowchart TB
    U["사용자 말"] --> G{"입력 검사<br/>200자, 지시문 주입"}
    G -->|걸림| X["안내"]
    G -->|통과| Q["예산 · 인원 · 기간은<br/>정규식으로 뽑기"]
    Q --> I["모델 1회차<br/>말뜻, 찾을 상품, 뺄 것"]
    I -->|"질문 · 잡담"| T["검사한 답변"]
    I -->|"장보기와 무관"| X
    I -->|추천| R["매장 상품에서 검색<br/>알레르기 상품 빼기<br/>후보 최대 20개"]
    R --> P["모델 2회차<br/>후보 번호와 이유 고르기"]
    P --> O["출력 검사"]
    P -->|"형식 오류 3번"| B["규칙으로 추천"]
    B --> O
    O --> C["추천 목록<br/>담기는 사용자가 결정"]
```

핵심은 **모델에게 맡길 것과 맡기지 않을 것을 나눈 점**이다.

| 모델이 하는 일 | 앱의 규칙이 하는 일 |
| --- | --- |
| 말뜻 파악("비 와서 몸이 으슬으슬하네") | 예산, 인원, 기간 뽑기 |
| 어울리는 상품 떠올리기 | 실제로 있는 상품인지 확인 |
| 후보 가운데 고르기 | 이름과 가격은 카탈로그 값으로 표시 |
| 고른 이유 쓰기 | 예산을 넘으면 빼기 |
|  | 알레르기가 있으면 뺄 상품과 안내 문구 정하기 |
|  | 성분, 보관 기한 질문에는 포장 확인 안내 |

모델 파일이 없는 폰에서는 규칙만으로 추천한다. 자유로운 대화는 모델이 있어야 한다.

**모델이 먼저 말뜻을 읽도록 바꾼 결과** (에뮬레이터, CPU, 같은 대화 28마디)

| 항목 | 고치기 전 | 고친 뒤 |
| --- | ---: | ---: |
| 형식 오류가 난 마디 | 16 | 0 |
| 모델이 고른 추천 | 3 | 21 |
| 규칙으로 고른 추천 | 17 | 1 |
| 모델 호출 수 | 80 | 49 |
| 응답 시간 중앙값 | 28초 | 21초 |

이 표는 문제를 고칠 때 본 대화로 다시 잰 것이라, 처음 보는 대화에서는 더 나쁠 수 있다. 두 번 잰 에뮬레이터도 서로 달라 시간은 참고만 한다. **실제 폰에서의 응답 시간은 이 구조로 아직 재지 않았다.**

**알레르기는 모델에 맡기지 않는다**

"땅콩 알러지 있는데 땅콩 없는걸 추천해줘"라고 했을 때 모델은 견과류와 초콜릿을 찾으려 했고, 이유에는 "안전해요"라고 썼다. 그래서 앱이 직접 거른다.

| 항목 | 앱이 하는 일 |
| --- | --- |
| 뺄 상품 | 상품 이름과 분류를 보고 넓게 뺀다. 땅콩이면 견과류, 과자, 시리얼, 빵, 디저트, 건강식품과 이름에 견과·초코가 든 상품 |
| 안내 | 추천마다 포장의 알레르기 표시를 확인하라고 알린다 |
| 모델이 쓴 "안전해요" | 보여 주지 않는다 |
| 다음 요청 | 새 대화를 시작할 때까지 계속 지킨다 |

- 실제 모델로 땅콩 알레르기 대화 4마디를 돌렸고, 땅콩이나 견과가 들어갈 만한 상품은 나오지 않았다.
- 우유, 계란, 갑각류·해산물, 밀, 콩도 같은 방식으로 뺀다. 이 다섯 가지는 전체 상품 391개로 단위 테스트했고 실제 모델로는 돌려 보지 않았다.
<img src="final-report/images/a05_allergy.png" width="200" alt="알레르기 상품을 빼고 포장 확인을 안내하는 화면">

- **카탈로그에 성분표가 없어 남은 상품이 안전하다고 보장하지 못한다.** 먹어도 되는 상품이 빠질 수도 있다.

**모델 고르기** (Galaxy S23, 예전 구조, 요청 6개)

| 모델 | 평균 응답 | 최대 메모리 |
| --- | ---: | ---: |
| Gemma 4 E2B (선택) | 17.2초 | 2.5GB |
| Gemma 4 E4B | 35.7초 | 4.5GB |

E2B는 형식 오류가 없었지만 요청 6개 중 3개만 모델이 끝까지 골랐다. 그래서 규칙 추천을 함께 둔다. 전체 비교는 [S23 측정 기록](../portfolio/ai/2026-12-17-a01-s23-ondevice-comparison.md)에 있다.

### 9.2 영수증 인식

글자는 ML Kit가 읽고, 품목과 가격을 짝짓는 일은 규칙이 한다.

| 항목 | 결과 |
| --- | ---: |
| 품목을 맞게 읽음 | 34 / 37 |
| 읽을 수 없는 영수증을 못 읽는다고 답함 | 4 / 4 |
| 없는 값을 지어낸 경우 | 0 |
| 걸린 시간 | 0.2초 |

영수증 9장으로 잰 값이다. 기울어진 영수증은 보정을 넣은 뒤 0/9에서 9/9로 읽혔는데, 영수증 한 장을 변형한 것이라 다양한 영수증에서는 더 확인해야 한다. 인식 결과는 참고용이고 결제 금액을 바꾸지 않는다.

### 9.3 후기 3줄 요약

```mermaid
flowchart LR
    D["상품 상세 열기"] --> Q{"후기 5개 이상?"}
    Q -->|아니오| N["요약 없음"]
    Q -->|예| C["저장된 요약을 바로 보여 줌"]
    C --> T{"요약이 없거나<br/>후기가 5개 더 늘었나?"}
    T -->|예| G["뒤에서 새로 만들기"]
    G --> V{"형식 검사"}
    V -->|통과| S[("저장")]
    V -->|실패| R["한 번 더 시도"]
```

- 상품을 여는 사람은 요약이 만들어질 때까지 기다리지 않는다.
- 제품 특징 두 문장과 추천 대상 한 문장으로 나눈다. 여러 사람이 아쉬워한 점이 있으면 둘째 문장에 담는다.
- 새 프롬프트로 27번 호출해 1번이 형식 검사에 걸렸고, 응답 시간 중앙값은 1.3초였다.
- 시연용 후기는 만든 데이터다. 발표에서 실제 고객 후기라고 말하지 않는다.

---

## 10. 기술적으로 신경 쓴 점

| 문제 | 해결 |
| --- | --- |
| 쇼퍼 두 명이 같은 주문을 동시에 수락 | 아직 배정 전인 주문만 바꾸는 조건을 SQL에 넣고 행을 잠근다. 먼저 온 한 명만 성공한다 |
| 앱과 서버의 금액이 다를 위험 | 앱은 계산하지 않고 서버가 준 값만 보여 준다 |
| 주문은 취소됐는데 푸시는 나가는 상황 | DB 저장이 확정된 뒤에만 푸시를 보낸다 |
| 푸시를 놓쳐 화면이 옛 상태로 남음 | 알림함에 남기고, 주문 상세는 10초마다 다시 조회한다 |
| AI가 없는 상품이나 가격을 말함 | 카탈로그에 있는 번호만 받고 가격은 카탈로그 값으로 덮어쓴다 |
| 다른 사람의 이름이 보임 | 화면에서 이름 일부를 가린다 |
| 회원권 도용 | 갤러리 대신 카메라로만 찍고, 관리자가 심사하며, 사진은 심사 뒤 지운다 |

### 금액 규칙

| 항목 | 규칙 |
| --- | --- |
| 대행 수수료 | 상품가 × 10% × (1 − 등급 할인율), 100원 단위로 올림 |
| 배송비 | 3,500원, 할증이 붙으면 4,500원 |
| 등급 할인(수수료에만) | 웰컴 0% · 실버 10%(스탬프 3개) · 골드 20%(10개) · VIP 30%(20개) |
| 일부 품절 | 품절된 상품값만 환불 |
| 전부 품절 | 전액 환불하고 자동 취소 |
| 쇼퍼 정산 | 배달 1건에 3,500원 |

등급 구간과 할인율은 지금 코드에 있는 값이며 팀에서 최종 확정하지 않았다.

---

## 11. 테스트와 측정 결과

앱은 12-23에 master `cb82204`의 코드에 화면 그림 비교 테스트 수정을 더해 전체를 다시 돌렸다. 서버는 새로 돌리지 않았고 저장소 작업 기록에 남은 결과다.

| 대상 | 통과 / 전체 | 기록 |
| --- | ---: | --- |
| 서버 | 275 / 275 | 희망 배송 시간 작업 때. MySQL 8.0(운영은 8.4) |
| 앱 app | 2 / 2 | 12-23 전체 실행 |
| 앱 core | 50 / 50 | 위와 같음 |
| 앱 customer | 312 / 312 | 위와 같음 |
| 앱 shopper | 217 / 217 | 위와 같음 |
| 앱 ai | 207 / 207 | 위와 같음 |

customer 9개와 shopper 7개의 화면 그림 비교가 실패하던 것을 고쳤다. 11개는 화면을 바꾼 뒤 기준 그림을 새로 저장하지 않았고, 4개는 PC 언어에 따라 "○"의 글꼴이 달랐다. 나머지 1개는 테스트가 카카오 지도를 기다리다 빈 지도로 찍혔다. 앱 동작의 버그는 없었다.

| 측정 | 결과 | 조건 |
| --- | --- | --- |
| 후기 API 응답 | 중앙값 83ms, 95%가 101ms 안 | 402회, 네트워크 시간 포함 |
| 배포 서버의 후기 요약 | 처음 열고 8초 뒤 표시 | 요약이 없던 상품 |
| 소분 방 진행 상황 반영 | 2.0~12.1초 | 에뮬레이터, 10초마다 조회 |
| CI 테스트용 DB | 동시에 9개 → 1개, 메모리 4,060MiB → 490MiB | 테스트 시간은 60초 → 63초 |

### 아직 확인하지 않은 것

- 실제 폰에서 푸시 받기
- 실제 매장 앞에서 도착 감지, 그때의 배터리 사용량
- AI 장보기 새 구조의 폰 응답 시간
- 운영 서버에서 수락한 뒤 배달 탭의 희망 배송 시간
- 품절 팝업에서 [확인]을 누른 뒤의 실제 알림과 환불
- 최신 코드에서의 서버 전체 테스트

---

## 12. 한계와 다음 단계

| 한계 | 다음 단계 |
| --- | --- |
| 서버가 VM 1대이고 DB 백업이 없다 | 자동 백업, 무중단 배포 |
| 비밀번호를 바꿔도 이전 로그인 토큰이 최대 7일 유효하다 | 토큰 무효화 |
| FCM 요청에 시간 제한이 없다 | 시간 제한, 사라진 기기 토큰 정리 |
| 상품에 성분표가 없어 알레르기 안전을 보장하지 못한다 | 상품별 성분과 알레르기 정보 추가 |
| AI 추천은 모델을 두 번 불러 느리다 | 폰에서 측정한 뒤 호출 줄이기 |
| 결제는 모의 결제다 | 실제 PG 연결 |
| 배송 시간 범위가 앱과 서버에 따로 있다 | 이미 있는 배송 시간 API로 통일 |
| 찜이 기기에만 저장된다 | 이미 있는 서버 API에 연결 |
| 회원가입 때 적은 주소가 저장되지 않는다 | 가입 API에 주소 추가 |
| 폰을 다시 켜면 도착 감지가 사라진다 | 재부팅 뒤 다시 등록 |

---

## 13. 문서와 코드가 다른 점

레포트는 코드 쪽을 따랐다. 기존 문서는 고치지 않았다.

| 항목 | 문서 | 실제 코드 |
| --- | --- | --- |
| 서버 버전 | 명세서: Java 17, Spring Boot 3 | Java 21, Spring Boot 4.2 |
| 인증과 푸시 | 명세서: Spring Security, Firebase Admin SDK | 직접 만든 JWT 검사, FCM HTTP API |
| AI 장보기 모델 | 명세서: MediaPipe, Gemma 1B | LiteRT-LM, Gemma 4 E2B |
| AI 장보기 흐름 | 명세서: 후보 최대 25개, 보통 1회 호출 | 후보 최대 20개, 추천은 2회 호출 |
| 후기 요약 모델 | 일부 문서: Gemini | GMS gpt-5.4-nano |
| API 개수 | 62개(로그인 필요 49개) | 65개(로그인 필요 52개) |
| 테이블 개수 | 18개 | 19개 |
| 배송 시간 칸 | 명세서 데이터 모델: `delivery_slot` | `delivery_time` |
| 장바구니 저장 | `CLAUDE.md`: 기기에만 저장 | 서버에 저장하고 기기에 사본 |
| CI | 서버 구조 문서: 테스트를 돌리지 않음 | 서버 테스트를 통과해야 배포 |
| 새 주문 알림 | 서버 구조 문서: 할 일로 남음 | 구현됨 |
| 주문 화면 갱신 | 코드 개요 문서: 주기적 조회 없음 | 10초마다 조회 |

픽업존과 NFC 수령은 기획에서 빠졌다. 지금은 문 앞 배송만 있고, 코드에는 NFC를 언급한 옛 주석이 일부 남아 있다.

---

## 14. 발표 순서와 예상 질문

발표 시간은 `TODO:` 정해지면 나눈다.

| 순서 | 내용 | 보여 줄 것 |
| ---: | --- | --- |
| 1 | 문제와 한 줄 소개 | 1장 표 |
| 2 | 민지의 주문 시연 | 3장 장면 1~3 |
| 3 | 쇼퍼의 장보기와 품절 시연 | 3장 장면 4~7, 고객 화면을 나란히 |
| 4 | 소분 구매 | 3장 곁가지 1 |
| 5 | 구성도와 ERD | 4장, 7장 |
| 6 | AI: 모델과 규칙의 역할 나누기 | 9장 |
| 7 | 기술적으로 신경 쓴 점 | 10장 |
| 8 | 결과, 한계, 다음 단계 | 11장, 12장 |

시연 전에 고객용과 쇼퍼용 기기, 승인된 쇼퍼 계정, AI 모델 파일 설치를 확인한다. 도착 버튼은 매장 200m 안에서만 되므로 위치를 어떻게 맞출지도 정해 둔다.

| 예상 질문 | 답 |
| --- | --- |
| 왜 AI를 기기에서 돌렸나? | 대화를 밖으로 보내지 않기 위해서다. 대신 느리고 메모리를 많이 쓴다 |
| AI가 틀린 상품을 추천하면? | 매장에 없는 상품은 앱이 걸러 내고, 담는 것은 사용자가 정한다. 어색한 추천은 남아 있다 |
| 쇼퍼 두 명이 동시에 수락하면? | DB에서 먼저 처리된 한 명만 배정된다 |
| 알레르기가 있는 사람에게 안전한가? | 보장하지 못한다. 들어갈 만한 상품을 앱이 넓게 빼고, 추천마다 포장 확인을 안내한다 |
| 영수증을 잘못 읽으면? | 참고용이라 결제 금액은 바뀌지 않는다. 다른 품목은 쇼퍼가 직접 확인한다 |
| 품절이면 다른 상품으로 바꿔 주나? | 바꾸지 않고 환불한다. 대체하면 추가 결제나 가격 변동이 생길 수 있어서다 |
| 실제 결제가 되나? | 모의 결제다. 실제 PG 연결은 다음 단계다 |
