"""녹화 준비 점검과 뒷정리.

  python prep.py                 점검: adb, 기기 3대, 앱 설치 시각, AI 모델 파일, 갤러리 가림 사진, mock GPS
  python prep.py install [APK]   세 기기에 같은 앱을 깐다(기본: android/app/build/outputs/apk/debug/app-debug.apk). 로그인은 그대로 남는다
  python prep.py model <파일>     AI 모델(.litertlm)을 p10 에 넣는다(3GB 안팎, 몇 분 걸린다)
  python prep.py gallery         쇼퍼 폰 갤러리에 '시연용 사진' 8장을 넣는다(사진 고르기 화면에 개인 사진이 안 보이게)
  python prep.py clean           뒷정리: 넣은 사진 지우기, 임시 파일 지우기, mock GPS 끄기
"""
import os
import subprocess
import sys

import bc
import flow
import gallery

ROLES = [("p10", "고객 1 에뮬레이터(AI 모델)"), ("p7", "고객 2 에뮬레이터"), ("s23", "쇼퍼 폰")]
MODEL_DIR = "/sdcard/Android/data/%s/files/llm" % bc.APP
APK = os.path.join(bc.REPO, "android", "app", "build", "outputs", "apk", "debug", "app-debug.apk")


def sh(dev, cmd, timeout=60):
    return bc.adb(dev, "shell", cmd, timeout=timeout).strip()


def resolve():
    """별명 → 시리얼. 연결 안 된 기기는 None."""
    on = bc.attached()
    out = {}
    for name, _ in ROLES:
        try:
            s = bc.serial_of(name)
        except SystemExit as e:
            print("  !", e)
            s = None
        out[name] = s if s in on else None
    return out


def check():
    print("adb:", bc.ADB)
    print("연결된 기기:", bc.attached())
    devs = resolve()
    ok = True
    for name, what in ROLES:
        s = devs[name]
        if not s:
            print("[%s] %s: 연결 안 됨" % (name, what))
            ok = False
            continue
        w, h = bc.size(s)
        upd = sh(s, "dumpsys package %s | grep -m1 lastUpdateTime" % bc.APP) or "앱이 안 깔려 있음"
        print("[%s] %s: %s, 화면 %dx%d, %s" % (name, what, s, w, h, upd.strip()))
        if "lastUpdateTime" not in upd:
            ok = False
    if devs["p10"]:
        m = sh("p10", "ls -la %s 2>/dev/null | grep litertlm" % MODEL_DIR)
        print("AI 모델(p10):", m or "없음 → python prep.py model <파일>  (없으면 AI 가 아니라 규칙 기반 추천이 나온다)")
    if devs["s23"]:
        n = sh("s23", "ls %s 2>/dev/null | grep -c filler" % gallery.DIR)
        print("갤러리 가림 사진(s23): %s장%s" % (n or "0", "" if n == "8" else " → python prep.py gallery"))
        print("mock GPS(s23):", " ".join(flow.mock_gps("status").split()) or "확인 못 함")
    print("\n세 기기의 앱 설치 시각이 다르면 화면이 서로 다를 수 있어요 → python prep.py install")
    print("누가 로그인돼 있는지는 각 기기의 마이 탭에서 확인하세요(README 의 표 참고).")
    return ok


def install(apk):
    if not os.path.isfile(apk):
        raise SystemExit("APK 가 없어요: %s\nandroid 폴더에서 ./gradlew assembleDebug 로 먼저 만드세요." % apk)
    for name, s in resolve().items():
        if s:
            r = subprocess.run([bc.ADB, "-s", s, "install", "-r", apk], capture_output=True, text=True, timeout=600)
            print(name, (r.stdout + r.stderr).strip().splitlines()[-1])


def model(path):
    if not os.path.isfile(path):
        raise SystemExit("파일이 없어요: " + path)
    s = bc.serial_of("p10")
    sh("p10", "mkdir -p " + MODEL_DIR)
    print("넣는 중… (몇 분 걸려요)")
    r = subprocess.run([bc.ADB, "-s", s, "push", path, MODEL_DIR + "/gemma-4-E2B-it.litertlm"], capture_output=True, text=True)
    print((r.stdout + r.stderr).strip().splitlines()[-1])
    print(sh("p10", "ls -la " + MODEL_DIR))


def clean():
    devs = resolve()
    if devs["s23"]:
        gallery.clean("s23")
        print("mock GPS:", " ".join(flow.mock_gps("off").split()))
    for name, s in devs.items():
        if s:
            sh(s, "rm -f /sdcard/bc_ui.xml /sdcard/bc_stop /sdcard/bc_*.mp4")
            print(name, "임시 파일 지움")


if __name__ == "__main__":
    cmd = sys.argv[1] if len(sys.argv) > 1 else "check"
    if cmd == "check":
        sys.exit(0 if check() else 2)
    elif cmd == "install":
        install(sys.argv[2] if len(sys.argv) > 2 else APK)
    elif cmd == "model":
        if len(sys.argv) < 3:
            raise SystemExit("python prep.py model <.litertlm 파일 경로>")
        model(sys.argv[2])
    elif cmd == "gallery":
        gallery.fillers("s23")
    elif cmd == "clean":
        clean()
    else:
        print(__doc__)
