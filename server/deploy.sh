#!/usr/bin/env bash
# 운영 서버(GCP VM)에서 지금 받아 둔 소스로 서버를 다시 띄운다.
# GitHub Actions 의 deploy-server 작업이 SSH 로 들어와 실행하고, VM 에서 손으로 돌려도 된다: bash server/deploy.sh
#
# 운영 비밀 값은 저장소가 아니라 /srv/bigcart/.env 에서 읽는다(다른 파일을 쓰려면 BIGCART_ENV_FILE 로 넘긴다).
# compose 프로젝트 이름이 bigcart-prod 로 고정돼 있어서 어느 폴더에서 돌려도 같은 볼륨(DB, 업로드, 인증서)을 쓴다.
set -euo pipefail
cd "$(dirname "$0")"

compose=(docker compose -f compose.prod.yaml --env-file "${BIGCART_ENV_FILE:-/srv/bigcart/.env}")

"${compose[@]}" up -d --build --remove-orphans

# 서버가 뜰 때까지 최대 90초 기다리며 카탈로그 API 로 확인한다.
for _ in $(seq 1 30); do
  if "${compose[@]}" exec -T caddy wget -qO- http://app:8080/api/catalog > /dev/null 2>&1; then
    echo "배포 성공"
    docker image prune -f
    exit 0
  fi
  sleep 3
done

echo "서버가 응답하지 않습니다"
"${compose[@]}" logs app --tail 80
exit 1
