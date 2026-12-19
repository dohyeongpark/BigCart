#!/usr/bin/env bash
# CI 서버 테스트(.gitlab-ci.yml 의 test-server 작업). 로컬에서도 같은 방식으로 돌려 볼 수 있다.
#
# 러너는 운영 서버와 같은 GCP VM 의 shell executor 라서 JDK 가 없다. 그래서 Maven 컨테이너 안에서 테스트를 돌리고,
# Testcontainers 가 VM 의 Docker 로 MySQL 을 띄우도록 소켓을 넘긴다(--network host 라 localhost 로 붙는다).
# 운영 서버를 지키려고
#   - 남은 메모리가 MIN_AVAILABLE_MIB, 남은 디스크가 MIN_DISK_MIB 보다 적으면 테스트를 시작하지 않고 실패한다(배포도 멈춘다).
#     2026-12-19 디스크가 꽉 차 테스트용 MySQL 이 "No space left on device" 로 멈춘 일이 있었다.
#   - 앞 작업이 취소돼 남은 테스트 컨테이너(bigcart-ci-test)를 먼저 지운다.
#   - Maven·테스트 JVM 이 든 컨테이너는 1200MiB 로 묶는다. 넘으면 이 컨테이너만 죽는다.
#   - 테스트용 MySQL 은 spring.properties 의 컨텍스트 캐시 1개 설정으로 한 번에 하나만 뜬다.
set -euo pipefail
cd "$(dirname "$0")"

MIN_AVAILABLE_MIB=${MIN_AVAILABLE_MIB:-1500}
if [ -r /proc/meminfo ]; then
  free -m
  available=$(awk '/MemAvailable/ {print int($2 / 1024)}' /proc/meminfo)
  if [ "$available" -lt "$MIN_AVAILABLE_MIB" ]; then
    echo "남은 메모리 ${available}MiB 가 ${MIN_AVAILABLE_MIB}MiB 보다 적어 테스트를 시작하지 않아요(운영 서버 보호)."
    exit 1
  fi
fi

MIN_DISK_MIB=${MIN_DISK_MIB:-1500}
df -h /
disk_available=$(df -Pm / | awk 'NR == 2 {print $4}')
if [ "$disk_available" -lt "$MIN_DISK_MIB" ]; then
  echo "남은 디스크 ${disk_available}MiB 가 ${MIN_DISK_MIB}MiB 보다 적어 테스트를 시작하지 않아요(운영 서버 보호)."
  exit 1
fi

image=maven:3.9-eclipse-temurin-21
socket=/var/run/docker.sock
# 컨테이너 안에서 보이는 소켓의 그룹(VM 은 docker 그룹, macOS 의 OrbStack 은 root)을 그대로 받아 쓴다.
socket_gid=$(docker run --rm -v "$socket:$socket" --entrypoint stat "$image" -c %g "$socket")
m2_dir=${CI_M2_DIR:-$HOME/.m2-bigcart-ci}
mkdir -p "$m2_dir"

# 작업을 취소해도 docker run 으로 띄운 컨테이너는 계속 돌 수 있어서, 이름을 붙여 두고 시작 전에 지운다.
# 이 컨테이너가 끝나면 Testcontainers(Ryuk)가 테스트용 MySQL 도 지운다.
container=bigcart-ci-test
docker rm -f "$container" >/dev/null 2>&1 || true

docker run --rm --name "$container" --network host --memory 1200m \
  --user "$(id -u):$(id -g)" --group-add "$socket_gid" \
  -e HOME=/tmp -e MAVEN_OPTS=-Xmx256m -e TESTCONTAINERS_HOST_OVERRIDE=localhost \
  -v "$socket:$socket" -v "$PWD:/build" -v "$m2_dir:/m2" -w /build \
  --entrypoint mvn "$image" \
  -B -Dmaven.repo.local=/m2 -DargLine=-Xmx512m test
