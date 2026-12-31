#!/usr/bin/env bash
# 운영 서버(GCP VM)에서 DB 와 업로드 파일을 백업해 Cloud Storage 버킷에 올린다.
#
#   bash server/backup.sh install gs://<버킷-이름>   매일 한국 시간 03:30 에 돌도록 crontab 에 등록하고, 바로 한 번 백업한다
#   bash server/backup.sh uninstall                  등록한 줄만 crontab 에서 지운다
#   bash server/backup.sh                            백업을 한 번 한다(cron 이 이렇게 부른다)
#
# 만드는 파일(시각은 UTC):
#   bigcart-db-20261231T183000Z.sql.gz       DB bigcart 전체(mysqldump). 서비스는 멈추지 않는다.
#   bigcart-uploads-20261231T183000Z.tar.gz  uploads 볼륨(회원권·프로필·문 앞 사진). 풀면 uploads 폴더가 나온다.
#
# 환경 변수(install 할 때 넣어 두면 등록하는 줄에도 들어간다):
#   BIGCART_BACKUP_BUCKET     올릴 버킷 주소(gs://이름). 비어 있으면 올리지 않고 VM 의 폴더에만 남긴다. install 은 인자로 받는다.
#   BIGCART_BACKUP_DIR        VM 에 사본을 두는 폴더(기본 /srv/bigcart/backup)
#   BIGCART_BACKUP_KEEP_DAYS  VM 의 사본을 며칠 두는지(기본 3). 버킷의 파일은 지우지 않는다(버킷의 수명 주기 규칙이 지운다).
#   BIGCART_BACKUP_LOG        cron 이 남기는 로그 파일(기본 /srv/bigcart/backup.log)
#   BIGCART_ENV_FILE          운영 비밀 값 파일(기본 /srv/bigcart/.env, deploy.sh 와 같다)
#
# 백업에는 회원 개인정보가 들어 있다. VM 의 사본과 로그는 주인만 읽을 수 있게 만든다.
# .env 와 /srv/bigcart/secrets 는 백업에 넣지 않는다. 따로 보관한다.
# 버킷 이름은 저장소에 적지 않는다(공개 저장소). 복구 방법은 docs/BigCart 서버 배포.md 의 "백업과 복구" 에 있다.
set -euo pipefail
cd "$(dirname "$0")"
umask 077

compose=(docker compose -f compose.prod.yaml --env-file "${BIGCART_ENV_FILE:-/srv/bigcart/.env}")
backup_dir="${BIGCART_BACKUP_DIR:-/srv/bigcart/backup}"
keep_days="${BIGCART_BACKUP_KEEP_DAYS:-3}"
log_file="${BIGCART_BACKUP_LOG:-/srv/bigcart/backup.log}"
# crontab 에서 이 스크립트가 넣은 줄을 찾는 표시. 줄 끝에 붙는다(cron 은 명령을 sh 로 돌리므로 주석이 된다).
cron_marker="# bigcart-backup (server/backup.sh install)"

# 로그에 언제 일인지 남도록 시각을 붙여 출력한다.
say() {
  echo "$(date '+%Y-%m-%d %H:%M:%S') $*"
}

fail() {
  say "백업 실패: $*" >&2
  exit 1
}

# gs://버킷-이름 또는 gs://버킷-이름/폴더. 버킷 이름은 소문자·숫자·점·밑줄·하이픈이고 소문자나 숫자로 시작하고 끝난다.
check_bucket() {
  if [[ ! "$1" =~ ^gs://[a-z0-9][a-z0-9._-]{1,220}[a-z0-9](/[A-Za-z0-9._/-]+)?$ ]]; then
    fail "버킷 주소는 gs://버킷-이름 모양이어야 합니다"
  fi
}

# VM 의 사본 폴더를 주인만 볼 수 있게 만든다. /srv/bigcart 가 root 의 것이면 만들 수 없으므로 고치는 명령을 알려 준다.
prepare_backup_dir() {
  if ! mkdir -p "$backup_dir" 2> /dev/null || [ ! -w "$backup_dir" ]; then
    fail "사본 폴더를 만들거나 쓸 수 없습니다: ${backup_dir} (한 번만: sudo install -d -o \"\$USER\" -m 700 ${backup_dir})"
  fi
  chmod 700 "$backup_dir"
}

# ---------------------------------------------------------------------------------------------------------------------
# 백업 한 번
# ---------------------------------------------------------------------------------------------------------------------
run_backup() {
  local bucket="${BIGCART_BACKUP_BUCKET:-}"
  bucket="${bucket%/}"
  local stamp db_name uploads_name
  stamp="$(date -u +%Y%m%dT%H%M%SZ)"
  db_name="bigcart-db-${stamp}.sql.gz"
  uploads_name="bigcart-uploads-${stamp}.tar.gz"
  # 다 만들어 확인하기 전에는 이름 끝에 .part 를 붙여 둔다. 중간에 끊기면 지운다.
  db_part="${backup_dir}/${db_name}.part"
  uploads_part="${backup_dir}/${uploads_name}.part"
  trap 'rm -f "$db_part" "$uploads_part"' EXIT

  # ---- 시작하기 전에 설정을 본다 ----
  case "$keep_days" in
    '' | *[!0-9]*) fail "BIGCART_BACKUP_KEEP_DAYS 는 0 이상의 숫자여야 합니다" ;;
  esac
  if [ -n "$bucket" ]; then
    check_bucket "$bucket"
    command -v gcloud > /dev/null 2>&1 || fail "gcloud 를 찾을 수 없습니다(cron 의 PATH 를 확인하세요)"
  fi
  prepare_backup_dir

  # ---- 1. DB 덤프 ----
  # 비밀번호는 컨테이너 안의 MYSQL_ROOT_PASSWORD 를 쓴다. 명령 줄 인자로 넘기지 않아 ps 에 보이지 않는다.
  # --single-transaction: 테이블을 잠그지 않고 시작한 순간의 내용을 뜬다(InnoDB). 서비스는 그대로 돈다.
  # pipefail 이라서 mysqldump 나 gzip 어느 쪽이 실패해도 실패로 끝난다.
  if ! "${compose[@]}" exec -T mysql sh -c \
      'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump -uroot --single-transaction --routines --triggers --no-tablespaces bigcart' \
      | gzip > "$db_part"; then
    fail "DB 덤프를 만들지 못했습니다(mysql 컨테이너가 떠 있는지, 위의 오류를 확인하세요)"
  fi
  # 중간에 끊긴 파일을 올리지 않는다: 압축이 온전한지, mysqldump 가 맨 끝에 쓰는 줄이 있는지 본다.
  gzip -t "$db_part" || fail "DB 덤프의 압축이 깨졌습니다"
  local last_line
  last_line="$(gzip -dc "$db_part" | tail -n 1)"
  case "$last_line" in
    '-- Dump completed'*) ;;
    *) fail "DB 덤프가 끝까지 쓰이지 않았습니다" ;;
  esac

  # ---- 2. 업로드 파일 ----
  # 이미 있는 app 컨테이너에서 /app/uploads 를 tar 로 꺼낸다(다른 이미지를 받지 않고, app 이 멈춰 있어도 된다).
  # 파일이 하나도 없으면 빈 uploads 폴더만 든 묶음이 된다.
  if ! "${compose[@]}" cp app:/app/uploads - | gzip > "$uploads_part"; then
    fail "업로드 파일을 묶지 못했습니다(app 컨테이너가 있는지 확인하세요)"
  fi
  gzip -t "$uploads_part" || fail "업로드 묶음의 압축이 깨졌습니다"
  local uploads_list uploads_count
  uploads_list="$(tar -tzf "$uploads_part")" || fail "업로드 묶음을 읽을 수 없습니다"
  uploads_count="$(printf '%s\n' "$uploads_list" | grep -vc '/$' || true)"

  # ---- 3. 확인이 끝난 파일만 제 이름을 준다 ----
  mv "$db_part" "${backup_dir}/${db_name}"
  mv "$uploads_part" "${backup_dir}/${uploads_name}"
  local db_size uploads_size summary destination
  db_size="$(du -h "${backup_dir}/${db_name}" | cut -f1)"
  uploads_size="$(du -h "${backup_dir}/${uploads_name}" | cut -f1)"
  summary="DB ${db_name} (${db_size}), 업로드 ${uploads_name} (${uploads_size}, 파일 ${uploads_count}개)"

  # ---- 4. 버킷에 올린다 ----
  # 이름에 시각이 들어 있어 덮어쓰지 않는다. VM 의 계정은 올리기만 되면 된다(목록 보기·지우기 권한이 없어도 된다).
  if [ -n "$bucket" ]; then
    if ! gcloud storage cp --quiet "${backup_dir}/${db_name}" "${bucket}/db/${db_name}"; then
      fail "DB 덤프를 버킷에 올리지 못했습니다. 사본은 ${backup_dir} 에 있습니다"
    fi
    if ! gcloud storage cp --quiet "${backup_dir}/${uploads_name}" "${bucket}/uploads/${uploads_name}"; then
      fail "업로드 묶음을 버킷에 올리지 못했습니다(DB 덤프는 올라갔습니다). 사본은 ${backup_dir} 에 있습니다"
    fi
    destination="버킷의 db/ 와 uploads/"
  else
    destination="${backup_dir} (BIGCART_BACKUP_BUCKET 이 비어 있어 버킷에는 올리지 않았습니다)"
  fi

  # ---- 5. VM 의 오래된 사본을 지운다 ----
  # 여기까지 성공했을 때만 지운다(백업이 며칠 실패해도 마지막으로 성공한 사본은 남는다).
  # 이 스크립트가 만든 이름 모양의 파일만 지운다.
  find "$backup_dir" -maxdepth 1 -type f \
    \( -name 'bigcart-db-????????T??????Z.sql.gz' -o -name 'bigcart-uploads-????????T??????Z.tar.gz' \
       -o -name 'bigcart-db-????????T??????Z.sql.gz.part' -o -name 'bigcart-uploads-????????T??????Z.tar.gz.part' \) \
    -mmin "+$((keep_days * 1440))" -delete

  say "백업 완료: ${summary} → ${destination}"
}

# ---------------------------------------------------------------------------------------------------------------------
# crontab 등록과 해제
# ---------------------------------------------------------------------------------------------------------------------

# 지금 사용자의 crontab 에서 이 스크립트가 넣은 줄을 뺀 나머지를 그대로 출력한다. 다른 줄은 건드리지 않는다.
# crontab 을 읽지 못했는데 빈 것으로 알고 덮어쓰면 다른 줄이 사라지므로, "crontab 이 없다"가 아닌 오류면 멈춘다.
other_cron_lines() {
  local current
  if ! current="$(crontab -l 2>&1)"; then
    case "$current" in
      *"no crontab"*) return 0 ;;
      *) fail "지금 crontab 을 읽지 못했습니다: ${current}" ;;
    esac
  fi
  [ -n "$current" ] || return 0
  printf '%s\n' "$current" | grep -vF -- "$cron_marker" || true
}

# cron 줄에 넣을 값에 줄을 깨뜨리는 글자(빈칸, %, 따옴표 등)가 없는지 본다.
check_cron_value() {
  if [[ ! "$2" =~ ^[A-Za-z0-9_./:@+=,-]+$ ]]; then
    fail "$1 에 crontab 에 넣을 수 없는 글자가 있습니다"
  fi
}

install_cron() {
  local bucket="${1:-}"
  bucket="${bucket%/}"
  [ -n "$bucket" ] || fail "버킷 주소가 필요합니다. 예: bash server/backup.sh install gs://<버킷-이름>"
  check_bucket "$bucket"
  command -v crontab > /dev/null 2>&1 || fail "crontab 명령을 찾을 수 없습니다"
  command -v docker > /dev/null 2>&1 || fail "docker 를 찾을 수 없습니다"
  command -v gcloud > /dev/null 2>&1 || fail "gcloud 를 찾을 수 없습니다"

  local script
  script="$(pwd -P)/backup.sh"
  check_cron_value "스크립트 경로" "$script"
  check_cron_value "로그 경로" "$log_file"
  # cron 은 폴더나 로그를 만들 수 없어도 알려 주지 않으므로, crontab 을 고치기 전에 여기서 미리 만들어 본다.
  prepare_backup_dir
  if ! { mkdir -p "$(dirname "$log_file")" && touch "$log_file" && chmod 600 "$log_file"; } 2> /dev/null; then
    fail "로그 파일을 만들 수 없습니다: ${log_file} (한 번만: sudo touch ${log_file} && sudo chown \"\$USER\" ${log_file})"
  fi

  # 한국 시간 03:30 은 UTC 18:30 이다. cron 은 서버의 시간대로 돌므로 서버 시간대의 시각으로 바꾼다(UTC 면 18:30, KST 면 03:30).
  # TZ 환경 변수는 빼고 본다. cron 은 셸의 TZ 가 아니라 서버 설정을 따른다.
  local offset sign minutes local_minutes hour minute
  offset="$(unset TZ; date +%z)"
  [[ "$offset" =~ ^[+-][0-9]{4}$ ]] || fail "서버 시간대를 읽지 못했습니다: ${offset}"
  sign="${offset:0:1}"
  minutes=$((10#${offset:1:2} * 60 + 10#${offset:3:2}))
  [ "$sign" = "+" ] || minutes=$((-minutes))
  local_minutes=$(((18 * 60 + 30 + minutes + 1440) % 1440))
  hour=$((local_minutes / 60))
  minute=$((local_minutes % 60))

  # cron 의 PATH 는 /usr/bin:/bin 뿐이라 gcloud(/snap/bin 등)를 못 찾을 수 있다. 지금 찾은 자리를 넣어 준다.
  local cron_path="" dir
  for dir in "$(dirname "$(command -v gcloud)")" "$(dirname "$(command -v docker)")" /usr/local/bin /usr/bin /bin; do
    case ":${cron_path}:" in
      *":${dir}:"*) ;;
      *) cron_path="${cron_path:+${cron_path}:}${dir}" ;;
    esac
  done
  check_cron_value "PATH" "$cron_path"

  # 지금 넣어 둔 설정은 cron 이 돌 때도 같아야 한다.
  local settings="PATH=${cron_path} BIGCART_BACKUP_BUCKET=${bucket}"
  local name
  for name in BIGCART_BACKUP_DIR BIGCART_BACKUP_KEEP_DAYS BIGCART_ENV_FILE; do
    if [ -n "${!name:-}" ]; then
      check_cron_value "$name" "${!name}"
      settings="${settings} ${name}=${!name}"
    fi
  done

  local line others
  line="${minute} ${hour} * * * ${settings} bash ${script} >> ${log_file} 2>&1 ${cron_marker}"
  others="$(other_cron_lines)"
  {
    [ -z "$others" ] || printf '%s\n' "$others"
    printf '%s\n' "$line"
  } | crontab - || fail "crontab 에 등록하지 못했습니다"

  echo "crontab 에 등록했습니다(서버 시간대 ${offset} 의 $(printf '%02d:%02d' "$hour" "$minute") = 한국 시간 03:30, 매일):"
  echo "$line"
  echo "로그: ${log_file}"
  echo "지금 한 번 백업합니다(여기서 실패해도 등록한 줄은 남습니다. 고친 뒤 같은 명령을 다시 돌리면 됩니다)."
  BIGCART_BACKUP_BUCKET="$bucket" run_backup
}

uninstall_cron() {
  command -v crontab > /dev/null 2>&1 || fail "crontab 명령을 찾을 수 없습니다"
  local current
  current="$(crontab -l 2> /dev/null || true)"
  case "$current" in
    *"$cron_marker"*) ;;
    *)
      echo "crontab 에 등록된 백업 줄이 없습니다."
      return 0
      ;;
  esac
  # 나머지 줄을 먼저 다 읽은 뒤에 넣는다. 읽다가 실패했는데 빈 내용으로 덮어쓰는 일이 없게 한다.
  local others
  others="$(other_cron_lines)"
  {
    [ -z "$others" ] || printf '%s\n' "$others"
  } | crontab - || fail "crontab 을 고치지 못했습니다"
  echo "crontab 에서 백업 줄을 지웠습니다. 버킷과 ${backup_dir} 의 파일, 로그는 그대로 있습니다."
}

case "${1:-}" in
  '')
    run_backup
    ;;
  install)
    [ "$#" -eq 2 ] || fail "쓰는 법: bash server/backup.sh install gs://<버킷-이름>"
    install_cron "$2"
    ;;
  uninstall)
    [ "$#" -eq 1 ] || fail "쓰는 법: bash server/backup.sh uninstall"
    uninstall_cron
    ;;
  *)
    fail "쓰는 법: bash server/backup.sh [install gs://<버킷-이름> | uninstall]"
    ;;
esac
