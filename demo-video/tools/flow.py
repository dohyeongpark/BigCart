"""시연 흐름에서 되풀이하는 동작 모음. bc.py 의 함수를 쓴다."""
import os
import re
import subprocess
import sys
import time

import bc
import rec

try:
    sys.stdout.reconfigure(encoding="utf-8")
except Exception:
    pass

# 쇼퍼 장보기 화면의 "1개 · 7,590원"(일반 주문), "1묶음 · 20,990원"(소분 구매)
PRICE = re.compile(r"(\d+)(?:개|묶음) · ([\d,]+)원")


class Stop(Exception):
    """화면이 예상과 달라 더 진행할 수 없을 때."""


def tap(dev, text, exact=False, index=0, timeout=20, after=1.5):
    """글자를 찾아 누른다. 못 찾으면 멈춘다."""
    if not bc.tap_text(dev, text, index=index, timeout=timeout, exact=exact):
        raise Stop("%s: [%s] 못 찾음" % (dev, text))
    time.sleep(after)


def wait(dev, text, timeout=20, exact=False, after=0.0):
    hit, nodes = bc.wait_text(dev, text, timeout, exact)
    if not hit:
        raise Stop("%s: [%s] 안 나옴" % (dev, text))
    time.sleep(after)
    return hit, nodes


def wake(dev):
    bc.adb(dev, "shell", "input", "keyevent", "224")


def mock_gps(target="daegu", dev="s23"):
    """쇼퍼 폰의 위치를 매장 한가운데로 바꾼다(scripts/mock_gps.py). target 이 off 면 끈다.
    녹화 도중 꺼져 있던 적이 두 번 있어서(2026-12-23) 매장 도착 직전에 항상 다시 켠다."""
    env = dict(os.environ, PYTHONIOENCODING="utf-8")
    r = subprocess.run([sys.executable, os.path.join(bc.REPO, "scripts", "mock_gps.py"), target, "-s", bc.serial_of(dev)],
                       capture_output=True, env=env, timeout=90)
    return r.stdout.decode("utf-8", "replace")


def progress(nodes):
    """쇼퍼 장보기 화면의 '2 / 6개 처리' → (2, 6). 없으면 None."""
    for n in nodes:
        m = re.match(r"(\d+)\s*/\s*(\d+)개 처리", n["text"])
        if m:
            return int(m.group(1)), int(m.group(2))
    return None


def pick_all(serial, sold_out_nth=None, pause=1.6, bottom=2030, max_steps=40):
    """대기 품목을 위에서부터 담음 처리한다. [sold_out_nth] 번째(1부터)로 처리하는 품목은 품절 처리한다.
    bottom 은 아래 버튼에 가려지지 않는 높이(S23 1080x2340 기준).
    돌려주는 값: (담은 품목 [(이름, 수량, 단가)], 품절 품목 [(이름, 수량, 단가)])"""
    picked, sold = [], []
    misses = 0
    count = 0
    for _ in range(max_steps):
        nodes = bc.dump(serial)
        labels = [n for n in nodes if n["text"]]
        target = None
        for i, n in enumerate(labels):
            x, y = bc.center(n)
            if n["text"] == "담음" and x < 600 and n["b"][3] <= bottom and (n["b"][3] - n["b"][1]) > 40:
                info = None
                for k in range(i - 1, 0, -1):
                    m = PRICE.match(labels[k]["text"])
                    if m:
                        info = (labels[k - 1]["text"], int(m.group(1)), int(m.group(2).replace(",", "")))
                        break
                target = (n, info)
                break
        if not target:
            waiting = [m for m in labels if m["text"] == "찾는 중"]
            misses = misses + 1 if not waiting else 0
            if misses >= 2:
                return picked, sold
            bc.swipe(serial, "up", 700, 500)
            time.sleep(pause)
            continue
        misses = 0
        n, info = target
        if info is None:
            raise Stop("품목 이름을 못 읽음")
        count += 1
        if sold_out_nth and count == sold_out_nth:
            so = [m for m in labels if m["text"] == "품절" and abs(bc.center(m)[1] - bc.center(n)[1]) < 30 and bc.center(m)[0] > 600]
            if not so:
                raise Stop("품절 버튼을 못 찾음")
            x, y = bc.center(so[0])
            bc.tap_xy(serial, x, y, "[품절] " + info[0])
            print("sold out:", info)
            time.sleep(pause + 0.8)
            tap(serial, "확인", exact=True, timeout=8, after=pause + 1.2)
            sold.append(info)
            continue
        x, y = bc.center(n)
        bc.tap_xy(serial, x, y, "[담음] " + info[0])
        print("picked:", info)
        picked.append(info)
        time.sleep(pause)
    raise Stop("담기 반복이 끝나지 않음")


def read_receipt(dev, mark):
    """쇼퍼 장보기 화면에서 [영수증] → 갤러리의 가장 새 사진(방금 넣은 견본 영수증) → 인식 결과까지.
    돌려주는 값: 결과 줄(예: ['5 / 5 품목 일치'])."""
    tap(dev, "영수증", after=1.0)
    wait(dev, "갤러리에서 추가", exact=True, after=2.5)
    tap(dev, "갤러리에서 추가", exact=True, after=1.0)
    hit, _ = wait(dev, "촬영한 사진", timeout=15, after=1.5)   # 사진 고르기 화면의 칸 설명. 가장 새 사진이 첫 칸.
    x, y = bc.center(hit[0])
    bc.tap_xy(dev, x, y, "[첫 사진]")
    time.sleep(1.5)
    tap(dev, "완료", exact=True, after=1.0)
    wait(dev, "장 추가", timeout=15, after=2.0)
    tap(dev, "장 추가", after=1.0)
    wait(dev, "인식하기", timeout=15, after=2.0)
    tap(dev, "인식하기", after=1.0)
    rec.mark("%s 영수증 인식 시작" % mark)
    wait(dev, "영수증 인식 결과", timeout=40, after=1.0)
    res = [n["text"] for n in bc.dump(dev) if "품목 일치" in n["text"] or "확인이 필요" in n["text"]]
    rec.mark("%s 영수증 결과 %s" % (mark, res))
    return res


def door_photo(dev, auto, done_text, mark, timeout=150):
    """삼성 카메라가 열린 뒤: auto 면 셔터와 [확인]을 스크립트가 누르고, 아니면 사람이 누를 때까지 기다린다.
    [done_text] 가 화면에 나오면 끝."""
    wait(dev, "사진 촬영", timeout=15, after=2.5)
    rec.mark("%s 카메라 열림" % mark)
    if auto:
        tap(dev, "사진 촬영", exact=True, after=1.0)
        hit, _ = bc.wait_text(dev, "확인", 6, exact=True)   # 찍은 사진을 쓸지 묻는 화면(안 나올 때도 있다)
        if hit:
            tap(dev, "확인", exact=True, after=1.0)
    hit, _ = bc.wait_text(dev, done_text, timeout)
    if not hit:
        raise Stop("[%s] 안 나옴(셔터와 [확인]을 눌렀는지 보세요)" % done_text)
    rec.mark("%s 배달 완료" % mark)


def run(name, devs, body, argv):
    """장면 하나를 녹화하며 실행한다. argv 에 norec 이 있으면 녹화 없이 연습만 한다."""
    norec = "norec" in argv
    for d in devs:
        wake(d)
    if not norec:
        rec.start(name, devs)
    ok = False
    try:
        body()
        ok = True
    except Stop as e:
        print("STOP:", e)
        rec.mark("%s STOP %s" % (name, e))
    finally:
        if not norec:
            rec.stop(name, devs)
    print("scene", name, "OK" if ok else "FAILED")
    return ok
