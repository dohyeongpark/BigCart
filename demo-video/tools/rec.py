"""여러 기기 화면을 동시에 녹화한다. screenrecord 는 파일 하나에 최대 180초라서 기기 안에서 이어 찍는다.
(175초가 넘으면 이름_2_기기.mp4 로 이어진다. 장면은 되도록 175초 안에 끝나게 나눈다.)

  python rec.py start <이름> <기기...>      예) python rec.py start ep1_a p10 s23
  python rec.py stop  <이름> <기기...>      멈추고 demo-video/raw 로 가져온다 → raw/<이름>_<번호>_<기기>.mp4
  python rec.py mark  <글>                  시각표(raw/timeline.csv)에 한 줄 남긴다
"""
import os
import subprocess
import sys
import time

import bc

OUT = bc.RAW
TL = os.path.join(OUT, "timeline.csv")


def sh(serial, cmd, timeout=60):
    return subprocess.run([bc.ADB, "-s", serial, "shell", cmd], capture_output=True, text=True, timeout=timeout,
                          encoding="utf-8", errors="replace")


def mark(text):
    os.makedirs(OUT, exist_ok=True)
    with open(TL, "a", encoding="utf-8") as f:
        f.write("%s,%.3f,%s\n" % (time.strftime("%H:%M:%S"), time.time(), text))


def start(name, devs):
    for d in devs:
        s = bc.serial_of(d)
        sh(s, "rm -f /sdcard/bc_stop /sdcard/bc_%s_*.mp4" % name)
        loop = ("i=1; while [ ! -f /sdcard/bc_stop ]; do "
                "screenrecord --bit-rate 8000000 --time-limit 175 /sdcard/bc_%s_$i.mp4; i=$((i+1)); done" % name)
        subprocess.Popen([bc.ADB, "-s", s, "shell", loop], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        mark("REC_START %s %s" % (name, d))
    time.sleep(1.5)
    for d in devs:
        s = bc.serial_of(d)
        print(d, "screenrecord pid:", sh(s, "pidof screenrecord").stdout.strip() or "NOT RUNNING")


def stop(name, devs):
    for d in devs:
        s = bc.serial_of(d)
        sh(s, "touch /sdcard/bc_stop; for p in $(pidof screenrecord); do kill -2 $p; done")
        mark("REC_STOP %s %s" % (name, d))
    time.sleep(3)
    os.makedirs(OUT, exist_ok=True)
    for d in devs:
        s = bc.serial_of(d)
        for _ in range(10):
            if not sh(s, "pidof screenrecord").stdout.strip():
                break
            time.sleep(1)
        files = sh(s, "ls /sdcard/bc_%s_*.mp4 2>/dev/null" % name).stdout.split()
        for f in files:
            size = sh(s, "stat -c %%s %s" % f).stdout.strip()
            if size in ("", "0"):
                sh(s, "rm -f %s" % f)
                continue
            n = os.path.basename(f)[len("bc_"):-len(".mp4")]
            local = os.path.join(OUT, "%s_%s.mp4" % (n, d))
            r = subprocess.run([bc.ADB, "-s", s, "pull", f, local], capture_output=True, text=True)
            ok = os.path.exists(local) and os.path.getsize(local) == int(size)
            print(d, n, size, "bytes", "OK" if ok else "PULL FAILED " + r.stderr[:200])
            if ok:
                sh(s, "rm -f %s" % f)
        sh(s, "rm -f /sdcard/bc_stop")


if __name__ == "__main__":
    try:
        sys.stdout.reconfigure(encoding="utf-8")
    except Exception:
        pass
    if len(sys.argv) < 3:
        print(__doc__)
        sys.exit(1)
    cmd = sys.argv[1]
    if cmd == "start":
        start(sys.argv[2], sys.argv[3:])
    elif cmd == "stop":
        stop(sys.argv[2], sys.argv[3:])
    elif cmd == "mark":
        mark(" ".join(sys.argv[2:]))
