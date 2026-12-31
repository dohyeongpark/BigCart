# BigCart 서버 배포 (GCP Compute Engine)

VM 한 대에서 `server/compose.prod.yaml` 로 MySQL, Spring 서버, Caddy(HTTPS)를 함께 띄운다.

```
앱 ──https──▶ Caddy(:443) ──▶ app(:8080) ──▶ mysql(:3306, 외부 비공개)
```

## 1. GCP 콘솔에서 할 일 (처음 한 번)

1. **고정 외부 IP**: VPC 네트워크 → IP 주소 → VM 의 임시 외부 IP 를 "고정 주소로 승격". 이렇게 해야 VM 을 껐다 켜도 주소가 그대로다.
2. **방화벽**: VM 수정 → "HTTP 트래픽 허용", "HTTPS 트래픽 허용"을 체크한다. 3306, 8080 은 열지 않는다.
3. **예산 알림**: 결제 → 예산 및 알림에서 $10 정도로 알림을 건다.

## 2. VM 준비 (SSH 접속 후 처음 한 번)

```bash
# Docker 설치 (Debian/Ubuntu)
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker $USER   # 그다음 SSH 를 끊었다가 다시 접속한다

# 메모리가 4GB 미만이면 스왑 2GB 를 만든다(빌드할 때 메모리가 모자라지 않게)
sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile
sudo mkswap /swapfile && sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab

# 저장소 받기
git clone https://github.com/dohyeongpark/BigCart.git
cd BigCart/server
```

## 3. 비밀 값 설정

```bash
cp .env.example .env
vi .env
```

- `MYSQL_ROOT_PASSWORD`, `MYSQL_PASSWORD`: 로컬과 다른 긴 비밀번호로 바꾼다.
- `DOMAIN`: 고정 IP 가 `34.64.12.34` 이면 `34-64-12-34.sslip.io`. 도메인을 샀다면 A 레코드를 고정 IP 로 걸고 그 도메인을 쓴다.
- `BIGCART_JWT_SECRET`: 로그인 토큰 서명 키. 32바이트 이상 임의 문자열(`openssl rand -base64 48`). 없으면 배포가 멈춘다. 바꾸면 기존 로그인이 모두 풀린다.
- `BIGCART_FCM_CREDENTIALS`(선택): FCM 발송용 Firebase 서비스 계정 키. Firebase 콘솔 → 프로젝트 설정 → 서비스 계정 → 새 비공개 키 생성으로 받은 JSON 을 VM 의 `/srv/bigcart/secrets/firebase.json` 에 두고(`sudo chown -R $USER: /srv/bigcart/secrets && sudo chmod 600 /srv/bigcart/secrets/firebase.json`), 값은 `/app/secrets/firebase.json` 으로 넣는다. 비워 두면 알림함에만 저장하고 FCM 은 보내지 않는다.
- `AI_API_KEY`(선택): A02 후기 요약용 AI API 키(OpenAI 호환 Chat Completions). 비워 두면 요약 카드를 숨긴다. OpenAI 가 아닌 서비스의 키를 쓸 때는 `AI_API_URL` 에 그 서비스의 Chat Completions 주소를, `AI_MODEL` 에 그 서비스의 모델 이름을 함께 넣는다(기본값은 OpenAI 주소와 `gpt-5.4-nano`, 빈 값이어도 기본값을 쓴다). 2026-12-24 에 `GMS_API_KEY`·`GMS_MODEL` 에서 이름을 바꿨다. 예전 이름은 더 읽지 않는다.
- `MAIL_USERNAME`, `MAIL_PASSWORD`: 비밀번호 재설정 인증번호를 보낼 Gmail 주소와 Gmail 앱 비밀번호(2단계 인증을 켠 뒤 Google 계정 → 보안 → 앱 비밀번호에서 발급). 비워 두면 인증번호를 보내지 못해 비밀번호 재설정 요청이 500 오류가 된다. 운영 로그에는 인증번호를 남기지 않는다.
- `BIGCART_ADMIN_EMAIL`, `BIGCART_ADMIN_PASSWORD`: 관리자 웹(`/admin`) 계정. 둘 다 넣으면 서버가 뜰 때 그 이메일의 관리자 계정을 만든다. 관리자 계정은 앱으로 가입할 수 없고 시드에도 없어서, 이 값을 넣지 않으면 관리자 웹에 들어갈 계정이 없다. 비밀번호는 8자 이상(72바이트 이하)이고 어기면 만들지 않고 오류 로그만 남긴다. 이미 있는 계정은 그대로 두므로 나중에 값을 바꿔도 그 계정의 비밀번호는 바뀌지 않는다.
- `.env` 는 VM 에만 둔다. 커밋하지 않는다.

## 4. 실행

```bash
docker compose -f compose.prod.yaml up -d --build
docker compose -f compose.prod.yaml logs -f app   # "Started ServerApplication" 이 보이면 성공
```

DB 를 처음 만들 때는 서버가 뜨면서 Flyway 가 빈 테이블(스키마)을 만든다. 시드 SQL 은 운영에 자동으로 들어가지 않으므로, 서버가 한 번 뜬 뒤 필요한 파일을 이름 순서대로 손으로 실행한다(처음 한 번).

```bash
# 02 설정값·매장·시연 계정, 03 상품, 04 후기, 05 민지의 과거 주문, 06 상품 설명.
# 시연 데이터가 필요 없으면 목록에서 04_seed_review 와 05_seed_order 를 뺀다(02·03·06 은 필요하다).
for f in 02_seed_base 03_seed_product 04_seed_review 05_seed_order 06_seed_product_detail; do
  docker compose -f compose.prod.yaml exec -T mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < db-seed/$f.sql
done
```

`02` 와 `04` 에는 시연 계정(민지, 쇼퍼 2명, 후기 작성자 8명)이 들어 있고 그 비밀번호 해시는 저장소에 공개돼 있다. 시연 계정으로 로그인할 일이 없는 서버라면 넣은 뒤 아래 SQL 로 로그인을 막는다. 해시 자리에 BCrypt 가 아닌 값을 넣으면 어떤 비밀번호로도 로그인되지 않는다(`db-demo/reviews.sql` 의 가상 작성자와 같은 방식). 주문·후기 기록은 그대로 남는다.

```sql
UPDATE users SET password_hash = '!no-login', token_version = token_version + 1
 WHERE email IN ('minji@bigcart.test', 'shopper1@bigcart.test', 'shopper2@bigcart.test')
    OR email LIKE 'reviewer0_@bigcart.test';
```

관리자 계정은 시드에 없고 3장의 `BIGCART_ADMIN_EMAIL`·`BIGCART_ADMIN_PASSWORD` 로 만든다.

확인:
- `https://<DOMAIN>/api/catalog` 에서 JSON 이 나온다(시드를 넣은 뒤).
- `https://<DOMAIN>/swagger-ui.html` 과 `https://<DOMAIN>/v3/api-docs` 는 404 다. Swagger 는 운영에서 꺼 둔다(`compose.prod.yaml` 의 `SPRINGDOC_API_DOCS_ENABLED`·`SPRINGDOC_SWAGGER_UI_ENABLED` 가 `false`). API 문서는 `local` 프로필로 띄운 로컬 서버에서 본다.
- 앱의 서버 주소(BASE_URL)를 `https://<DOMAIN>/` 로 바꾸는 건 A 에게 알려 준다.

## 5. 새 코드 배포 (손으로)

스키마 변경은 더 이상 `db-migration/` SQL 을 손으로 실행하지 않는다. `server/src/main/resources/db/migration/` 에 다음 버전 파일을 넣고 배포하면, 서버가 뜰 때 Flyway 가 적용한다.

### Flyway 를 처음 배포할 때 (2026-12-31, 한 번)

운영 DB 에는 이미 테이블이 있고 `flyway_schema_history` 는 없다. 이번 배포에서 운영자가 미리 실행할 SQL 은 없다. 아래만 확인한다.

1. **배포하기 전에** 운영 DB 가 2026-12-30 까지의 수동 마이그레이션을 모두 반영했는지 본다. 특히 `notification.idx_notification_created`, `review_summary_state`, `review_report`, `users.withdrawn_at`, `users.token_version` 이 있어야 한다. Flyway 는 기존 테이블을 V1 과 비교하지 않고 버전 1 로 기준만 잡으므로, 빠진 변경이 있으면 이후에도 자동으로 채워지지 않는다.
2. master 에 올려 배포한다. 서버가 뜨면 Flyway 가 `flyway_schema_history` 를 만들고 `BASELINE` 행(버전 1)만 넣는다. **V1 의 CREATE TABLE 은 실행하지 않는다.** 기존 테이블·인덱스·데이터는 바꾸지 않는다.
3. 서버 로그에 Flyway baseline 이 남았는지, `/api/catalog` 가 응답하는지 본다. 이력은 아래로 확인한다.
   ```bash
   docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \
     sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart -e "SELECT installed_rank, version, description, type, success FROM flyway_schema_history"'
   ```
4. 빈 볼륨으로 처음 만드는 운영 DB 는 이력 테이블도 테이블도 없으므로 V1 이 실행되어 스키마가 생긴다. 그다음 4장처럼 시드를 손으로 넣는다.

이후 스키마를 바꿀 때:

1. `V2__설명.sql` 처럼 **새 파일**을 추가한다. 이미 적용된 파일은 고치지 않는다.
2. 서버를 배포한다. 새 버전만 적용된다.
3. 예전처럼 배포 전·후에 SQL 을 손으로 실행하지 않는다. 컬럼을 지우는 변경은 새 서버가 그 컬럼을 쓰지 않게 된 뒤에 마이그레이션으로 넣는다.

```bash
cd ~/BigCart && git fetch origin && git checkout --detach origin/master
bash server/deploy.sh
```

`server/deploy.sh` 는 `/srv/bigcart/.env`(6장 2번에서 옮긴 파일)를 읽어 다시 띄우고, `/api/catalog` 가 응답할 때까지 최대 90초 기다린다. `server/.env` 를 그대로 쓰려면 `BIGCART_ENV_FILE=.env bash server/deploy.sh`.
자동 배포가 커밋을 직접 꺼내 두므로(브랜치가 아닌 상태) `git pull` 대신 위 명령을 쓴다.

## 6. 자동 배포 (GitHub Actions)

master 에 `server/` 변경이 push 되면 `.github/workflows/server.yml` 의 `test-server` 작업이 먼저 돌고, 통과해야 `deploy-server` 작업이 돈다. PR 에서 `server/` 나 워크플로 파일이 바뀌어도 `test-server` 가 돈다(배포는 안 함).

- 테스트는 GitHub 의 러너(ubuntu)에서 `./mvnw test` 로 돈다. Testcontainers 가 러너의 Docker 로 테스트용 MySQL 을 띄운다. VM 에서 돌지 않으므로 운영 서버 메모리를 쓰지 않는다.
- 배포는 GitHub 의 러너가 VM 에 SSH 로 들어가, 테스트를 통과한 커밋을 `~/BigCart` 에 받고 `server/deploy.sh` 를 실행한다.
- 공개 저장소라서 VM 에 러너(self-hosted runner)를 설치하지 않는다. 설치하면 밖에서 보낸 PR 이 운영 서버에서 코드를 실행할 수 있다.
- 저장소 변수 `DEPLOY_ENABLED` 가 `true` 가 아니면 테스트만 돌고 배포는 건너뛴다.

준비(처음 한 번):

1. **VM 에 저장소 받기**: 2장대로 `~/BigCart` 에 받는다. 배포 작업이 이 폴더를 쓴다.
2. **운영 .env 옮기기 (VM)**: 배포는 저장소의 `.env` 가 아니라 이 파일을 쓴다.
   ```bash
   sudo mkdir -p /srv/bigcart
   sudo cp ~/BigCart/server/.env /srv/bigcart/.env
   sudo chown -R $USER: /srv/bigcart && sudo chmod 600 /srv/bigcart/.env
   ```
   이후 비밀 값이나 DOMAIN 을 바꿀 때는 `/srv/bigcart/.env` 를 고치고 워크플로를 다시 돌린다.
3. **배포용 SSH 키 만들기 (내 PC)**: 배포에만 쓰는 키를 새로 만든다. 평소 쓰는 키를 넣지 않는다.
   ```bash
   ssh-keygen -t ed25519 -N "" -C bigcart-deploy -f bigcart_deploy
   ```
   `bigcart_deploy.pub`(공개 키) 한 줄을 VM 의 `~/.ssh/authorized_keys` 끝에 붙인다. GCP 메타데이터로 SSH 키를 관리하는 VM 이면 콘솔의 VM 수정 → SSH 키에 넣는다.
4. **VM 호스트 키 확인 (내 PC)**: 아래 출력 한 줄을 그대로 복사해 둔다. 러너가 엉뚱한 서버에 접속하지 않게 막는 값이다.
   ```bash
   ssh-keyscan -t ed25519 VM주소
   ```
5. **GitHub 에 값 넣기**: 저장소 → Settings → Secrets and variables → Actions
   - Secrets: `DEPLOY_HOST`(VM 고정 IP 또는 도메인), `DEPLOY_USER`(VM 계정 이름), `DEPLOY_SSH_KEY`(`bigcart_deploy` 파일 내용 전체), `DEPLOY_KNOWN_HOSTS`(4번 출력)
   - Variables: `DEPLOY_ENABLED` = `true`
   값을 넣은 뒤 PC 의 `bigcart_deploy` 파일은 지운다.
6. **방화벽**: GitHub 의 러너가 VM 의 22번 포트에 닿아야 한다(GCP 기본 규칙 `default-allow-ssh` 가 있으면 된다).
7. **확인**: 저장소 → Actions → server → **Run workflow**(master) 로 한 번 수동 실행해 본다.

compose 프로젝트 이름이 `bigcart-prod` 로 고정돼 있어서, 손으로 띄운 것과 자동 배포가 띄운 것이 같은 볼륨(DB, 인증서)을 쓴다.

아래 2026-12-28 ~ 12-30 기록에 나온 `db-migration/` 파일은 지금 `server/db-archive/migrations/` 에 있다. 이미 운영에 반영된 지난 절차다.

인증 보강을 배포할 때(2026-12-28, 한 번). 순서를 지킨다:

1. `/srv/bigcart/.env` 에 `BIGCART_ADMIN_EMAIL`·`BIGCART_ADMIN_PASSWORD` 를 넣는다(3장). `MAIL_USERNAME`·`MAIL_PASSWORD` 가 비어 있으면 이제 비밀번호 재설정이 500 오류가 되니 같이 확인한다.
2. **배포하기 전에** `db-migration/2026-12-28_user_token_version.sql` 을 실행한다(아래 "주의"의 명령). 이 컬럼이 없으면 새 서버에서 로그인과 로그인이 필요한 API 가 모두 실패한다. 한 번만 실행한다.
   - 이 SQL 파일은 배포 전에는 VM 에 없다. 이 파일 하나만 먼저 커밋해 master 에 올리거나(자동 배포가 돌지만 서버 코드는 그대로다) `scp` 로 VM 에 복사해서 실행한다. 지금 도는 서버는 컬럼이 하나 늘어도 그대로 동작한다.
   - 주문 보강(2026-12-28)도 함께 배포하면 `db-migration/2026-12-28_order_client_key.sql` 도 **배포하기 전에** 같은 방법으로 실행한다. `orders.client_order_key` 컬럼이 없으면 새 서버에서 주문 저장이 실패한다. 지금 도는 서버는 이 컬럼이 늘어도 그대로 동작한다.
3. `server/` 변경을 master 에 올려 배포한다. 전에 발급한 로그인 토큰은 그대로 쓸 수 있다(토큰 버전 0).
4. 서버 로그에서 `관리자 계정을 만들었어요` 를 확인하고 새 관리자 계정으로 `/admin` 에 로그인해 본다.
5. 처음 DB 를 만들 때 시드로 들어간 관리자 계정(`admin@bigcart.test`)은 비밀번호 해시가 저장소 기록에 남아 있다. 새 계정으로 로그인되는 것을 확인한 뒤 그 계정의 관리자 권한을 빼고 비밀번호도 못 쓰게 바꾼다. 심사 기록(`shopper_membership.reviewed_by`)이 이 행을 가리키므로 지우지는 않는다.
   ```sql
   UPDATE users SET role = 'CUSTOMER', password_hash = '!no-login', token_version = token_version + 1 WHERE email = 'admin@bigcart.test';
   ```
   시연 계정(민지, 쇼퍼, 후기 작성자)의 해시도 같은 값으로 공개돼 있다. 시연을 더 하지 않는다면 4장의 SQL 로 같이 막는다.

2026-12-29 의 세 묶음(요청 크기·배송지·관리자, 회원권 갱신·승인 취소, 회원 탈퇴·내 정보 수정)을 한 번에 배포할 때. 순서를 지킨다. 묶음마다의 설명은 바로 아래에 있다:

1. **배포하기 전에** SQL 두 개를 실행한다(아래 "주의"의 명령). 둘 다 컬럼만 더해서 지금 도는 서버는 그대로 돈다. 둘 사이의 순서는 상관없고, 각각 한 번만 실행한다.
   - `db-migration/2026-12-29_membership_renewal_revoke.sql` (`shopper_membership` 에 컬럼 5개)
   - `db-migration/2026-12-29_users_withdrawn_at.sql` (`users.withdrawn_at`)
   - 이 SQL 파일들은 배포 전에는 VM 에 없다. 위 "인증 보강" 2번처럼 SQL 파일만 먼저 올리거나 `scp` 로 복사해서 실행한다.
2. `server/` 변경을 master 에 올려 배포한다.
3. Caddy 를 다시 띄운다: `docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env restart caddy`
4. **새 서버가 뜬 것을 확인한 뒤에** `db-migration/2026-12-29_user_address_drop_recipient.sql` 을 실행한다. 이것만 배포 뒤다(배포 전에 실행하면 지금 도는 서버의 배송지 API 가 500 이 된다).
5. 고객·쇼퍼 앱을 새로 빌드해 설치한다.

요청 크기·배송지·관리자 보강을 배포할 때(2026-12-29, 한 번). 순서를 지킨다:

1. `server/` 변경을 master 에 올려 배포한다. 배포 전에 실행할 SQL 은 없다.
2. `Caddyfile` 이 바뀌었다(요청 본문 20MB 상한, 클라이언트가 보낸 `Forwarded` 헤더 지우기). `deploy.sh` 의 `up -d` 는 설정 파일 내용만 바뀐 Caddy 컨테이너를 다시 만들지 않으므로 손으로 다시 띄운다(1~2초 끊긴다). 컨테이너 안에서 `caddy reload` 만 하면 파일 하나를 연결한 볼륨이 옛 파일을 가리키고 있을 수 있다.
   ```bash
   docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env restart caddy
   ```
   확인: 21MB 본문을 보내면 Caddy 가 413 으로 답한다. TODO: 운영에서 실제로 이 순서로 확인하지는 않았다(로컬 컨테이너에서 같은 `Caddyfile` 로만 확인).
3. **새 서버가 뜬 것을 확인한 뒤에** `db-migration/2026-12-29_user_address_drop_recipient.sql` 을 실행한다(아래 "주의"의 명령). 옛 서버의 배송지 SQL 은 이 컬럼을 읽고 쓰므로, 배포 전에 실행하면 배송지 조회·추가가 500 이 된다. 새 서버는 컬럼이 남아 있어도 그대로 돈다. 옛 서버로 되돌릴 일이 없다고 판단한 뒤에 실행해도 된다.
4. 관리자 웹: 배포하면서 서버가 다시 뜨면 열려 있던 관리자 세션은 끊긴다(다시 로그인). 관리자 계정으로는 이제 앱 로그인과 앱의 비밀번호 재설정을 쓸 수 없다. 관리자 비밀번호를 바꾸려면 DB 에서 직접 바꾼다.

회원권 갱신·승인 취소를 배포할 때(2026-12-29, 한 번):

1. **배포하기 전에** `db-migration/2026-12-29_membership_renewal_revoke.sql` 을 실행한다(아래 "주의"의 명령). `shopper_membership` 에 컬럼 5개를 더한다. 이 컬럼이 없으면 새 서버에서 쇼퍼 로그인, 회원권 조회·제출, 새 주문 목록·수락, 새 주문 푸시가 실패한다. 지금 도는 서버는 컬럼이 늘어도 그대로 동작한다. 한 번만 실행한다.
2. `server/` 변경을 master 에 올려 배포한다. 기존 승인 행은 `valid_until` 이 비어 있어도 지금처럼 승인일 + 1년으로 계산하므로 값을 채우지 않아도 된다.
3. 쇼퍼 앱을 새로 빌드해 설치한다. 옛 앱은 승인 취소의 효력이 생긴 상태(`REVOKED`)를 몰라 "인증 상태를 확인할 수 없어요"만 보여 주고 다시 제출하는 버튼이 없다.

회원 탈퇴·내 정보 수정을 배포할 때(2026-12-29, 한 번). 순서를 지킨다:

1. **배포하기 전에** `db-migration/2026-12-29_users_withdrawn_at.sql` 을 실행한다(아래 "주의"의 명령). `users` 에 `withdrawn_at` 컬럼을 더한다. 이 컬럼이 없으면 새 서버에서 로그인과 로그인이 필요한 API 가 모두 실패한다. 지금 도는 서버는 컬럼이 늘어도 그대로 동작한다. 한 번만 실행한다.
2. `server/` 변경을 master 에 올려 배포한다. 전에 발급한 로그인 토큰과 이미 올라와 있는 프로필 사진(옛 파일 이름)은 그대로 쓸 수 있다.
3. 고객·쇼퍼 앱을 새로 빌드해 설치한다. 옛 앱에는 내 정보 수정과 회원 탈퇴 화면이 없다. 그 밖의 동작은 옛 앱에서도 그대로다.

2026-12-30 의 네 묶음(후기 본문·기한·요약 호출 상한, 후기 신고, 장바구니·찜, 알림)을 한 번에 배포할 때. 순서를 지킨다. 묶음마다의 설명은 바로 아래에 있다:

1. **배포하기 전에** SQL 세 개를 실행한다(아래 "주의"의 명령). 셋 다 표·인덱스를 더하거나 허용 값을 넓히기만 해서 지금 도는 서버는 그대로 돈다. 셋 사이의 순서는 상관없고, 각각 한 번만 실행한다(다시 실행하면 이미 있다는 오류로 끝난다).
   - `db-migration/2026-12-30_review_summary_state.sql` (표 `review_summary_state`, `review_summary_daily_call`)
   - `db-migration/2026-12-30_review_report.sql` (표 `review_report`, `review_removal` 과 `notification.type` 허용 값에 `REVIEW_REMOVED`)
   - `db-migration/2026-12-30_notification_created_index.sql` (`notification` 의 `created_at` 인덱스)
   - 이 SQL 파일들은 배포 전에는 VM 에 없다. 위 "인증 보강" 2번처럼 SQL 파일만 먼저 올리거나 `scp` 로 복사해서 실행한다.
2. `server/` 변경을 master 에 올려 배포한다. 새로 넣을 환경 변수는 없다(새 설정값은 모두 `application.properties` 의 기본값으로 돈다). `compose.prod.yaml` 의 `app` 에 `stop_grace_period: 30s` 가 들어가서, 다음 배포부터 앱 컨테이너가 멈출 때 대기 중인 푸시를 보내느라 15초쯤 더 걸릴 수 있다.
3. 배포한 뒤에 실행할 SQL 은 없다. 관리자 웹에 "신고된 후기" 메뉴가 보이는지 확인한다.
4. **서버가 뜬 뒤에** 고객·쇼퍼 앱을 새로 빌드해 설치한다. 앱을 먼저 내보내지 않는다: 새 앱은 주문한 뒤 장바구니에서 빼 달라는 요청을 보내지 않으므로, 옛 서버에 붙으면 주문한 상품이 장바구니에 다시 나타난다. 옛 앱은 새 서버에서 그대로 돈다.
5. 배포 뒤 처음 맞는 새벽 4시 45분에 90일이 넘은 알림이 지워진다.

후기 보강(본문 검사·쓰기와 고치기 기한·요약 호출 상한)을 배포할 때(2026-12-30, 한 번). 순서를 지킨다:

1. **배포하기 전에** `db-migration/2026-12-30_review_summary_state.sql` 을 실행한다(아래 "주의"의 명령). 표 두 개(`review_summary_state`, `review_summary_daily_call`)를 새로 만든다. 이 표가 없으면 새 서버에서 후기 고치기·지우기가 500 이 되고 요약을 새로 만들지 못한다(상품 상세는 저장된 요약으로 답하고 경고 로그를 남긴다). 지금 도는 서버는 이 표를 쓰지 않으므로 그대로 동작한다. 한 번만 실행한다.
   - 이 SQL 파일은 배포 전에는 VM 에 없다. 위 "인증 보강" 2번처럼 SQL 파일만 먼저 올리거나 `scp` 로 복사해서 실행한다.
2. `server/` 변경을 master 에 올려 배포한다. 배포한 뒤에 실행할 SQL 은 없다.
   - 새 설정값은 기본값으로 돈다(서버 구조 문서 2장): 하루 AI 호출 1,000번, 5번 연달아 실패하면 30분 멈춤, 같은 상품은 10분에 한 번, 후기 쓰기 30일·고치기 90일. 바꾸려면 `application.properties` 를 고쳐 다시 배포한다.
   - 배포한 순간부터 배달을 완료한 지 30일이 넘은 품목에는 후기를 새로 쓸 수 없고, 90일이 넘은 후기는 고칠 수 없다(지우기는 된다).
   - 후기를 지워서 저장된 요약보다 후기 수가 적어진 상품은 다음에 상품 상세를 열 때 요약을 다시 만든다. 후기가 5개 아래로 내려간 상품은 요약 카드가 사라진다.
3. 고객 앱을 새로 빌드해 설치한다. 옛 앱도 그대로 돈다: 기한이 지난 품목에도 "상품평 쓰기" 버튼이 보이지만 누르면 서버가 거절하고 "잠시 후 다시 시도해 주세요."가 나온다(옛 앱이 모르는 오류 코드다). 탭이나 보이지 않는 글자가 섞인 본문은 옛 앱에서 "입력한 값을 다시 확인해 주세요."로 거절된다(새 앱은 입력할 때 걸러 낸다).

후기 신고를 배포할 때(2026-12-30, 한 번):

1. **배포하기 전에** `db-migration/2026-12-30_review_report.sql` 을 실행한다(아래 "주의"의 명령). 표 두 개(`review_report`, `review_removal`)를 만들고 `ck_notification_type` 에 `REVIEW_REMOVED` 를 더한다. 실행하지 않고 배포하면 후기 신고(표 없음)와 관리자의 후기 삭제(알림 종류가 제약에 걸려 전체가 되돌려진다)가 실패한다. 지금 도는 서버는 그대로 돈다. 한 번만 실행한다.
2. `server/` 변경을 master 에 올려 배포한다. 하루 신고 수 상한은 기본값 10건이다(`bigcart.review.report-daily-limit`).
3. 고객·쇼퍼 앱을 새로 빌드해 설치한다. 옛 앱에는 신고 메뉴가 없다. 관리자가 후기를 지우면 작성자에게 가는 알림("작성하신 후기가 삭제됐어요")은 옛 앱에서도 뜬다.

장바구니·찜 보강을 배포할 때(2026-12-30, 한 번). DB 작업은 없다:

1. `server/` 변경을 master 에 올려 배포한다. 배포한 순간부터 일반 주문이 저장되면 서버 장바구니에서 주문한 상품이 빠지고, 찜 목록에서 푸드코트 상품이 빠진다.
2. **서버가 뜬 뒤에** 고객 앱을 새로 빌드해 설치한다. 새 앱은 주문 뒤에 장바구니 빼기 요청을 보내지 않아서 옛 서버에 붙으면 주문한 상품이 다음 동기화 때 장바구니에 다시 나타난다. 옛 앱 + 새 서버는 문제없다(옛 앱이 보내는 빼기 요청은 이미 없는 행이라 204 다). 한도 초과(`ORDER_ITEM_LIMIT_EXCEEDED`·`ORDER_AMOUNT_LIMIT_EXCEEDED`·`CART_FULL`)는 옛 앱에서 "입력한 값을 다시 확인해 주세요."로 보인다.

알림 보강을 배포할 때(2026-12-30, 한 번):

1. **배포하기 전에** `db-migration/2026-12-30_notification_created_index.sql` 을 실행한다(아래 "주의"의 명령). `notification` 에 `created_at` 인덱스를 더한다. 없어도 새 서버는 돌지만 새벽 4시 45분의 오래된 알림 삭제가 표 전체를 읽는다. 지금 도는 서버는 인덱스가 늘어도 그대로 동작한다. 한 번만 실행한다(다시 실행하면 같은 이름의 인덱스가 있다는 오류로 끝난다).
2. `compose.prod.yaml` 의 `app` 에 `stop_grace_period: 30s` 가 들어갔다. 서버가 내려갈 때 대기 중인 푸시를 15초까지 보내고 끝내므로(`bigcart.fcm.shutdown-wait`), 배포할 때 앱 컨테이너가 멈추는 데 그만큼 더 걸릴 수 있다. 새로 넣을 환경 변수는 없다(FCM 타임아웃·대기열·알림 보관 기간은 `application.properties` 의 기본값을 쓴다).
3. 배포 뒤 처음 맞는 새벽 4시 45분에 90일이 넘은 알림이 지워진다. 지운 것이 있으면 로그에 "보관 기간이 지난 알림 N건을 지웠습니다"가 남는다.

GitLab 에서 옮겨 올 때(2026-12-24, 한 번):

- `/srv/bigcart/.env` 의 `GMS_API_KEY` 를 `AI_API_KEY` 로 바꾼다(3장). `/srv/bigcart` 의 소유자도 2번처럼 내 계정으로 바꾼다.
- VM 의 GitLab 러너를 멈춘다: `sudo gitlab-runner stop && sudo systemctl disable gitlab-runner`. 켜 둔 채 GitLab 에도 push 하면 두 곳에서 배포한다.
- 받은 폴더가 바뀌므로 첫 GitHub 배포 때 MySQL·Caddy 컨테이너가 한 번 다시 만들어질 수 있다(잠깐 끊긴다. 데이터는 볼륨에 남는다).
- GitHub 배포가 한 번 성공하면 `.gitlab-ci.yml` 과 `server/ci-test.sh` 를 지운다. TODO: 아직 남아 있다.

## 7. 백업과 복구

`server/backup.sh` 가 운영 DB 와 업로드 파일을 떠서 Cloud Storage 버킷에 올린다. cron 이 매일 한국 시간 03:30 에 돌린다(04:00 카탈로그, 04:30 회원권 사진, 04:45 알림 정리보다 앞이다). 서비스는 멈추지 않는다.

| 무엇 | 파일 | 어디에 | 얼마나 |
|---|---|---|---|
| DB `bigcart` 전체 | `bigcart-db-<UTC 시각>.sql.gz` (mysqldump) | 버킷의 `db/`, VM 의 `/srv/bigcart/backup` | 버킷은 수명 주기 규칙이 30일 뒤 지운다. VM 은 3일 |
| 업로드 파일(회원권·프로필·문 앞 사진) | `bigcart-uploads-<UTC 시각>.tar.gz` | 버킷의 `uploads/`, VM 의 `/srv/bigcart/backup` | 위와 같다 |
| VM 디스크 전체 | 디스크 스냅샷 | GCP 콘솔의 스냅샷 일정(스크립트와 따로 건다) | 콘솔에서 정한 대로 |
| `/srv/bigcart/.env`, `/srv/bigcart/secrets` | **백업에 넣지 않는다** | 따로 안전한 곳에 보관한다 | — |

버킷 이름·프로젝트 이름·서비스 계정 주소는 이 문서와 저장소에 적지 않는다(공개 저장소다). 아래의 `<버킷-이름>` 자리에 실제 이름을 넣는다.

### 버킷 준비 (GCP 콘솔, 처음 한 번)

1. 버킷을 만든다. **공개 액세스 방지**를 켠다(백업에는 회원 개인정보가 들어 있다).
2. **수명 주기** 규칙: 만든 지 30일이 지난 객체를 삭제한다. 스크립트는 버킷의 파일을 지우지 않으므로 이 규칙이 없으면 끝없이 쌓인다.
3. VM 의 서비스 계정에 **이 버킷에만** "Storage 객체 생성자"(`roles/storage.objectCreator`) 역할을 준다. 올리기만 되고 목록 보기·읽기·지우기는 안 된다. 그래서 VM 이 뚫려도 지난 백업을 읽거나 지울 수 없고, 스크립트도 파일 이름에 시각을 넣어 덮어쓰지 않는다.
4. 올리기가 403 으로 거절되면 VM 의 **액세스 범위**(VM 수정 → Cloud API 액세스 범위)가 스토리지 쓰기를 허용하는지 본다. 기본값은 읽기 전용이다.
5. 보관 정책(정한 기간 동안 지우거나 덮어쓸 수 없게 잠그는 설정)을 걸 때는 수명 주기의 30일보다 길게 잡지 않는다. `TODO:` 보관 기간은 아직 정하지 않았다. 탈퇴한 회원의 정보를 얼마나 둘지와 함께 정한다(이슈 #10).

### VM 에서 할 일 (한 줄)

배포에 쓰는 계정(docker 를 쓸 수 있는 계정)으로 SSH 에 들어가서:

```bash
cd ~/BigCart && bash server/backup.sh install gs://<버킷-이름>
```

이 한 줄이 하는 일:

1. 버킷 주소 모양(`gs://이름`)을 확인하고, `docker`·`gcloud`·`crontab` 이 있는지 본다.
2. 지금 사용자의 crontab 에 백업 줄을 넣는다. 줄 끝에 `# bigcart-backup (server/backup.sh install)` 표시가 붙어 있어서, 다시 돌리면 그 줄만 바꿔 넣고(한 줄만 남는다) 다른 줄은 건드리지 않는다.
3. 시각은 **서버의 시간대에 맞춰 계산한다**. VM 시계가 UTC 면 `30 18 * * *`, 한국 시간이면 `30 3 * * *` 가 들어간다. 등록한 줄을 그대로 출력하므로 `date` 로 서버 시각을 보고 맞는지 확인한다. 나중에 VM 의 시간대를 바꾸면 같은 명령을 다시 돌린다.
4. 로그는 `/srv/bigcart/backup.log` 에 쌓인다(주인만 읽는다).
5. 바로 백업을 한 번 돌려 결과를 보여 준다. 여기서 실패해도 등록한 줄은 남는다. 고친 뒤 같은 명령을 다시 돌린다.

`/srv/bigcart` 가 root 의 것이라 사본 폴더(`/srv/bigcart/backup`)나 로그를 만들 수 없으면, crontab 을 건드리기 전에 멈추고 한 번만 돌릴 `sudo` 명령을 알려 준다. 그 명령을 돌린 뒤 같은 줄을 다시 돌린다.

끝에 이런 줄이 나오면 된 것이다. 콘솔에서 버킷의 `db/` 와 `uploads/` 에 파일이 생겼는지 한 번 본다(VM 의 계정으로는 목록을 볼 수 없다).

```
2026-12-31 18:30:07 백업 완료: DB bigcart-db-20261231T183001Z.sql.gz (196K), 업로드 bigcart-uploads-20261231T183001Z.tar.gz (308K, 파일 3개) → 버킷의 db/ 와 uploads/
```

그 밖의 쓰임:

```bash
crontab -l                                                          # 등록된 줄 보기
tail -n 20 /srv/bigcart/backup.log                                  # 지난 결과 보기. 실패는 "백업 실패:" 로 시작한다
BIGCART_BACKUP_BUCKET=gs://<버킷-이름> bash server/backup.sh         # 지금 한 번만 백업
bash server/backup.sh                                               # 버킷 없이 VM 의 폴더에만 남기기
bash server/backup.sh uninstall                                     # crontab 에서 백업 줄만 지우기(파일과 로그는 그대로)
```

- 스크립트는 덤프가 끝까지 쓰였는지(`gzip -t`, 끝 줄 `-- Dump completed`) 확인한 파일만 올린다. DB 가 꺼져 있거나 중간에 끊기면 올리지 않고 0 이 아닌 값으로 끝난다.
- VM 의 사본은 백업이 성공했을 때만 3일 지난 것을 지운다. 백업이 며칠 실패해도 마지막으로 성공한 사본은 남는다.
- 설정을 바꾸려면 `install` 할 때 환경 변수를 함께 준다: `BIGCART_BACKUP_DIR`(사본 폴더), `BIGCART_BACKUP_KEEP_DAYS`(VM 에 두는 날 수), `BIGCART_BACKUP_LOG`(로그 파일). 등록하는 줄에 같이 들어간다.
- `TODO:` 백업이 실패해도 알려 주는 것이 없다. 가끔 로그의 마지막 줄과 버킷의 최신 파일 날짜를 본다.

### 복구 1: 덤프가 쓸 만한지 로컬에서 확인

백업은 복구를 해 봐야 믿을 수 있다. 가끔 최신 덤프를 내려받아 로컬 MySQL 의 **다른 이름 DB** 에 넣어 본다. 내려받기는 버킷을 읽을 수 있는 계정(내 계정)으로 한다.

```bash
gcloud storage cp gs://<버킷-이름>/db/bigcart-db-<시각>.sql.gz .
gzip -t bigcart-db-<시각>.sql.gz && gzip -dc bigcart-db-<시각>.sql.gz | tail -n 1      # "-- Dump completed on …" 이 나와야 한다

# 로컬 MySQL(server/compose.yaml 의 bigcart-mysql)에 bigcart_restore 라는 DB 를 만들어 넣는다. 로컬의 bigcart 는 건드리지 않는다.
docker exec -i bigcart-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -e "CREATE DATABASE bigcart_restore"'
gzip -dc bigcart-db-<시각>.sql.gz | docker exec -i bigcart-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot bigcart_restore'

# 테이블 수와 몇몇 테이블의 행 수를 본다.
docker exec -i bigcart-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -e "
  SELECT COUNT(*) AS tables FROM information_schema.tables WHERE table_schema = \"bigcart_restore\";
  SELECT (SELECT COUNT(*) FROM bigcart_restore.users) AS users, (SELECT COUNT(*) FROM bigcart_restore.orders) AS orders,
         (SELECT MAX(created_at) FROM bigcart_restore.orders) AS last_order"'

# 확인이 끝나면 지운다. 덤프에는 운영 회원의 개인정보가 들어 있다.
docker exec -i bigcart-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -e "DROP DATABASE bigcart_restore"'
rm bigcart-db-<시각>.sql.gz
```

덤프에는 `CREATE DATABASE` 나 `USE` 가 없어서 넣을 DB 이름을 마음대로 정할 수 있다. 업로드 묶음은 `tar -tzf bigcart-uploads-<시각>.tar.gz | head` 로 목록을 본다.

### 복구 2: 운영에 되돌리기

**이 순서는 운영에서 실행해 보지 않았다.** 이 Mac 에서 `compose.prod.yaml` 을 임시 프로젝트 이름으로 띄워 같은 명령으로 확인했다(데이터를 망가뜨린 뒤 되돌려 테이블 23개의 행이 백업 시점과 같고, 서버가 다시 떠서 응답하는 것까지). 되돌리면 덤프를 뜬 뒤에 들어온 주문·가입·후기는 사라진다.

덤프와 묶음을 VM 에 올려 두고(VM 의 계정은 버킷을 읽을 수 없으므로 내 PC 에서 내려받아 `scp` 로 올리거나, 3일 안이면 `/srv/bigcart/backup` 의 사본을 쓴다):

```bash
cd ~/BigCart/server
compose="docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env"

# 0. 지금 상태를 먼저 떠 둔다(되돌리기를 되돌릴 수 있게).
bash backup.sh

# 1. 서버를 멈춘다. MySQL 과 Caddy 는 그대로 둔다(앱에는 502 가 나간다).
$compose stop app

# 2. DB 를 비우고 덤프를 넣는다. bigcart 계정의 권한은 DB 이름에 걸려 있어 그대로 남는다.
$compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -e "DROP DATABASE bigcart; CREATE DATABASE bigcart CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci"'
gzip -dc bigcart-db-<시각>.sql.gz | $compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot bigcart'

# 3. 업로드 파일을 볼륨에 푼다. 묶음 안의 uploads 폴더가 컨테이너의 /app/uploads 로 들어간다.
gzip -dc bigcart-uploads-<시각>.tar.gz | $compose cp - app:/app

# 4. 서버를 다시 띄우고 확인한다.
$compose start app
$compose exec -T caddy wget -qO- http://app:8080/api/catalog > /dev/null && echo "응답함"
```

- 덤프에는 뜬 시점의 스키마와 `flyway_schema_history` 가 들어 있다. 되돌린 뒤 서버를 띄우면 Flyway 가 덤프 이후의 마이그레이션만 적용한다.
- 업로드 묶음을 풀면 같은 이름의 파일은 덮어쓰고, 묶음에 없는 파일(백업 뒤에 올라온 사진)은 지워지지 않고 남는다.
- DB 만 되돌리고 싶으면 3번을 건너뛴다. 사진 주소는 DB 에 들어 있으므로 둘의 시각이 다르면 사진이 없는 주소가 생길 수 있다.

### 알아 둘 것

- **`.env` 와 `/srv/bigcart/secrets` 는 백업에 없다.** VM 을 잃으면 DB 비밀번호, JWT 서명 키, FCM 키를 다시 만들어야 한다. JWT 키가 바뀌면 로그인이 모두 풀린다. 따로 안전한 곳에 보관한다.
- **탈퇴한 회원의 정보가 백업에는 남는다.** 탈퇴하면 운영 DB 에서는 이메일·이름·전화번호·배송지·사진을 바로 지우지만, 그 전에 뜬 덤프와 업로드 묶음에는 버킷의 보관 기간(지금 30일)과 디스크 스냅샷의 보관 기간만큼 남는다. 그 덤프로 되돌리면 탈퇴한 회원의 정보가 되살아나므로, 되돌린 뒤에는 그 사이에 탈퇴한 회원을 다시 탈퇴 처리해야 한다(`TODO:` 방법은 정하지 않았다). 이 기간을 얼마로 할지는 이슈 #10 과 함께 정한다.
- **백업 파일은 운영 DB 와 같은 무게로 다룬다.** 이름·전화번호·주소·주문 내역과 회원권 사진이 들어 있다. 내려받은 파일은 확인이 끝나면 지운다.
- 루트 디스크가 10GB 라서(주의 절) VM 의 사본은 3일만 둔다. 덤프와 묶음이 커지면 `BIGCART_BACKUP_KEEP_DAYS` 를 줄인다.
- `server/backup.sh` 를 고쳐 master 에 올리면 `server/` 변경이라 테스트와 자동 배포가 돈다. cron 은 `~/BigCart/server/backup.sh` 를 부르므로 배포 뒤부터 새 스크립트가 쓰인다.

## 주의

- **`down -v` 금지**: MySQL 데이터, 업로드 파일, 인증서 볼륨이 모두 지워진다. 컨테이너만 내릴 때는 `down` 만 쓴다.
- **스키마는 Flyway 가 적용한다**: 서버가 뜰 때 `src/main/resources/db/migration/` 의 아직 적용하지 않은 파일을 실행한다. 이미 적용된 파일을 고쳐도 운영 DB 에는 반영되지 않는다. 시드(`db-seed/`)는 4장처럼 손으로 넣는다. 예전 수동 SQL 은 `server/db-archive/` 에만 있다.
- 처음부터 다시 만들어도 되는 시점(데이터가 시드뿐일 때)에만 `down -v` 후 `up -d --build` 로 초기화한다. 그다음 4장처럼 시드를 다시 넣는다.
- 프로젝트가 끝나면 VM, 디스크, **고정 IP** 를 모두 삭제한다. 고정 IP 는 남겨 두기만 해도 요금이 나간다.
- Swagger 화면과 OpenAPI 문서는 로그인 없이 열리는 주소라 운영에서 꺼 둔다(2026-12-28). 기본값이 꺼짐이고 `local` 프로필만 켠다. 운영 구성은 환경 변수로 꺼짐을 고정해서 실수로 `local` 프로필을 켜도 열리지 않는다. Swagger 화면의 정적 파일(`/webjars/swagger-ui/…`)은 남아 있지만 API 문서를 읽어 오지 못한다.
- **디스크**: 루트 디스크가 10GB 라 쉽게 찬다. 2026-12-19 에 꽉 찼을 때 원인은 권한 없는 Google Cloud Ops Agent 가 실패 로그를 syslog(868MB)와 자기 로그(702MB)에 쌓은 것이었다. 에이전트를 끄고 로그를 비워 2.8GB 를 확보했다. 공간을 볼 때는 `df -h /`, `sudo du -xh --max-depth=1 / | sort -rh`, `docker system df` 를 쓴다. `docker volume prune`·`system prune --volumes` 는 운영 DB 와 업로드 파일을 지우므로 쓰지 않는다.
