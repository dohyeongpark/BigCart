# 회원 프로필 사진

- Jira: Jira 이슈 없음(만들지 않음)
- 커밋: 커밋 전

## 배경

회원을 나타내는 정보는 이름과 닉네임뿐이었다. 사용자가 프로필 사진을 올리는 기능을 요청했다. 고객과 쇼퍼가 자기 사진을 올리고, 바꾸고, 지울 수 있어야 하고, 사진은 내 정보와 후기 작성자 자리에 나가야 한다.

## 변경 전 / 변경 후

| 항목 | 변경 전 | 변경 후 |
| --- | --- | --- |
| `users` | 사진 없음 | `profile_image_url VARCHAR(500) NULL`. 없으면 NULL |
| 사진 올리기·바꾸기 | 못 함 | `PUT /api/members/me/profile-image`(multipart `image`) → 200, 내 정보와 같은 응답 |
| 사진 지우기 | 못 함 | `DELETE /api/members/me/profile-image` → 204. 사진이 없어도 204 |
| `GET /api/members/me` | 사진 주소 없음 | `profileImageUrl` 추가(없으면 null) |
| 후기 목록과 상품 상세의 `reviews` | 작성자 이름만 | `authorProfileImageUrl` 추가(없으면 null) |
| 로그인 없이 열리는 업로드 폴더 | `door` | `door`, `profile` |
| 회원 API 수 | 3개 | 5개 |
| 새 오류 코드 | | 없음. 비었거나 JPG·PNG·WebP 가 아니거나 10MB 를 넘으면 400 `INVALID_INPUT` |

쇼퍼 주문, 고객 주문, 소분 방 응답에는 사진을 넣지 않았다.

## 구조

| 문제 | 고른 방식 | 이유 |
| --- | --- | --- |
| 사진이 있는지 어디에 적나 | `users.profile_image_url` 한 컬럼. 값은 `/uploads/profile/{userId}-{uuid}.{확장자}` | 문 앞 배달 사진(`orders.delivery_photo_url`)과 같은 모양이다. 바꿀 때마다 주소가 달라져서 앱이 캐시한 옛 사진이 보이지 않는다 |
| 파일 다루기 | `member/service/ProfileImageStorage` 한 클래스 | 형식 검사, 저장, 삭제가 한곳에 있고 `MemberServiceImpl` 은 순서만 정한다 |
| 받는 형식 | `image/jpeg`, `image/png`, `image/webp` 만 | 로그인 없이 열리는 폴더다. `image/*` 를 다 받으면 스크립트를 담을 수 있는 SVG 도 들어온다 |
| 파일과 DB 가 어긋나지 않게 | 옛 파일은 커밋 뒤에, 새 파일은 롤백되면 지운다 | 커밋 전에 옛 파일을 지우면 롤백 때 DB 가 없는 파일을 가리킨다 |
| 같은 회원이 동시에 올릴 때 | `users` 행을 `FOR UPDATE` 로 잠그고 옛 주소를 읽는다 | 잠그지 않으면 두 요청이 같은 옛 주소를 읽어, 진 쪽이 저장한 파일이 남는다(아래 확인) |
| 후기 작성자 사진 | 이미 `users` 를 조인하는 두 쿼리에 컬럼 하나씩 추가 | 쿼리 수가 늘지 않는다 |

회원권 사진과 문 앞 사진의 저장 코드는 그대로 뒀다. 본문과 설정 14개 파일 수정(99줄 추가, 20줄 삭제), 새 파일 3개(`ProfileImageStorage`, 마이그레이션 SQL, 테스트)다.

## 확인

모두 로컬 Mac, MySQL 8.4 에서 했다.

- 서버 테스트 35개 클래스 264개 통과(`./mvnw test`, Testcontainers, 1분 59초). 새 테스트는 `ProfileImageApiIntegrationTest` 3개다.
- 실제 서버(Tomcat)를 띄우고 curl 로 35가지를 확인했고 모두 맞았다. 이 스크립트는 저장소에 넣지 않았다.
  - 가입하고 받은 토큰으로 올린 JPG 가 로그인 없이 같은 내용으로 열린다. 바꾸면 옛 주소는 404 다.
  - SVG, HTML, GIF, 빈 파일, 파트 없음, 11MB 는 400 이고 쓰던 사진은 그대로다. 토큰이 없으면 401 이다.
  - DB 갱신을 트리거로 실패시키면 500 이고, 폴더에는 옛 파일 하나만 남고 옛 주소가 그대로 열린다.
  - `/uploads/profile/../membership/…` 처럼 바꿔 쓴 주소로 회원권 사진이 열리지 않는다.
- 같은 회원이 사진 30장을 동시에 올린 결과(DB 연결 풀 10개):

| | 성공한 요청 | 폴더에 남은 파일 | DB 가 가리키는 파일 |
| --- | --- | --- | --- |
| `FOR UPDATE` 를 뺀 서버 | 30 | 11 | 그중 1개 |
| `FOR UPDATE` 를 쓴 서버 | 30 | 1 | 그 파일 |

- 운영 변경 스크립트: 이전 스키마와 시드를 넣은 DB 에 `2026-12-22_user_profile_image.sql` 을 실행했다. `SHOW CREATE TABLE users` 가 새 `01_schema.sql` 과 같았고(`AUTO_INCREMENT` 값 제외), 기존 회원 12명은 NULL 로 남았다.
- 배포 서버와 앱 화면: 확인 안 함. 응답 시간: 측정 안 함.

## 배포 순서

1. VM 에서 `server/db-migration/2026-12-22_user_profile_image.sql` 을 실행한다. 새 서버는 로그인할 때도 이 컬럼을 읽으므로, 컬럼이 없으면 로그인부터 실패한다.
2. 새 서버를 배포한다. 사진은 이미 있는 `uploads` 볼륨에 저장된다.

## 앱(A)이 할 일

- `MemberDto` 에 `profileImageUrl: String? = null`, `ReviewDto` 에 `authorProfileImageUrl: String? = null` 을 추가한다.
- Retrofit 에 `PUT api/members/me/profile-image`(multipart 파트 이름 `image`)와 `DELETE api/members/me/profile-image` 를 추가한다.
- 마이 화면에 사진 표시·고르기·지우기를, 후기 목록에 작성자 사진을 넣는다. 값이 null 이면 기본 그림을 보여준다. 주소 앞에는 서버 주소를 붙인다.
- 올리기 전에 사진을 줄여 JPG 로 다시 저장한다. 서버는 받은 파일을 그대로 내려주므로, 원본을 올리면 사진 파일에 적힌 촬영 위치(EXIF)도 공개된다.

앱을 고치기 전에도 지금 앱은 그대로 동작한다. 앱은 모르는 필드를 무시한다.

## 결론과 포기한 것

- 고객과 쇼퍼가 프로필 사진을 올리고, 바꾸고, 지울 수 있다. 회원 한 명의 사진 파일은 하나다.
- 형식은 앱이 보낸 `Content-Type` 으로만 본다. JPG 라고 적고 다른 내용을 보내는 것은 막지 못한다. 저장한 확장자대로 `image/jpeg` 등으로 내려주므로 브라우저가 HTML 로 실행하지는 않을 것으로 본다(추정, 확인 안 함).
- 서버는 사진을 줄이거나 EXIF 를 지우지 않는다. 후기 목록이 원본 크기 사진을 받게 되므로 앱이 줄여서 올려야 한다.
- 커밋과 옛 파일 삭제 사이에 서버가 꺼지면 옛 파일이 남는다. DB 에 없는 파일을 찾아 지우는 작업은 만들지 않았다.
- 부적절한 사진을 관리자가 지우는 기능은 없다.
