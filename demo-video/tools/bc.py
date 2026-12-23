"""BigCart 시연 녹화용 adb 도우미. 화면의 글자를 찾아 누르고, 한 일을 시간과 함께 적는다.

기기 이름(별명)
  s23  쇼퍼 폰(USB 로 연결한 실물 폰. 한 대만 꽂혀 있으면 자동으로 찾는다)
  p7   고객 2 에뮬레이터(기본 emulator-5554 = 먼저 켠 에뮬레이터)
  p10  고객 1 에뮬레이터(기본 emulator-5556 = 나중에 켠 에뮬레이터, AI 모델을 넣는 쪽)
다르게 쓰려면 이 폴더에 devices.json 을 만든다(devices.example.json 참고). 별명 대신 시리얼을 그대로 써도 된다.

사용 예 (demo-video/tools 폴더에서)
  python bc.py <기기> texts            화면의 글자와 위치 보기
  python bc.py <기기> tap "글자"        그 글자가 있는 곳 누르기(나올 때까지 기다림)
  python bc.py <기기> tapx "글자"       글자가 정확히 같을 때만 누르기
  python bc.py <기기> wait "글자" [초]   글자가 나올 때까지 기다리기
  python bc.py <기기> xy 540 1200      좌표 누르기
  python bc.py <기기> shot 이름         화면 캡처(demo-video/work/shots)
  python bc.py <기기> back | home
  python bc.py <기기> swipe up|down [거리]
"""
import json
import os
import re
import shutil
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
DEMO = os.path.dirname(HERE)            # demo-video
REPO = os.path.dirname(DEMO)            # 저장소 맨 위
RAW = os.path.join(DEMO, "raw")         # 녹화 파일(깃에 올리지 않음)
WORK = os.path.join(DEMO, "work")       # 만들다 생기는 파일(깃에 올리지 않음)
SHOTS = os.path.join(WORK, "shots")
LOG = os.path.join(WORK, "actions.csv")
APP = "com.bigcart.app"

try:
    sys.stdout.reconfigure(encoding="utf-8")
except Exception:
    pass


def find_adb():
    """adb 위치. 환경 변수 ADB → Android SDK 기본 위치 → PATH 순서로 찾는다."""
    exe = "adb.exe" if os.name == "nt" else "adb"
    cands = [os.environ.get("ADB")]
    for base in (os.environ.get("ANDROID_HOME"), os.environ.get("ANDROID_SDK_ROOT"),
                 os.path.join(os.environ.get("LOCALAPPDATA", ""), "Android", "Sdk") if os.environ.get("LOCALAPPDATA") else None,
                 os.path.expanduser("~/Library/Android/sdk"), os.path.expanduser("~/Android/Sdk")):
        if base:
            cands.append(os.path.join(base, "platform-tools", exe))
    cands.append(shutil.which("adb"))
    for c in cands:
        if c and os.path.isfile(c):
            return c
    raise SystemExit("adb 를 못 찾았어요. Android SDK 의 platform-tools 를 설치하거나 환경 변수 ADB 에 adb 경로를 넣어 주세요.")


ADB = find_adb()
DEFAULT_ALIAS = {"p7": "emulator-5554", "p10": "emulator-5556"}
_alias = None


def attached():
    """연결돼 있고 쓸 수 있는 기기 시리얼 목록."""
    out = subprocess.run([ADB, "devices"], capture_output=True, timeout=20).stdout.decode("utf-8", "replace")
    return [ln.split()[0] for ln in out.splitlines()[1:] if ln.strip().endswith("device")]


def _load_alias():
    global _alias
    if _alias is None:
        _alias = dict(DEFAULT_ALIAS)
        p = os.path.join(HERE, "devices.json")
        if os.path.exists(p):
            with open(p, encoding="utf-8") as f:
                _alias.update({k: v for k, v in json.load(f).items() if v})
    return _alias


def serial_of(name):
    """별명을 시리얼로 바꾼다. 별명이 아니면 그대로 돌려준다."""
    al = _load_alias()
    if name in al:
        return al[name]
    if name == "s23":
        phones = [s for s in attached() if not s.startswith("emulator-")]
        if len(phones) != 1:
            raise SystemExit("쇼퍼 폰(s23)을 정하지 못했어요. USB 로 연결된 폰: %s. 한 대만 꽂거나 devices.json 에 시리얼을 적어 주세요." % phones)
        al["s23"] = phones[0]
        return phones[0]
    return name


def adb(serial, *args, timeout=40, binary=False):
    r = subprocess.run([ADB, "-s", serial_of(serial), *args], capture_output=True, timeout=timeout)
    return r.stdout if binary else r.stdout.decode("utf-8", "replace")


def log(serial, what):
    os.makedirs(WORK, exist_ok=True)
    line = "%s,%s,%s\n" % (time.strftime("%H:%M:%S") + (".%03d" % (int(time.time() * 1000) % 1000)), serial, what)
    with open(LOG, "a", encoding="utf-8") as f:
        f.write(line)


def dump(serial, tries=4):
    """화면 구조를 읽어 노드 목록으로 돌려준다. 움직이는 화면에서는 가끔 실패해서 다시 시도한다."""
    last = ""
    for _ in range(tries):
        out = adb(serial, "shell", "uiautomator dump /sdcard/bc_ui.xml >/dev/null 2>&1; cat /sdcard/bc_ui.xml", timeout=40)
        i = out.find("<?xml")
        if i >= 0:
            try:
                root = ET.fromstring(out[i:].strip())
                nodes = []
                for n in root.iter("node"):
                    m = re.match(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", n.get("bounds", ""))
                    if not m:
                        continue
                    x1, y1, x2, y2 = map(int, m.groups())
                    nodes.append({
                        "text": n.get("text", ""),
                        "desc": n.get("content-desc", ""),
                        "cls": n.get("class", "").split(".")[-1],
                        "pkg": n.get("package", ""),
                        "click": n.get("clickable") == "true",
                        "enabled": n.get("enabled") == "true",
                        "checked": n.get("checked") == "true",
                        "selected": n.get("selected") == "true",
                        "focused": n.get("focused") == "true",
                        "b": (x1, y1, x2, y2),
                    })
                return nodes
            except ET.ParseError as e:
                last = "parse error: %s" % e
        else:
            last = out[:200]
        time.sleep(0.6)
    raise RuntimeError("dump failed: " + last)


def label(n):
    return n["text"] or n["desc"]


def find(nodes, text, exact=False):
    out = []
    for n in nodes:
        s = label(n)
        if not s:
            continue
        if (s == text) if exact else (text in s):
            out.append(n)
    return out


def center(n):
    x1, y1, x2, y2 = n["b"]
    return (x1 + x2) // 2, (y1 + y2) // 2


def tap_xy(serial, x, y, note=""):
    adb(serial, "shell", "input", "tap", str(x), str(y))
    log(serial, "tap %d %d %s" % (x, y, note))


def wait_text(serial, text, timeout=20, exact=False):
    """글자가 나올 때까지 기다린다. 돌려주는 값: (찾은 노드들, 그때 화면의 모든 노드). 못 찾으면 ([], [])."""
    end = time.time() + timeout
    while True:
        try:
            nodes = dump(serial)
            hit = find(nodes, text, exact)
            if hit:
                return hit, nodes
        except RuntimeError:
            pass
        if time.time() > end:
            return [], []
        time.sleep(0.5)


def tap_text(serial, text, index=0, timeout=20, exact=False):
    hit, _ = wait_text(serial, text, timeout, exact)
    if not hit:
        print("NOT FOUND: %s" % text)
        return False
    n = hit[min(index, len(hit) - 1)] if index >= 0 else hit[index]
    x, y = center(n)
    tap_xy(serial, x, y, "[%s]" % text)
    print("tap [%s] at %d,%d (matches=%d, enabled=%s)" % (label(n), x, y, len(hit), n["enabled"]))
    return True


def show_texts(serial):
    nodes = dump(serial)
    pk = {}
    for n in nodes:
        pk[n["pkg"]] = pk.get(n["pkg"], 0) + 1
    print("packages:", pk)
    for n in nodes:
        s = label(n)
        if not s and not (n["cls"] in ("EditText", "CheckBox", "Switch")):
            continue
        flags = "".join([
            "C" if n["click"] else "-",
            "E" if n["enabled"] else "x",
            "S" if n["selected"] else "-",
            "K" if n["checked"] else "-",
            "F" if n["focused"] else "-",
        ])
        kind = "desc" if (not n["text"] and n["desc"]) else n["cls"]
        print("%s %-22s %-10s %s" % (flags, str(n["b"]), kind[:10], s.replace("\n", " / ")))


def shot(serial, name):
    os.makedirs(SHOTS, exist_ok=True)
    data = adb(serial, "exec-out", "screencap", "-p", binary=True, timeout=40)
    path = os.path.join(SHOTS, name + ".png")
    with open(path, "wb") as f:
        f.write(data)
    print(path, len(data))
    return path


def size(serial):
    out = adb(serial, "shell", "wm", "size")
    m = re.findall(r"(\d+)x(\d+)", out)
    w, h = map(int, m[-1])
    return w, h


def swipe(serial, direction, dist=None, ms=350):
    w, h = size(serial)
    d = int(dist) if dist else int(h * 0.45)
    x = w // 2
    y0 = h // 2
    if direction == "up":       # 내용이 위로 올라간다(아래쪽을 본다)
        a, b = y0 + d // 2, y0 - d // 2
    else:
        a, b = y0 - d // 2, y0 + d // 2
    adb(serial, "shell", "input", "swipe", str(x), str(a), str(x), str(b), str(ms))
    log(serial, "swipe %s %d" % (direction, d))


def main(argv):
    if len(argv) < 3:
        print(__doc__)
        return 1
    serial, cmd, rest = argv[1], argv[2], argv[3:]
    if cmd == "texts":
        show_texts(serial)
    elif cmd in ("tap", "tapx"):
        idx = int(rest[1]) if len(rest) > 1 else 0
        ok = tap_text(serial, rest[0], idx, exact=(cmd == "tapx"))
        return 0 if ok else 2
    elif cmd == "wait":
        t = float(rest[1]) if len(rest) > 1 else 20
        hit, _ = wait_text(serial, rest[0], t)
        print("found" if hit else "NOT FOUND", rest[0])
        return 0 if hit else 2
    elif cmd == "xy":
        tap_xy(serial, int(rest[0]), int(rest[1]))
    elif cmd == "shot":
        shot(serial, rest[0])
    elif cmd == "back":
        adb(serial, "shell", "input", "keyevent", "4")
        log(serial, "back")
    elif cmd == "home":
        adb(serial, "shell", "input", "keyevent", "3")
        log(serial, "home")
    elif cmd == "swipe":
        swipe(serial, rest[0], rest[1] if len(rest) > 1 else None)
    else:
        print("unknown command", cmd)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
