"""쇼퍼 기기 갤러리 준비.
- fillers: 사진 고르기 화면 첫 줄들에 개인 사진이 안 보이도록 '시연용' 빈 그림 8장을 넣는다.
- push_receipt: 견본 영수증을 만들어 가장 새 사진으로 넣는다.
- clean: 넣은 사진을 모두 지운다.
모두 /sdcard/Pictures/BigCartDemo/ 아래에만 둔다.

  python gallery.py fillers s23     python gallery.py list s23     python gallery.py clean s23
"""
import json
import os
import subprocess
import sys
import time

import bc
import receipt

HERE = os.path.dirname(os.path.abspath(__file__))
DIR = "/sdcard/Pictures/BigCartDemo"
PASTEL = [[232, 240, 254], [254, 243, 224], [232, 245, 233], [252, 228, 236],
          [237, 231, 246], [224, 247, 250], [255, 249, 196], [239, 235, 233]]


def sh(serial, cmd):
    return subprocess.run([bc.ADB, "-s", bc.serial_of(serial), "shell", cmd], capture_output=True, text=True,
                          encoding="utf-8", errors="replace").stdout


def push(serial, local, name):
    remote = "%s/%s" % (DIR, name)
    sh(serial, "mkdir -p %s" % DIR)
    subprocess.run([bc.ADB, "-s", bc.serial_of(serial), "push", local, remote], capture_output=True, text=True)
    sh(serial, "am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://%s >/dev/null 2>&1" % remote)
    return remote


def remove(serial, name):
    sh(serial, "rm -f %s/%s" % (DIR, name))
    sh(serial, "content delete --uri content://media/external/images/media --where \"_display_name='%s'\" >/dev/null 2>&1" % name)


def fillers(serial):
    base = time.time() - 600
    for i, bg in enumerate(PASTEL):
        lay = {"width": 1080, "height": 1080, "bg": bg, "font": "Malgun Gothic", "lines": [],
               "texts": [{"text": "BigCart", "x": 540, "y": 420, "size": 96, "bold": True, "align": "c"},
                         {"text": "시연용 사진", "x": 540, "y": 560, "size": 56, "bold": False, "align": "c"}]}
        os.makedirs(bc.WORK, exist_ok=True)
        lp = os.path.join(bc.WORK, "filler_layout.json")
        with open(lp, "w", encoding="utf-8") as f:
            json.dump(lay, f, ensure_ascii=False)
        out = os.path.join(bc.WORK, "filler_%d.jpg" % i)
        subprocess.run(["powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", os.path.join(HERE, "draw.ps1"),
                        "-Layout", lp, "-Out", out], capture_output=True, text=True)
        os.utime(out, (base + i * 20, base + i * 20))
        push(serial, out, "bigcart_demo_filler_%d.jpg" % i)
    print("fillers pushed")


def push_receipt(serial, tag, items):
    """items: [(이름, 수량, 단가)]. 돌려주는 값: 합계."""
    os.makedirs(bc.WORK, exist_ok=True)
    out = os.path.join(bc.WORK, "receipt_%s.jpg" % tag)
    total = receipt.make(out, items)
    now = time.time()
    os.utime(out, (now, now))
    # 같은 이름으로 다시 넣으면 사진 고르기 화면이 예전 사진을 돌려줘서(2026-12-23 S23 실측) 넣을 때마다 이름을 바꾼다.
    for old in sh(serial, "ls %s 2>/dev/null" % DIR).split():
        if old.startswith("receipt_demo_"):
            remove(serial, old)
    name = "receipt_demo_%s_%s.jpg" % (tag, time.strftime("%H%M%S"))
    push(serial, out, name)
    time.sleep(1.0)
    q = sh(serial, "content query --uri content://media/external/images/media --projection _display_name "
                   "--where \"_display_name='%s'\"" % name)
    print("receipt pushed:", name, "total", total, "| in gallery:", "Row" in q)
    return total


def clean(serial):
    """이 스크립트가 넣은 사진을 모두 지운다(BigCartDemo 폴더만)."""
    for name in sh(serial, "ls %s 2>/dev/null" % DIR).split():
        remove(serial, name)
    sh(serial, "rmdir %s 2>/dev/null" % DIR)
    print("gallery cleaned")


if __name__ == "__main__":
    try:
        sys.stdout.reconfigure(encoding="utf-8")
    except Exception:
        pass
    if len(sys.argv) < 3:
        print("python gallery.py fillers|list|clean <기기>   예) python gallery.py fillers s23")
        sys.exit(1)
    if sys.argv[1] == "fillers":
        fillers(sys.argv[2])
    elif sys.argv[1] == "clean":
        clean(sys.argv[2])
    elif sys.argv[1] == "list":
        print(sh(sys.argv[2], "ls -la %s" % DIR))
