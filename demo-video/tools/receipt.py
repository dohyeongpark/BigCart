"""시연용 견본 영수증 그림 만들기. 주문 품목(이름·수량·단가)을 받아 두 줄짜리 품목 영수증 모양으로 그린다.
그림 위아래에 '시연용 견본'이라고 적는다(실제 영수증이 아님).
그림은 Windows PowerShell(draw.ps1, System.Drawing)로 그린다. 그래서 Windows PC 에서만 된다.

  python receipt.py out.jpg "상품 이름|수량|단가" "상품 이름|수량|단가" ...
"""
import json
import os
import re
import subprocess
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))
WORK = os.path.join(os.path.dirname(HERE), "work")   # 만든 그림을 두는 곳(깃에 올리지 않음)


def short_name(name):
    """영수증에 찍을 줄인 이름: 용량·개수 앞까지의 낱말을 붙여 쓴다. 예: '켈로그 아몬드 푸레이크 600g x 3개입' → '켈로그아몬드푸레이크'."""
    out = []
    for tok in name.split():
        if tok.startswith("(") or re.search(r"\d", tok):
            if out:
                break
            # 첫 낱말에 숫자가 섞였으면 숫자 앞부분만 쓴다.
            head = re.split(r"\d", tok)[0].strip("(")
            if len(head) >= 2:
                out.append(head)
            break
        out.append(tok)
    s = "".join(out)
    return s if len(s) >= 2 else re.sub(r"[^0-9A-Za-z가-힣]", "", name)[:10]


def won(n):
    return format(n, ",")


def layout(items, when=None):
    W = 1080
    texts, lines = [], []
    y = 70

    def add(text, x, size=40, bold=True, align="l"):
        texts.append({"text": text, "x": x, "y": y, "size": size, "bold": bold, "align": align})

    add("[ 시연용 견본 영수증 ]", W // 2, 50, True, "c"); y += 80
    add("BigCart 발표 시연용 · 실제 영수증이 아닙니다", W // 2, 30, False, "c"); y += 70
    add("대구점", 90, 38, True); add(when or time.strftime("%Y/%m/%d %H:%M"), W - 90, 38, True, "r"); y += 70
    lines.append([90, y, W - 90, y]); y += 40

    total = 0
    for i, (name, qty, unit) in enumerate(items):
        amount = qty * unit
        total += amount
        add(short_name(name), 150, 42, True); y += 62
        add(str(100001 + i * 1111), 90, 40, True)
        add(str(qty), 430, 40, True, "r")
        add(won(unit), 700, 40, True, "r")
        add(won(amount), 950, 40, True, "r")
        add("T", 975, 40, True)
        y += 84
    lines.append([90, y, 560, y])
    y -= 22
    add("상품수 소계 : %d" % len(items), 600, 38, True); y += 110
    add("**** 합계 (VAT 포함)", 90, 44, True); add(won(total), 950, 46, True, "r"); y += 110
    lines.append([90, y, W - 90, y]); y += 40
    add("시연용 견본 · 실제 구매 기록이 아닙니다", W // 2, 30, False, "c"); y += 90
    return {"width": W, "height": y, "bg": [250, 250, 247], "font": "GulimChe", "texts": texts, "lines": lines}, total


def layout_single(items, when=None):
    """품목이 하나일 때 쓰는 모양. 점선과 '상품수 소계' 줄이 품목 바로 옆에 있으면 앱이 품목 줄을 못 읽어서(2026-12-23 S23 실측) 뺐다."""
    W, H = 1080, 1400
    texts = []

    def add(text, x, y, size=40, bold=True, align="l"):
        texts.append({"text": text, "x": x, "y": y, "size": size, "bold": bold, "align": align})

    name, qty, unit = items[0]
    amount = qty * unit
    add("[ 시연용 견본 영수증 ]", W // 2, 200, 50, True, "c")
    add("BigCart 발표 시연용 · 실제 영수증이 아닙니다", W // 2, 280, 30, False, "c")
    add("대구점", 90, 420, 38); add(when or time.strftime("%Y/%m/%d %H:%M"), W - 90, 420, 38, True, "r")
    add(short_name(name), 150, 600, 42)
    add("100001", 90, 662); add(str(qty), 430, 662, 40, True, "r")
    add(won(unit), 700, 662, 40, True, "r"); add(won(amount), 950, 662, 40, True, "r"); add("T", 975, 662)
    add("**** 합계 (VAT 포함)", 90, 920, 44); add(won(amount), 950, 920, 46, True, "r")
    add("시연용 견본 · 실제 구매 기록이 아닙니다", W // 2, 1180, 30, False, "c")
    return {"width": W, "height": H, "bg": [250, 250, 247], "font": "GulimChe", "texts": texts, "lines": []}, amount


def make(out_path, items, when=None):
    lay, total = layout_single(items, when) if len(items) == 1 else layout(items, when)
    os.makedirs(WORK, exist_ok=True)
    lp = os.path.join(WORK, "receipt_layout.json")
    with open(lp, "w", encoding="utf-8") as f:
        json.dump(lay, f, ensure_ascii=False)
    r = subprocess.run(["powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", os.path.join(HERE, "draw.ps1"),
                        "-Layout", lp, "-Out", out_path], capture_output=True, text=True)
    if r.returncode != 0 or not os.path.exists(out_path):
        raise RuntimeError("draw failed: " + r.stdout + r.stderr)
    return total


if __name__ == "__main__":
    try:
        sys.stdout.reconfigure(encoding="utf-8")
    except Exception:
        pass
    out = sys.argv[1]
    items = []
    for a in sys.argv[2:]:
        n, q, u = a.rsplit("|", 2)
        items.append((n, int(q), int(u)))
    t = make(out, items)
    for n, q, u in items:
        print("%-24s x%d %s" % (short_name(n), q, won(u)))
    print("total", won(t), "->", out)
