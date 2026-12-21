#!/usr/bin/env python3
"""연결된 Android 폰의 GPS 를 임의 좌표로 바꾼다 (장보기·매장 도착 시나리오 테스트용).

앱 코드를 고치지 않고 루팅도 필요 없다. adb 가 열어 주는 테스트 provider(`cmd location providers ...`)에
gps·network·fused 위치를 넣고, 폰 안에서 2초마다 같은 좌표를 다시 넣어 실제 GPS 처럼 최신 위치로 보이게 한다.
폰의 모든 앱이 이 좌표를 본다(지도 앱 포함).

매장 좌표는 서버 DB(server/src/main/resources/db/02_seed_base.sql, GET /api/stores)와 같다.
쇼퍼의 [매장 도착 · 장보기 시작]은 앱이 보낸 좌표가 이 좌표에서 200m 안인지 서버가 판정한다(NOT_AT_STORE).

사용 (Windows 는 python, 맥·리눅스는 python3)
  python scripts/mock_gps.py daegu                 # 코스트코 대구점 한가운데
  python scripts/mock_gps.py hyeoksin              # 코스트코 대구혁신도시점
  python scripts/mock_gps.py 35.8945,128.6205      # 임의 좌표(위도,경도)
  python scripts/mock_gps.py daegu --north-m 250   # 대구점에서 북쪽으로 250m (반경 200m 밖 확인용)
  python scripts/mock_gps.py status                # 지금 상태
  python scripts/mock_gps.py off                   # 끄고 실제 GPS 로 복귀
  python scripts/mock_gps.py list                  # 매장 이름 목록

폰이 여러 대면 -s 시리얼 을 붙인다. 끄는 걸 잊어도 --minutes(기본 120분) 뒤 폰이 스스로 끈다.
켜 두는 동안 폰 알림창에 "Mock location 사용 중 / 끄기" 알림이 뜬다(Android 시스템 기능). [끄기]를 누르면 모킹이 풀리고,
다시 켜려면 같은 명령을 한 번 더 실행한다.
"""
import argparse
import math
import os
import re
import shutil
import subprocess
import sys
import time
import unicodedata
from pathlib import Path

# 서버 store 테이블의 좌표(lat, lng)와 도착 반경(arrive_radius_m).
STORES = {
    "daegu": ("코스트코 대구점", 35.9063700, 128.6180920),
    "hyeoksin": ("코스트코 대구혁신도시점", 35.8770050, 128.7307470),
}
ARRIVE_RADIUS_M = 200

# gps·network: 앱의 LocationManager 가 쓴다. fused: 같이 안 막으면 실제 위치가 passive 의 "마지막 위치"로 남아 앱의 폴백에 잡힌다.
PROVIDERS = ("gps", "network", "fused")
SHELL_UID = 2000  # adb shell 의 uid. 이 uid 에 mock_location 을 허용해야 테스트 provider 를 만들 수 있다.
REFRESH_SEC = 2
ACCURACY_M = 5
SETTLE_SEC = 1.5  # 켠 뒤 이만큼 기다렸다가 실제로 유지되는지 본다.
MAX_TRIES = 3
EARTH_RADIUS_M = 6_371_000.0  # 서버 DeliveryRangeChecker 와 같은 구 반지름(하버사인)

DEV_DIR = "/data/local/tmp"
LOC_FILE = f"{DEV_DIR}/bigcart-mockgps.loc"  # "위도,경도 정확도" 한 줄. 지우면 유지 스크립트가 끝난다.
PID_FILE = f"{DEV_DIR}/bigcart-mockgps.pid"
SH_FILE = f"{DEV_DIR}/bigcart-mockgps.sh"

# 폰 안에서 도는 유지 스크립트. $1 초가 지나거나 LOC_FILE 이 비면 테스트 provider 를 지우고 끝난다.
# gps 에 좌표를 넣다가 예외가 나면 알림창의 [끄기]로 이미 꺼진 것이라 더 돌지 않는다(network·fused 는 기기에 따라 안 될 수 있어 보지 않는다).
DEVICE_SCRIPT = f"""\
echo $$ > {PID_FILE}
END=$(( $(date +%s) + $1 ))
while [ -s {LOC_FILE} ] && [ $(date +%s) -lt $END ]; do
  read XY ACC < {LOC_FILE}
  case "$(cmd location providers set-test-provider-location gps --location $XY --accuracy $ACC 2>&1)" in
    *xception*) break ;;
  esac
  for P in {' '.join(PROVIDERS[1:])}; do
    cmd location providers set-test-provider-location $P --location $XY --accuracy $ACC >/dev/null 2>&1
  done
  sleep {REFRESH_SEC}
done
for P in {' '.join(PROVIDERS)}; do cmd location providers remove-test-provider $P >/dev/null 2>&1; done
rm -f {PID_FILE}
"""

PY = "python" if os.name == "nt" else "python3"
COORD = re.compile(r"^\s*(-?\d+(?:\.\d+)?)\s*[,\s]\s*(-?\d+(?:\.\d+)?)\s*$")


def distance_m(lat1, lng1, lat2, lng2):
    p1, p2 = math.radians(lat1), math.radians(lat2)
    a = math.sin((p2 - p1) / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(math.radians(lng2 - lng1) / 2) ** 2
    return 2 * EARTH_RADIUS_M * math.asin(min(1.0, math.sqrt(a)))


def fmt_dist(meters):
    return f"{meters:,.0f} m" if meters < 1000 else f"{meters / 1000:,.1f} km"


def pad(text, width):
    """한글은 두 칸을 차지하니 화면 폭 기준으로 오른쪽을 채운다."""
    used = sum(2 if unicodedata.east_asian_width(c) in "WF" else 1 for c in text)
    return text + " " * max(0, width - used)


def resolve_target(tokens, north_m):
    text = " ".join(tokens).strip()
    if text in STORES:
        name, lat, lng = STORES[text]
    else:
        m = COORD.match(text)
        if not m:
            sys.exit(f"알 수 없는 대상: {text!r}\n매장 이름({', '.join(STORES)}) 또는 '위도,경도' 로 적어 주세요. (python scripts/mock_gps.py list)")
        name, lat, lng = "직접 입력한 좌표", float(m[1]), float(m[2])
    if north_m:
        lat += north_m / (EARTH_RADIUS_M * math.pi / 180)  # 위도 1도 = 약 111.2km
        name += f"에서 {'북' if north_m > 0 else '남'}쪽 {abs(north_m):g}m"
    if not (-90 <= lat <= 90 and -180 <= lng <= 180):
        sys.exit(f"좌표 범위가 올바르지 않아요: {lat}, {lng}")
    return name, lat, lng


def find_adb():
    if os.environ.get("ADB"):
        return os.environ["ADB"]
    if shutil.which("adb"):
        return shutil.which("adb")
    exe = "adb.exe" if os.name == "nt" else "adb"
    roots = [
        os.environ.get("ANDROID_HOME"),
        os.environ.get("ANDROID_SDK_ROOT"),
        str(Path(os.environ["LOCALAPPDATA"]) / "Android" / "Sdk") if os.environ.get("LOCALAPPDATA") else None,
        str(Path.home() / "Library" / "Android" / "sdk"),
        str(Path.home() / "Android" / "Sdk"),
    ]
    for root in filter(None, roots):
        candidate = Path(root) / "platform-tools" / exe
        if candidate.exists():
            return str(candidate)
    sys.exit("adb 를 찾지 못했어요. Android SDK 의 platform-tools 를 PATH 에 넣거나 ADB 환경변수에 adb 경로를 적어 주세요.")


class Device:
    def __init__(self, adb, serial):
        self.adb, self.serial = adb, serial

    def sh(self, command, stdin=None):
        """폰의 쉘에서 command 를 실행하고 (종료 코드, 출력)을 돌려준다."""
        p = subprocess.run([self.adb, "-s", self.serial, "shell", command],
                           input=stdin, capture_output=True, timeout=60)
        return p.returncode, (p.stdout + p.stderr).decode("utf-8", "replace").strip()

    def daemon_running(self):
        return self.sh(f"[ -f {PID_FILE} ] && kill -0 $(cat {PID_FILE}) 2>/dev/null && echo yes")[1] == "yes"

    def stop_daemon(self):
        self.sh(f"[ -f {PID_FILE} ] && kill $(cat {PID_FILE}); rm -f {PID_FILE}")


def pick_device(adb, serial):
    p = subprocess.run([adb, "devices"], capture_output=True, timeout=30)
    rows = [line.split("\t") for line in p.stdout.decode("utf-8", "replace").splitlines() if "\t" in line]
    ready = [s for s, state in rows if state == "device"]
    serial = serial or os.environ.get("ANDROID_SERIAL")
    if serial:
        if serial not in ready:
            sys.exit(f"기기 {serial} 에 연결되지 않았어요. 연결된 기기: {ready or '없음'}")
        return serial
    if len(ready) == 1:
        return ready[0]
    if not ready:
        others = ", ".join(f"{s}({state})" for s, state in rows)
        sys.exit("연결된 기기가 없어요. USB 로 연결하고 USB 디버깅을 허용했는지 확인하세요." + (f" 현재: {others}" if others else ""))
    sys.exit(f"기기가 여러 대예요. -s 시리얼 로 고르세요: {', '.join(ready)}")


def push_location(dev, xy):
    """세 provider 에 좌표를 넣는다. 테스트 provider 가 아직 없을 때만 만든다(다시 만들면 폰에 "Mock location 사용 중" 알림이 또 뜬다).
    gps 에 못 넣었으면 그 오류 문구를, 넣었으면 None 을 돌려준다."""
    for p in PROVIDERS:
        put = f"cmd location providers set-test-provider-location {p} --location {xy} --accuracy {ACCURACY_M}"
        if "xception" in dev.sh(put)[1]:
            added = dev.sh(f"cmd location providers add-test-provider {p}; cmd location providers set-test-provider-enabled {p} true")[1]
            out = dev.sh(put)[1]
            if "xception" in out and p == "gps":
                return added or out
    return None


def mocked_in(dump):
    """dumpsys location 출력에서 지금 테스트 provider([mock])인 것들."""
    return [p for p in PROVIDERS if re.search(rf"^\s*{p} provider \[mock\]:", dump, re.M)]


def launch(dev, xy, minutes):
    """좌표를 넣고 유지 스크립트를 띄운다. gps 에 못 넣었으면 그 오류 문구를, 됐으면 None 을 돌려준다."""
    # 새로 시작해야 --minutes 가 다시 계산된다. 데몬을 신호로 죽일 땐 provider 를 지우지 않아 위치가 끊기지 않는다.
    dev.stop_daemon()
    error = push_location(dev, xy)
    if error:
        return error
    dev.sh(f"echo '{xy} {ACCURACY_M}' > {LOC_FILE}")
    dev.sh(f"cat > {SH_FILE}", stdin=DEVICE_SCRIPT.encode())
    dev.sh(f"setsid nohup sh {SH_FILE} {minutes * 60} >/dev/null 2>&1 </dev/null &")
    return None


def start(dev, tokens, north_m, minutes):
    name, lat, lng = resolve_target(tokens, north_m)
    xy = f"{lat:.7f},{lng:.7f}"

    if dev.sh("cmd location is-location-enabled")[1] != "true":
        print("경고: 폰의 위치(GPS) 스위치가 꺼져 있어요. 켜야 앱이 좌표를 받아요.")

    dev.sh(f"appops set {SHELL_UID} android:mock_location allow")
    # 켠 지 0.2초 만에 시스템이 모킹을 지운 적이 있다(원인 미확인). 유지 스크립트가 살아 있고 gps 가 테스트 provider 로 남았는지 보고, 아니면 다시 켠다.
    for attempt in range(1, MAX_TRIES + 1):
        error = launch(dev, xy, minutes)
        if error:
            sys.exit(f"좌표를 넣지 못했어요(폰의 개발자 옵션·USB 디버깅 설정을 확인하세요):\n{error}")
        time.sleep(SETTLE_SEC)
        if dev.daemon_running() and "gps" in mocked_in(dev.sh("dumpsys location")[1]):
            break
    else:
        sys.exit(f"모킹을 {MAX_TRIES}번 켰지만 시스템이 바로 해제했어요. 폰 알림창의 'Mock location 사용 중' 알림이 눌렸는지 확인하고 다시 실행해 보세요.")

    print(f"GPS 모킹 켬: {lat:.6f}, {lng:.6f}  ({name})")
    if attempt > 1:
        print(f"  (켠 직후 시스템이 해제해서 {attempt}번째 시도에 켜졌어요)")
    for label, slat, slng in STORES.values():
        d = distance_m(lat, lng, slat, slng)
        print(f"  {pad(label, 24)}{fmt_dist(d):>9}   " + (f"서버 도착 반경({ARRIVE_RADIUS_M}m) 안" if d <= ARRIVE_RADIUS_M else "반경 밖"))
    print(f"폰이 {REFRESH_SEC}초마다 이 좌표를 다시 알려요. {minutes}분 뒤 자동으로 꺼져요. 지금 끄려면: {PY} scripts/mock_gps.py off")


def stop(dev):
    dev.stop_daemon()
    dev.sh(f"rm -f {LOC_FILE} {SH_FILE}")
    dev.sh("; ".join(f"cmd location providers remove-test-provider {p}" for p in PROVIDERS))
    dev.sh(f"appops set {SHELL_UID} android:mock_location default")
    print("GPS 모킹을 껐어요. 실제 GPS 로 돌아가요(실내면 위치를 다시 잡는 데 시간이 걸릴 수 있어요).")


def status(dev):
    _, dump = dev.sh("dumpsys location")
    mocked = mocked_in(dump)
    if not mocked:
        print("GPS 모킹: 꺼짐 (실제 GPS)")
        return
    m = re.search(r"gps provider \[mock\]:.*?last mock location=Location\[gps (-?[\d.]+),(-?[\d.]+)", dump, re.S)
    where = f"{float(m[1]):.6f}, {float(m[2]):.6f}" if m else "좌표 없음"
    print(f"GPS 모킹: 켜짐 ({', '.join(mocked)})  현재 좌표 {where}")
    if m:
        for label, slat, slng in STORES.values():
            print(f"  {pad(label, 24)}{fmt_dist(distance_m(float(m[1]), float(m[2]), slat, slng)):>9}")
    if not dev.daemon_running():
        print(f"경고: 갱신 스크립트가 멈춰 있어요. 위치가 낡아져요. 다시 켜거나({PY} scripts/mock_gps.py <대상>) 끄세요(off).")


def main():
    parser = argparse.ArgumentParser(description="연결된 Android 폰의 GPS 를 임의 좌표로 바꾼다.",
                                     epilog="대상: " + ", ".join(STORES) + " | 위도,경도 | status | off | list")
    parser.add_argument("target", nargs="+", metavar="대상", help="매장 이름, '위도,경도', status, off, list")
    parser.add_argument("--north-m", type=float, default=0.0, metavar="미터", help="대상에서 북쪽으로 이만큼 옮긴다(음수면 남쪽)")
    parser.add_argument("--minutes", type=int, default=120, help="이 시간이 지나면 폰이 스스로 끈다(기본 120)")
    parser.add_argument("-s", "--serial", help="기기 시리얼(adb devices 에 보이는 값)")
    args = parser.parse_args()
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(errors="replace")

    command = " ".join(args.target).strip()
    if command == "list":
        for key, (label, lat, lng) in STORES.items():
            print(f"  {key:<9} {pad(label, 24)} {lat:.7f}, {lng:.7f}  (도착 반경 {ARRIVE_RADIUS_M}m)")
        return
    if args.minutes < 1:
        sys.exit("--minutes 는 1 이상이어야 해요.")

    adb = find_adb()
    dev = Device(adb, pick_device(adb, args.serial))
    if command == "off":
        stop(dev)
    elif command == "status":
        status(dev)
    else:
        start(dev, args.target, args.north_m, args.minutes)


if __name__ == "__main__":
    main()
