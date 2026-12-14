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

## 주의

- **`down -v` 금지**: MySQL 데이터, 업로드 파일, 인증서 볼륨이 모두 지워진다. 컨테이너만 내릴 때는 `down` 만 쓴다.
- **시드 SQL 을 고쳐도 운영 DB 에는 반영되지 않는다**: 초기화 스크립트는 볼륨이 비어 있을 때 한 번만 돈다. 운영 DB 를 바꿀 때는 변경 SQL 을 따로 실행한다.
  ```bash
  docker compose -f compose.prod.yaml exec -T mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" bigcart' < 변경.sql
  ```
- 처음부터 다시 만들어도 되는 시점(데이터가 시드뿐일 때)에만 `down -v` 후 `up -d --build` 로 초기화한다.
- 프로젝트가 끝나면 VM, 디스크, **고정 IP** 를 모두 삭제한다. 고정 IP 는 남겨 두기만 해도 요금이 나간다.
- TODO: Swagger 를 시연 후에도 공개로 둘지 정한다(`springdoc.swagger-ui.enabled=false`).
