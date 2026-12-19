# 관리자 세션 쿠키에 Secure·SameSite 넣고 주소의 jsessionid 없애기

- Jira: SCRUM-73
- 커밋: `6249720` (수정) — 브랜치 `feature/SCRUM-73-admin-session-cookie`

## 배경

관리자 웹(회원권 승인)은 Tomcat 세션으로 로그인을 유지한다. 2026-12-19 서버 점검에서 두 가지를 찾았다.

- 로그인 응답 쿠키가 `JSESSIONID=…; Path=/; HttpOnly` 였다. `Secure` 가 없어서 브라우저가 http 요청에도 쿠키를 실어 보낼 수 있다.
- 로그인 뒤 이동 주소가 `/admin/memberships;jsessionid=…` 였다. 쿠키를 받기 전 첫 응답이라 Tomcat 이 주소에 세션 id 를 붙인다. 이 주소가 브라우저 기록·서버 로그·공유한 링크에 남으면 세션이 샌다.

`application.properties` 에 세션 쿠키 설정이 하나도 없었다.

## 변경 전 / 변경 후

| 항목 | 변경 전 | 변경 후 |
| --- | --- | --- |
| 로그인 뒤 이동 주소 | `/admin/memberships;jsessionid=E5135364…` | `/admin/memberships` |
| 세션 쿠키 (기본 프로필 = 배포 서버) | `Path=/; HttpOnly` | `Path=/; HttpOnly; Secure; SameSite=Lax` |
| 세션 쿠키 (`local` 프로필) | `Path=/; HttpOnly` | `Path=/; HttpOnly; SameSite=Lax` (http 로 열어서 Secure 끔) |
| 설정 | 없음 | `application.properties` 3줄, `application-local.properties` 1줄 |

배포 서버는 이름 없는 기본 프로필로 돌고 Caddy 가 HTTPS 로 받는다. 그래서 기본값을 안전한 쪽(Secure 켬)으로 두고, http 로 여는 로컬만 끈다. 설정을 빠뜨린 채 배포해도 Secure 가 빠지지 않는다.

## 확인

- 새 테스트 `AdminSessionCookieIntegrationTest`: `RANDOM_PORT` 로 실제 Tomcat 을 띄우고 JDK `HttpClient` 로 로그인 응답 헤더를 본다. MockMvc 는 쿠키 속성과 주소 다시 쓰기를 재현하지 못해서 이렇게 했다.
  - 변경 전 코드: 실패. `Expecting actual: "/admin/memberships;jsessionid=E5135364605CE8304DD94E97E7295BF6" to end with: "/admin/memberships"`.
  - 변경 후: 통과(`Secure`·`HttpOnly`·`SameSite=Lax` 와 세션 id 없는 이동 주소).
- `local` 프로필: 빌드한 jar 를 `--spring.profiles.active=local` 로 띄우고 `curl -D - http://localhost:18080/admin/login` 으로 `Set-Cookie: JSESSIONID=…; Path=/; HttpOnly; SameSite=Lax` 를 확인했다(Secure 없음).
- 서버 테스트 전체 114개 통과(`./mvnw clean test`, 로컬).
- 배포 서버(https://34-47-114-151.sslip.io, master 머지 `d81153b`, pipeline #312615): 같은 `curl -D - /admin/login` 을 배포 직전(23:52)과 직후(23:55)에 보냈다. 이 화면은 `HttpSession` 인자 때문에 로그인 전에도 세션을 만들어서 비밀번호 없이 쿠키를 볼 수 있다.

  | 배포 서버 | 배포 전 | 배포 후 |
  | --- | --- | --- |
  | `Set-Cookie` | `JSESSIONID=…; Path=/; HttpOnly` | `JSESSIONID=…; Path=/; Secure; HttpOnly; SameSite=Lax` |
  | 로그인 폼 `action` | `/admin/login;jsessionid=…` | `/admin/login` |

- 성능 수치: 해당 없음, 측정 안 함.

## 결론과 포기한 것

- 관리자 세션 id 가 주소에 남지 않고, 쿠키는 HTTPS 로만 오간다. 다른 사이트에서 시작한 POST 에는 쿠키가 실리지 않는다(SameSite=Lax). 관리자 폼에 이미 있는 CSRF 토큰 위에 한 겹이 더 생긴다.
- 쿠키를 끄고 주소로만 세션을 잇는 브라우저는 관리자 웹에 로그인할 수 없다. 관리자 웹은 팀이 쓰는 화면이라 이 경우는 버렸다.
- `SameSite=Strict` 는 쓰지 않았다. 메일·메신저의 관리자 링크를 눌러 들어오면 로그인이 풀린 것처럼 보이기 때문이다.
