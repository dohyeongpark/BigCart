"""2화(소분 구매) 녹화. 고객 1 = p10(치이카와, 방장), 고객 2 = p7(하치와레), 쇼퍼 = s23(랏코). 세 화면을 같이 찍는다.

  python ep2.py a ["방 제목"]   치이카와: 방 만들기(스팸 6개 묶음 중 3개) → 결제 → 방 상세 3/6
  python ep2.py b              하치와레: 그 방에 3개로 참여 → 결제 → 6/6 모집 완료 → 둘 다 배달 과정 화면
  python ep2.py c              랏코: 소분 주문 수락 → 매장 도착 → 담기 → 영수증 → 결제 완료 → 배송 출발
  python ep2.py d1             랏코: 1번 배송지 문 앞 사진 → 그 집 고객 수령 완료
  python ep2.py d2             랏코: 2번 배송지 문 앞 사진 → 나머지 고객 수령 완료
d1·d2 는 카메라가 열리면 셔터와 [확인]을 사람이 누른다(뒤에 auto 를 붙이면 스크립트가 누른다).
뒤에 norec 을 붙이면 녹화 없이 연습만 한다.  예) python ep2.py a "TEST 3+3" norec

시작할 때 화면: p10 = 치이카와 고객 홈, p7 = 하치와레 고객 홈(둘 다 소액 구매 장바구니가 비어 있어야 한다), s23 = 랏코 쇼퍼 화면.
방 제목은 영어·숫자만 된다(adb 로는 한글을 못 친다). 기본 "SPAM 3+3". 같은 제목의 방이 이미 있으면 다른 제목을 준다.

주의: 이 순서는 2026-12-23 에 손으로 끝까지 해 본 것(방 "water 3+3", 주문 #36)을 스크립트로 옮긴 것이다.
스크립트를 통째로 돌려 본 적은 아직 없으니 먼저 norec 으로 한 번 연습한다. 멈추면 "STOP: 이유"가 나온다.
"""
import json
import os
import sys
import time

import bc
import flow
import gallery
import rec
from flow import tap, wait, Stop

STATE = os.path.join(bc.WORK, "ep2_state.json")
C1, C2, S = "p10", "p7", "s23"
DEVS = [C1, C2, S]
PRODUCT = "SPAM 스팸 클래식"     # 상품 고르기 목록의 "SPAM 스팸 클래식 340g x 6"(29,990원, 소분 5,000원/개)
MINE, THEIRS = 3, 3              # 치이카와 3개 + 하치와레 3개 = 6개 한 묶음


def load():
    return json.load(open(STATE, encoding="utf-8")) if os.path.exists(STATE) else {}


def save(st):
    os.makedirs(bc.WORK, exist_ok=True)
    json.dump(st, open(STATE, "w", encoding="utf-8"), ensure_ascii=False, indent=1)


def open_room(dev, title, chip):
    """소분 구매 목록에서 [chip] 으로 줄인 뒤 방 제목을 눌러 방 상세로 간다."""
    tap(dev, "소분 구매", exact=True, index=-1, after=2.5)     # 아래 탭 바
    tap(dev, chip, after=2.0)                                  # "모집 중인 방 N" 또는 "내가 속한 방 N"
    for _ in range(4):
        hit, _ = bc.wait_text(dev, title, 4, exact=True)
        if hit:
            x, y = bc.center(hit[0])
            time.sleep(1.5)
            bc.tap_xy(dev, x, y, "[방] " + title)
            wait(dev, "방 상세", exact=True, timeout=10, after=2.5)
            return
        bc.swipe(dev, "up", 900, 500)
        time.sleep(1.2)
    raise Stop("%s: 방 [%s] 을 목록에서 못 찾음" % (dev, title))


def pay_small_cart(dev, mark):
    """소액 구매 장바구니 → 주문서 → 결제 → 참여 완료 → 내가 참여한 방 보기."""
    wait(dev, "주문하기", timeout=15, after=3.0)
    tap(dev, "주문하기", after=1.0)
    wait(dev, "소액 구매 주문서", timeout=15, after=3.5)
    tap(dev, "결제하기", after=1.0)
    wait(dev, "소분 구매에 참여했어요", timeout=20, after=2.5)
    rec.mark("%s 결제" % mark)
    tap(dev, "내가 참여한 방 보기", exact=True, after=1.0)


def scene_a(st):
    """치이카와: 방 만들기 → 내 수량 3개 → 결제 → 방 상세(3/6)."""
    title = st["title"]
    time.sleep(2.0)
    rec.mark("ep2_a 치이카와 소분 구매 탭")
    tap(C1, "소분 구매", exact=True, index=-1, after=3.0)
    tap(C1, "방 만들기", exact=True, after=2.5)                # 목록 오른쪽 아래 + 버튼(설명 글자가 '방 만들기')
    hit, _ = wait(C1, "방 제목을 입력해 주세요", timeout=10)
    x, y = bc.center(hit[0])
    bc.tap_xy(C1, x, y, "[방 제목]")
    time.sleep(1.2)
    bc.adb(C1, "shell", "input", "text", title.replace(" ", "%s"))
    time.sleep(1.8)
    tap(C1, "상품 추가", after=1.0)
    hit, nodes = wait(C1, PRODUCT, timeout=15, after=2.0)      # '상품 고르기' 목록
    row_y = bc.center(hit[0])[1]
    icons = sorted((n for n in nodes if n["desc"] == "나눌 상품으로 고르기"), key=lambda n: abs(bc.center(n)[1] - (row_y + 50)))
    if not icons or abs(bc.center(icons[0])[1] - (row_y + 50)) > 120:
        raise Stop("스팸 줄의 [나눌 상품으로 고르기] 버튼을 못 찾음")
    x, y = bc.center(icons[0])
    bc.tap_xy(C1, x, y, "[나눌 상품으로 고르기] " + PRODUCT)
    wait(C1, "내 수량", timeout=10, after=2.0)
    for _ in range(MINE):                                      # 내 수량은 0 에서 시작한다
        tap(C1, "+", exact=True, after=0.9)
    time.sleep(1.5)
    tap(C1, "방 만들고 내 수량 담기", exact=True, after=1.0)
    rec.mark("ep2_a 방 만듦 [%s]" % title)
    pay_small_cart(C1, "ep2_a 치이카와")
    wait(C1, "%d/6개" % MINE, timeout=15, after=4.0)


def scene_b(st):
    """하치와레: 방에 참여(3개) → 결제 → 6/6. 그다음 두 고객 모두 [배달 과정 보기]."""
    title = st["title"]
    time.sleep(2.0)
    rec.mark("ep2_b 하치와레 소분 구매 탭")
    open_room(C2, title, "모집 중인 방")
    tap(C2, "수량 고르기", exact=True, after=1.0)
    wait(C2, "소액 구매에 담기", timeout=15, after=2.0)
    for _ in range(THEIRS - 1):                                # 수량 선택은 1 에서 시작한다
        tap(C2, "+", exact=True, after=0.9)
    time.sleep(1.5)
    tap(C2, "소액 구매에 담기", exact=True, after=1.0)
    pay_small_cart(C2, "ep2_b 하치와레")
    wait(C2, "6/6개", timeout=15, after=2.0)
    # 치이카와의 방 상세가 저절로 6/6 으로 바뀌는지 본다. 안 바뀌면 목록에서 다시 들어간다.
    hit, _ = bc.wait_text(C1, "6/6개", 15)
    rec.mark("ep2_b 치이카와 화면 6/6 %s" % ("저절로 바뀜" if hit else "다시 들어감"))
    if not hit:
        tap(C1, "홈", exact=True, after=1.5)
        open_room(C1, title, "내가 속한 방")
        wait(C1, "6/6개", timeout=15)
    time.sleep(3.0)
    tap(C1, "배달 과정 보기", exact=True, after=1.5)
    tap(C2, "배달 과정 보기", exact=True, after=1.5)
    wait(C1, "소분 구매 배달 과정", timeout=15)
    wait(C2, "소분 구매 배달 과정", timeout=15, after=4.0)


def open_split_order():
    """쇼퍼 새 배송 탭에서 스팸 소분 주문을 연다. 주문 화면에 '치이카와 님'이 있어야 이번 방의 주문이다."""
    tap(S, "새 배송", exact=True, index=-1, after=2.5)
    limit = bc.size(S)[1] - 280                                # 아래 탭 바에 가려지지 않는 높이
    wrong = 0
    for _ in range(6):
        nodes = bc.dump(S)
        cards = []
        for nm in (n for n in nodes if PRODUCT in n["text"]):
            views = [v for v in nodes if v["text"] == "주문 보기" and v["b"][1] > nm["b"][1]
                     and v["b"][3] < limit and v["b"][3] - v["b"][1] > 40]
            if views:
                cards.append(views[0])
        if len(cards) > wrong:
            x, y = bc.center(cards[wrong])
            time.sleep(1.5)
            bc.tap_xy(S, x, y, "[주문 보기] " + PRODUCT)
            ok, _ = bc.wait_text(S, "치이카와 님", 8)
            if ok:
                return
            wrong += 1                                         # 다른 방의 스팸 주문이었다. 돌아가서 다음 것을 본다.
            bc.adb(S, "shell", "input", "keyevent", "4")
            time.sleep(2.5)
            continue
        wrong = 0
        bc.swipe(S, "up", 900, 500)
        time.sleep(1.5)
    raise Stop("새 배송 탭에서 이번 방의 소분 주문을 못 찾음(오른쪽 위 새로고침을 눌러 보세요)")


def before_c():
    """녹화 전에 쇼퍼 폰 위치를 매장으로 바꿔 둔다(주문을 수락하면 앱이 바로 도착을 알아챈다)."""
    flow.mock_gps("daegu")


def scene_c(st):
    """랏코: 수락 → 매장 도착 → 담기 → 영수증 → 결제 완료 → 배송 출발."""
    time.sleep(2.0)
    rec.mark("ep2_c 쇼퍼 새 배송 탭")
    open_split_order()
    wait(S, "주문 수락", exact=True, after=4.0)                 # '나눠 담기 · 1묶음을 3·3개로 나누기', 배송지 2곳이 보인다
    tap(S, "주문 수락", exact=True, after=1.0)
    rec.mark("ep2_c 쇼퍼 수락")
    flow.mock_gps("daegu")
    wait(S, "매장에 도착했어요", timeout=30, after=1.0)
    bc.wait_text(C1, "2 / 6", 14)
    time.sleep(2.5)
    tap(S, "매장 도착", after=1.0)
    rec.mark("ep2_c 매장 도착")
    wait(S, "품목 처리 현황", timeout=20, after=3.0)
    picked, _ = flow.pick_all(S)                               # 품목은 묶음 하나("1묶음 · 29,990원")
    st["picked"] = picked
    save(st)
    rec.mark("ep2_c 담기 끝 %d개" % len(picked))
    gallery.push_receipt(S, "ep2", [tuple(i) for i in picked])
    bc.wait_text(C1, "3 / 6", 12)
    time.sleep(2.5)

    st["receipt"] = flow.read_receipt(S, "ep2_c")
    save(st)
    if not any("품목 일치" in r for r in st["receipt"]):
        raise Stop("영수증이 '품목 일치'로 안 나옴: %s" % st["receipt"])
    time.sleep(4.0)
    tap(S, "결제 완료 처리", exact=True, after=1.0)
    wait(S, "결제 완료로 바꿨어요", timeout=20, after=3.5)
    rec.mark("ep2_c 결제 완료")
    bc.wait_text(C1, "4 / 6", 14)
    time.sleep(2.0)
    tap(S, "배달 준비 보기", exact=True, after=2.5)             # 배달 탭으로 간다(일반 구매 쪽이 먼저 보일 수 있다)
    hit, _ = bc.wait_text(S, "배송 출발하러 가기", 3)
    if not hit:
        tap(S, "소분 구매", exact=True, after=1.0)
    wait(S, "배송 출발하러 가기", timeout=15, after=4.0)        # 배송지 2곳과 '매장에서 가까운 순으로 배송해요'가 보인다
    tap(S, "배송 출발하러 가기", exact=True, after=1.0)
    wait(S, "지금 배달", timeout=20, after=1.0)                 # 누르면 바로 배송 중이 된다
    rec.mark("ep2_c 배송 출발")
    bc.wait_text(C1, "5 / 6", 16)
    bc.wait_text(C2, "5 / 6", 8)
    time.sleep(9.0)                                            # 두 고객 화면의 배달 현황 막대가 보이게 둔다


def scene_d(n, auto):
    """랏코: n 번 배송지 문 앞 사진 → 배달 완료. 그 집 고객 화면이 수령 완료(6/6)로 바뀐다.
    2026-12-23 연습에서는 매장에서 가까운 하치와레(p7)가 1번, 치이카와(p10)가 2번이었다."""
    time.sleep(2.0)
    tap(S, "%d번 배송지 문 앞 사진 인증" % n, after=1.0)
    done = "1 / 2곳" if n == 1 else "진행 중인 소분 구매가 없어요"
    flow.door_photo(S, auto, done, "ep2_d%d" % n)
    hit, _ = bc.wait_text(C2 if n == 1 else C1, "6 / 6", 16)
    if not hit:
        bc.wait_text(C1 if n == 1 else C2, "6 / 6", 6)
    time.sleep(6.0)


if __name__ == "__main__":
    scenes = ("a", "b", "c", "d1", "d2")
    if len(sys.argv) < 2 or sys.argv[1] not in scenes:
        print(__doc__)
        sys.exit(1)
    which = sys.argv[1]
    st = load()
    extra = [a for a in sys.argv[2:] if a not in ("norec", "auto")]
    if which == "a":
        st = {"title": extra[0] if extra else "SPAM 3+3"}
        save(st)
    elif "title" not in st:
        raise SystemExit("먼저 python ep2.py a 로 방을 만들어 주세요(방 제목을 work/ep2_state.json 에 남긴다).")
    if which == "c":
        before_c()
    auto = "auto" in sys.argv
    body = {"a": lambda: scene_a(st), "b": lambda: scene_b(st), "c": lambda: scene_c(st),
            "d1": lambda: scene_d(1, auto), "d2": lambda: scene_d(2, auto)}[which]
    ok = flow.run("ep2_" + which, DEVS, body, sys.argv)
    print(json.dumps(st, ensure_ascii=False))
    sys.exit(0 if ok else 2)
