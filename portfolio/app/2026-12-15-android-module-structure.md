# 빅카트 Android 모듈 구조와 설계 이유

> 작성: 2026-12-15 · 기준: `settings.gradle.kts`, 각 모듈 `build.gradle.kts`, 패키지 폴더
> 공유 페이지(그림): https://claude.ai/artifact/AvTxieArTEfrJxXiWQWef7

## 1. 한 줄 요약

앱은 `app` · `customer` · `shopper` · `ai` · `core` 5개 모듈로 나뉘고, 의존은 위에서 아래로만 흐른다. 아래 모듈은 위 모듈을 참조하지 않는다.

```mermaid
graph TD
  app["app<br/>시작점 · 역할별 라우팅"]
  customer["customer<br/>고객 화면"]
  shopper["shopper<br/>쇼퍼 화면"]
  ai["ai<br/>AI 장보기 하네스"]
  core["core<br/>디자인 · 네트워크 · 토큰 · FCM"]
  app -->|고객 그래프| customer
  app -->|쇼퍼 그래프| shopper
  app -->|Hilt 조립| ai
  app -->|Route · TokenStore| core
  customer -->|AI 장보기 화면| ai
  customer --> core
  ai --> core
  shopper --> core
```

화살표 하나 = `build.gradle.kts`의 `implementation(project(":…"))` 한 줄.

| 모듈 | 참조 | 역할 | 주요 패키지 |
|---|---|---|---|
| app | core, customer, shopper, ai | 앱 시작점. 로그인 역할(고객/쇼퍼, 승인 여부)로 홈을 고르고 두 화면 그래프를 조립 | `BigCartApp`, `MainActivity`, `navigation/BigCartNavHost` |
| customer | core, ai | 고객 화면 | `ui/`(home·category·product·cart·order·mypage·notification·auth·ai), `data/`(cart·repository·remote·fake), `di/`, `navigation/` |
| shopper | core | 쇼퍼 화면 | `ui/`(pending·home·order·common), `data/`(repository·remote·fake), `di/`, `navigation/` |
| ai | core | AI 장보기 | `harness/`(InputGuard·ConstraintExtractor·ProductRetriever·OutputValidator·ShoppingAgent), `engine/`, `data/`(Room 카탈로그), `ui/` |
| core | 없음 | 공통 | `designsystem/`, `network/`(api·dto·ApiResult·AuthInterceptor), `datastore/TokenStore`, `fcm/`, `navigation/Routes`, `model/`, `util/NameMasker` |

## 2. 왜 나눴나

1. **역할이 다른 두 앱을 한 APK로**: 고객과 쇼퍼는 화면이 완전히 다르다. 각자 자기 모듈만 고치면 되고 서로의 코드를 실수로 건드리지 않는다.
2. **공통 코드는 한 곳에서**: 디자인 토큰·서버 API·로그인 토큰은 core에 한 번만 둔다.
3. **AI는 따로 테스트**: ai 하네스의 입력 검사·조건 추출·출력 검증을 안드로이드 없이 JVM 단위 테스트로 돌린다.
4. **빌드 속도**: Gradle은 바뀐 모듈만 다시 컴파일한다.

## 3. 대안 비교: app 하나에 다 두기 vs 지금 구조 (배포 가정)

배포 결과물은 두 방식 모두 APK/AAB 하나로 같다. 사용자는 차이를 못 느끼고, 차이는 개발 과정과 이후 확장에서 생긴다.

### app 단일 모듈

- 장점
  - 설정이 단순하다. `build.gradle.kts` 하나, 모듈 사이 Hilt·네비게이션 연결이 필요 없다.
  - 처음 시작이 빠르고 Gradle 지식이 덜 필요하다.
- 단점
  - 한 줄만 고쳐도 전체를 다시 컴파일한다.
  - 고객 코드가 쇼퍼 코드를 import해도 막을 수 없어 시간이 지나면 얽힌다.
  - 같은 폴더를 여럿이 고쳐 git 충돌이 잦다.

### 멀티모듈 (현재)

- 장점
  - **빌드 속도**: 바뀐 모듈만 다시 빌드.
  - **경계 강제**: shopper가 customer를 참조하면 컴파일 오류. 규칙을 사람이 아니라 Gradle이 지킨다.
  - **테스트 분리**: ai를 JVM에서 바로 테스트.
  - **배포 확장성**: 지금은 고객 앱 안에 쇼퍼 화면 코드도 함께 들어간다. 고객 앱·쇼퍼 앱을 따로 출시해야 하면 app 모듈만 둘로(app-customer → customer+core, app-shopper → shopper+core) 나누면 된다. 단일 모듈이었다면 코드를 다시 쪼개야 한다.
- 단점
  - 초기 설정이 번거롭다(모듈마다 플러그인·라이브러리 반복).
  - Route·DI 바인딩을 어느 모듈에 둘지 고민이 필요하다.
  - R8 난독화 규칙을 모듈마다 `consumer-rules.pro`로 챙겨야 한다.

### 판단

설정 비용은 이미 치렀고, 고객·쇼퍼 두 역할이 한 앱에 있는 상황이 모듈 분리의 이점이 가장 큰 경우라 현재 구조를 유지한다. 화면마다 모듈을 더 잘게 나누는 것은 2인 팀에 관리 부담이 커서 하지 않는다.

## 4. 지켜야 할 규칙

1. 화살표 반대 방향 참조 금지. 필요하면 그 코드를 아래 모듈로 내린다.
2. customer ↔ shopper는 서로 모른다. 둘 다 쓰는 것은 core로 옮긴다.
3. 화면 이동은 `core/navigation/Routes.kt`의 `Route`로만, 그래프 조립은 app의 `BigCartNavHost`에서.
4. 가짜 데이터 ↔ 실제 서버 교체는 각 모듈 `di`의 `@Binds` 한 줄만 바꾼다.

## 5. 포트폴리오용 메모 (TODO: 수치 갱신)

- 모듈 수: 5 (app, core, customer, shopper, ai)
- TODO: shopper만 수정했을 때 증분 빌드 시간 vs 전체 빌드 시간 측정
- TODO: ai 하네스 JVM 단위 테스트 개수·실행 시간
