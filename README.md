# BigCart

회원권이 없어도 앱으로 주문하면, 인증된 쇼퍼가 창고형 매장에서 대신 장을 봐 문 앞까지 배송하는 장보기 대행 앱이다.

- SSAFY 최종 관통 프로젝트, 2026.12.11 ~ 12.24
- 팀: 국가희(Android 앱, 온디바이스 AI), 박도형(서버, 관리자 웹)
- 대상 매장: 코스트코 대구점, 대구혁신도시점

## 주요 기능

- **주문 대행**: 고객이 주문하면 쇼퍼가 수락해 장을 보고 배송한다. 접수 → 배정 → 장보기 → 결제 → 배송 → 수령 6단계를 푸시로 알린다.
- **AI 장보기**: "일주일 아침거리, 5만 원 이내로 담아줘" 같은 요청을 기기 안의 Gemma 가 매장 상품 후보로 바꾼다. 대화는 서버로 보내지 않는다.
- **AI 후기 요약**: 상품 후기를 3줄로 요약해 보여준다.
- **영수증 인식**: 쇼퍼가 찍은 영수증을 기기에서 읽어 주문과 대조한다.
- **소분 구매**: 묶음 상품을 여러 고객이 낱개로 나눠 산다.
- **품절 처리**: 품절 품목은 대체 없이 차액을 환불하고, 전 품목이 품절이면 주문을 자동 취소한다.

## 기술

| 구분 | 기술 |
| --- | --- |
| Android | Kotlin, Jetpack Compose, MVVM, Hilt, Retrofit2, Room |
| 온디바이스 AI | LiteRT-LM + Gemma 4 E2B, ML Kit Text Recognition |
| 서버 | Java 21, Spring Boot 4.2, MyBatis, Flyway, MySQL 8.4, JWT, FCM |
| 생성형 AI API | OpenAI 호환 Chat Completions |
| 배포 | GitHub Actions, GCP VM(Docker Compose + Caddy) |

## 폴더

```
android/   Android 앱 (app, core, customer, shopper, ai 모듈)
server/    Spring Boot 서버와 관리자 웹
docs/      명세서, 설계 문서, 발표 레포트
```

## 실행

### 서버

Docker 와 JDK 21 이 필요하다.

```bash
cd server
cp .env.example .env    # DB 비밀번호를 정해 넣는다
docker compose up -d    # MySQL
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

서버가 뜰 때 Flyway 가 스키마를 적용하고, 로컬 DB 의 `users` 가 비어 있으면 `db-seed/` 시드를 넣는다. 스키마를 바꾸려면 `server/src/main/resources/db/migration/` 에 다음 버전 SQL 을 추가한다.

API 문서는 `http://localhost:8080/swagger-ui/index.html` 에서 본다. `local` 프로필로 띄운 서버에서만 열리고, 운영 서버에서는 꺼져 있다.

### 앱

Android Studio 에서 `android/` 폴더를 열고 `app` 을 실행한다. 로컬 서버를 쓰려면 `android/local.properties` 에 주소를 넣는다.

```
bigcart.baseUrl=http://10.0.2.2:8080/
```

AI 모델 파일(`.litertlm`)은 저장소에 없다. 없으면 AI 장보기는 규칙 기반 추천으로 동작한다. 자세한 내용은 [android/README.md](android/README.md)에 있다.

## 문서

- [개발 명세서](<docs/BigCart 개발 명세서.md>)
- [서버 구조](<docs/BigCart 서버 구조.md>)
- [DB 설계](<docs/BigCart DB 설계.md>)
- [서버 배포](<docs/BigCart 서버 배포.md>)
- [다른 PC 테스트 세팅](<docs/BigCart 다른 PC 테스트 세팅.md>)
- [최종 발표 레포트](<docs/BigCart 최종 발표 레포트.md>)
- [소분 구매 규칙과 API](<docs/BigCart 소분 구매 서버 작업.md>)
- 개발 중에 쓴 역할 분담·요청 문서는 [docs/archive](docs/archive) 에 있다.
