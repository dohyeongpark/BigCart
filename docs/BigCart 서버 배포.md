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

# 저장소 받기 (lab.ssafy.com 계정 또는 개인 액세스 토큰으로 로그인)
git clone https://lab.ssafy.com/kukgahee/final_project_8.git
cd final_project_8/server
```

## 3. 비밀 값 설정

```bash
cp .env.example .env
vi .env
```

- `MYSQL_ROOT_PASSWORD`, `MYSQL_PASSWORD`: 로컬과 다른 긴 비밀번호로 바꾼다.
- `DOMAIN`: 고정 IP 가 `34.64.12.34` 이면 `34-64-12-34.sslip.io`. 도메인을 샀다면 A 레코드를 고정 IP 로 걸고 그 도메인을 쓴다.
- `BIGCART_JWT_SECRET`: 로그인 토큰 서명 키. 32바이트 이상 임의 문자열(`openssl rand -base64 48`). 없으면 배포가 멈춘다. 바꾸면 기존 로그인이 모두 풀린다.
- `BIGCART_FCM_CREDENTIALS`(선택): FCM 발송용 Firebase 서비스 계정 키. Firebase 콘솔 → 프로젝트 설정 → 서비스 계정 → 새 비공개 키 생성으로 받은 JSON 을 VM 의 `/srv/bigcart/secrets/firebase.json` 에 두고(`sudo chown -R gitlab-runner: /srv/bigcart/secrets && sudo chmod 600 /srv/bigcart/secrets/firebase.json`), 값은 `/app/secrets/firebase.json` 으로 넣는다. 비워 두면 알림함에만 저장하고 FCM 은 보내지 않는다.
- `AI_API_KEY`(선택): A02 후기 요약용 AI API 키(OpenAI 호환 Chat Completions). 비워 두면 요약 카드를 숨긴다. OpenAI 가 아닌 서비스의 키를 쓸 때는 `AI_API_URL` 에 그 서비스의 Chat Completions 주소를, `AI_MODEL` 에 그 서비스의 모델 이름을 함께 넣는다(기본값은 OpenAI 주소와 `gpt-5.4-nano`, 빈 값이어도 기본값을 쓴다). 2026-12-24 에 `GMS_API_KEY`·`GMS_MODEL` 에서 이름을 바꿨다. 예전 이름은 더 읽지 않는다.
- `MAIL_USERNAME`, `MAIL_PASSWORD`(선택): 비밀번호 재설정 인증번호를 보낼 Gmail 주소와 Gmail 앱 비밀번호(2단계 인증을 켠 뒤 Google 계정 → 보안 → 앱 비밀번호에서 발급). 비워 두면 메일 대신 서버 로그에 인증번호를 남긴다.
- `.env` 는 VM 에만 둔다. 커밋하지 않는다.

## 4. 실행

```bash
docker compose -f compose.prod.yaml up -d --build
docker compose -f compose.prod.yaml logs -f app   # "Started ServerApplication" 이 보이면 성공
```

확인:
- `https://<DOMAIN>/api/catalog` 에서 JSON 이 나온다.
- `https://<DOMAIN>/swagger-ui.html`
- 앱의 서버 주소(BASE_URL)를 `https://<DOMAIN>/` 로 바꾸는 건 A 에게 알려 준다.

## 5. 새 코드 배포

```bash
cd ~/final_project_8 && git pull
cd server && docker compose -f compose.prod.yaml up -d --build app
```

## 6. 자동 배포 (GitLab CI/CD)

lab.ssafy.com 에는 공용 러너가 없어서 VM 에 GitLab Runner(shell executor)를 설치한다.
설정 후에는 master 에 `server/` 변경이 push 되면 `.gitlab-ci.yml` 의 `test-server` 작업이 먼저 돌고, 통과해야 `deploy-server` 작업이 VM 에서 돈다. MR 에서 `server/` 나 `.gitlab-ci.yml` 이 바뀌어도 `test-server` 가 돈다(배포는 안 함).

- 테스트는 `server/ci-test.sh` 가 `maven:3.9-eclipse-temurin-21` 컨테이너 안에서 돌린다(VM 에 JDK 를 깔지 않는다). Testcontainers 가 VM 의 Docker 로 테스트용 MySQL 을 띄운다.
- 운영 서버 보호: 남은 메모리나 남은 디스크가 1500MiB 보다 적으면 테스트를 시작하지 않고 실패한다(그러면 배포도 멈춘다). 앞 작업이 취소돼 남은 테스트 컨테이너(`bigcart-ci-test`)는 다음 작업이 시작할 때 지운다. 테스트 JVM 컨테이너는 1200MiB 로 묶고, 테스트용 MySQL 은 한 번에 하나만 뜬다(`server/src/test/resources/spring.properties`).
- Maven 의존성은 VM 의 `/home/gitlab-runner/.m2-bigcart-ci` 에 쌓아 두고 다시 쓴다.
- 로컬에서도 `server/ci-test.sh` 로 같은 방식의 테스트를 돌려 볼 수 있다(Docker 필요).

1. **러너 만들기 (GitLab 웹)**: 프로젝트 → Settings → CI/CD → Runners → **New project runner**
   - Tags: `bigcart-vm`, "Run untagged jobs" 는 끈다.
   - 만들면 나오는 `glrt-...` 토큰을 복사한다(다시 볼 수 없다).
2. **러너 설치 (VM)**
   ```bash
   curl -L "https://packages.gitlab.com/install/repositories/runner/gitlab-runner/script.deb.sh" | sudo bash
   sudo apt-get install -y gitlab-runner
   sudo usermod -aG docker gitlab-runner
   # Debian/Ubuntu 에서 shell executor 가 "prepare environment" 단계에서 실패하는 것을 막는다
   sudo rm -f /home/gitlab-runner/.bash_logout
   sudo gitlab-runner register --non-interactive \
     --url https://lab.ssafy.com --token glrt-여기에토큰 --executor shell
   sudo gitlab-runner restart
   ```
3. **운영 .env 옮기기 (VM)**: CI 는 저장소의 `.env` 가 아니라 이 파일을 쓴다.
   ```bash
   sudo mkdir -p /srv/bigcart
   sudo cp ~/final_project_8/server/.env /srv/bigcart/.env
   sudo chown -R gitlab-runner: /srv/bigcart && sudo chmod 600 /srv/bigcart/.env
   ```
   이후 비밀 값이나 DOMAIN 을 바꿀 때는 `/srv/bigcart/.env` 를 고치고 파이프라인을 다시 돌린다.
4. **확인**: Settings → CI/CD → Runners 에서 러너가 초록색(online)이면 된다.
   Build → Pipelines → **Run pipeline**(master) 으로 한 번 수동 실행해 본다.

compose 프로젝트 이름이 `bigcart-prod` 로 고정돼 있어서, 손으로 띄운 것과 CI 가 띄운 것이 같은 볼륨(DB, 인증서)을 쓴다.

## 주의

- **`down -v` 금지**: MySQL 데이터, 업로드 파일, 인증서 볼륨이 모두 지워진다. 컨테이너만 내릴 때는 `down` 만 쓴다.
- **시드 SQL 을 고쳐도 운영 DB 에는 반영되지 않는다**: 초기화 스크립트는 볼륨이 비어 있을 때 한 번만 돈다. 운영 DB 를 바꿀 때는 변경 SQL 을 따로 실행한다.
  ```bash
  docker compose -f compose.prod.yaml exec -T mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < 변경.sql
  ```
- 처음부터 다시 만들어도 되는 시점(데이터가 시드뿐일 때)에만 `down -v` 후 `up -d --build` 로 초기화한다.
- 프로젝트가 끝나면 VM, 디스크, **고정 IP** 를 모두 삭제한다. 고정 IP 는 남겨 두기만 해도 요금이 나간다.
- TODO: Swagger 를 시연 후에도 공개로 둘지 정한다(`springdoc.swagger-ui.enabled=false`).
- **디스크**: 루트 디스크가 10GB 라 쉽게 찬다. 2026-12-19 에 꽉 찼을 때 원인은 권한 없는 Google Cloud Ops Agent 가 실패 로그를 syslog(868MB)와 자기 로그(702MB)에 쌓은 것이었다. 에이전트를 끄고 로그를 비워 2.8GB 를 확보했다. 공간을 볼 때는 `df -h /`, `sudo du -xh --max-depth=1 / | sort -rh`, `docker system df` 를 쓴다. `docker volume prune`·`system prune --volumes` 는 운영 DB 와 업로드 파일을 지우므로 쓰지 않는다.
