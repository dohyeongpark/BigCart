"""1화(일반 주문) 녹화. 고객 = p10(모몽가, AI 모델이 있는 에뮬레이터), 쇼퍼 = s23(우사기).

  python ep1.py a          고객: AI 장보기 → 모두 담기 → 주문서 → 결제 / 쇼퍼: 새 배송 → 주문 수락
  python ep1.py b          쇼퍼: 매장 도착 → 담기(2번째 품목은 품절) → 영수증 → 결제 완료 → 배송 출발
  python ep1.py d          쇼퍼: 문 앞 사진 → 배달 완료 / 고객: 수령 완료
                           (카메라가 열리면 셔터와 [확인]은 사람이 누른다. 뒤에 auto 를 붙이면 스크립트가 누른다)
뒤에 norec 을 붙이면 녹화 없이 연습만 한다.  예) python ep1.py a norec

시작할 때 화면: p10 = 모몽가 고객 홈(장바구니 비어 있고 AI 대화는 [새 대화]로 비운 상태), s23 = 우사기 쇼퍼 화면.
a → b → d 순서로 이어서 돌린다. 주문 번호와 담은 품목은 demo-video/work/ep1_state.json 에 남긴다.
2026-12-23 에 이 순서로 실제 녹화를 끝냈다(주문 #35).
"""
import datetime
import json
import os
import re
import sys
import time

import bc
import flow
import gallery
import rec
from flow import tap, wait, Stop

STATE = os.path.join(bc.WORK, "ep1_state.json")
C, S = "p10", "s23"
DEVS = [C, S]
# 배송 날짜: 내일(달력에서 날짜 숫자를 누른다), 시간: 오후 6시
DAY = str((datetime.date.today() + datetime.timedelta(days=1)).day)
TIME = "오후 6:00"
AI_CHIP = "일주일 아침거리"          # AI 장보기 화면의 예시 문장 "일주일 아침거리, 5만 원 이내로 담아줘"


def load():
    return json.load(open(STATE, encoding="utf-8")) if os.path.exists(STATE) else {}


def save(st):
    os.makedirs(bc.WORK, exist_ok=True)
    json.dump(st, open(STATE, "w", encoding="utf-8"), ensure_ascii=False, indent=1)


def scene_a(st):
    """고객: AI 장보기 → 모두 담기 → 장바구니 → 주문서 → 결제. 쇼퍼: 새 배송 → 주문 보기 → 수락."""
    time.sleep(2.0)
    rec.mark("ep1_a 고객 AI 장보기 탭")
    tap(C, "AI 장보기", exact=True, index=-1, after=2.0)      # 마지막으로 찾은 것이 아래 탭 바
    tap(C, AI_CHIP, after=1.0)
    rec.mark("ep1_a AI 요청 보냄")
    wait(C, "모두 담기", timeout=120, after=3.5)
    rec.mark("ep1_a AI 추천 나옴")
    tap(C, "모두 담기", exact=True, after=2.5)
    tap(C, "장바구니 확인", after=2.5)
    wait(C, "장바구니", exact=True)
    # 이미 모두 선택돼 있으면 [N개 상품 주문하기]가 보인다. 그때 [전체 선택]을 누르면 오히려 다 풀린다.
    hit, _ = bc.wait_text(C, "상품 주문하기", 3)
    if not hit:
        tap(C, "전체 선택", exact=True, after=1.5)
    tap(C, "상품 주문하기", after=2.5)
    wait(C, "주문서", exact=True)
    tap(C, "배송 날짜 선택", after=2.0)
    tap(C, DAY, exact=True, after=2.0)
    tap(C, "배송 시간 선택", after=2.0)
    tap(C, TIME, exact=True, after=3.5)
    rec.mark("ep1_a 주문서 금액 확인")
    tap(C, "결제하기", after=1.0)
    hit, nodes = wait(C, "주문 번호", timeout=20, after=3.0)
    m = re.search(r"주문 번호 (\d+)", hit[0]["text"])
    st["order"] = int(m.group(1))
    save(st)
    rec.mark("ep1_a 주문 접수 #%d" % st["order"])
    tap(C, "주문 상세 보기", exact=True, after=3.0)

    # 쇼퍼
    rec.mark("ep1_a 쇼퍼 새 배송 탭")
    tap(S, "새 배송", exact=True, index=-1, after=2.5)
    key = "주문 #%d" % st["order"]
    hit, nodes = bc.wait_text(S, key, 6)
    if not hit:
        tap(S, "새로고침", exact=True, after=2.5)
        hit, nodes = wait(S, key, timeout=10)
    y0 = hit[0]["b"][1]
    views = [n for n in nodes if n["text"] == "주문 보기" and n["b"][1] > y0]
    if not views:
        raise Stop("주문 보기 버튼 못 찾음")
    x, y = bc.center(views[0])
    time.sleep(1.5)
    bc.tap_xy(S, x, y, "[주문 보기] " + key)
    wait(S, "주문 수락", exact=True, after=3.0)
    tap(S, "주문 수락", exact=True, after=1.0)
    rec.mark("ep1_a 쇼퍼 수락")
    wait(S, "매장 도착", timeout=15, after=1.0)
    # 고객 화면이 '쇼퍼 배정'으로 바뀌는 것을 기다린다(앱이 10초마다 다시 받아 온다).
    hit, _ = bc.wait_text(C, "2 / 6", 20)
    rec.mark("ep1_a 고객 화면 쇼퍼 배정 %s" % ("보임" if hit else "안 보임"))
    time.sleep(3.0)


def before_b():
    """녹화 전에: 쇼퍼 폰 위치를 매장으로 바꾸고 앱이 도착을 알아챌 때까지 기다린다."""
    flow.mock_gps("daegu")
    hit, _ = bc.wait_text(S, "매장에 도착했어요", 25)
    if not hit:
        raise SystemExit("STOP: 앱이 매장 도착을 알아채지 못했어요. 쇼퍼 화면이 수락한 주문 화면인지, mock GPS 가 켜졌는지 보세요.")


def scene_b(st):
    """쇼퍼: 매장 도착 → 담기·품절 → 영수증 → 결제 완료 → 배송 출발."""
    time.sleep(2.0)
    tap(S, "매장 도착", after=1.0)
    rec.mark("ep1_b 매장 도착")
    wait(S, "품목 처리 현황", timeout=20, after=3.0)
    picked, sold = flow.pick_all(S, sold_out_nth=2)
    st["picked"], st["sold"] = picked, sold
    save(st)
    rec.mark("ep1_b 담기 끝 %d개, 품절 %d개" % (len(picked), len(sold)))
    # 고객 화면에 담음·품절이 보이게 잠깐 둔다. 그 사이에 견본 영수증을 쇼퍼 폰 갤러리에 넣는다.
    gallery.push_receipt(S, str(st["order"]), [tuple(i) for i in picked])
    bc.wait_text(C, "3 / 6", 14)
    time.sleep(3.0)

    st["receipt"] = flow.read_receipt(S, "ep1_b")
    save(st)
    time.sleep(4.0)
    hit, _ = bc.wait_text(S, "결제 완료 처리", 5, exact=True)
    if not hit or not hit[0]["enabled"]:
        raise Stop("결제 완료 처리 버튼을 누를 수 없음: %s" % st["receipt"])
    tap(S, "결제 완료 처리", exact=True, after=1.0)
    wait(S, "결제 완료로 바꿨어요", timeout=20, after=3.5)
    rec.mark("ep1_b 결제 완료")
    bc.wait_text(C, "4 / 6", 14)
    time.sleep(2.0)
    tap(S, "배달 준비 보기", exact=True, after=3.0)
    tap(S, "배송 출발하러 가기", exact=True, after=2.5)
    tap(S, "배송 출발", exact=True, after=1.0)
    wait(S, "문 앞 사진 찍고 배달 완료", timeout=20, after=1.0)
    rec.mark("ep1_b 배송 출발")
    bc.wait_text(C, "5 / 6", 16)
    time.sleep(6.0)       # 고객 화면의 배달 현황 막대가 보이게 조금 더 둔다


def scene_d(st, auto):
    """쇼퍼: 문 앞 사진 → 배달 완료. 고객: 수령 완료."""
    time.sleep(2.0)
    tap(S, "문 앞 사진 찍고 배달 완료", after=1.0)
    flow.door_photo(S, auto, "고객에게 수령 알림을 보냈어요", "ep1_d")
    bc.wait_text(C, "6 / 6", 16)
    time.sleep(4.0)


if __name__ == "__main__":
    if len(sys.argv) < 2 or sys.argv[1] not in ("a", "b", "d"):
        print(__doc__)
        sys.exit(1)
    which = sys.argv[1]
    st = load()
    if which == "b":
        before_b()
    body = {"a": lambda: scene_a(st), "b": lambda: scene_b(st), "d": lambda: scene_d(st, "auto" in sys.argv)}[which]
    ok = flow.run("ep1_" + which, DEVS, body, sys.argv)
    print(json.dumps(st, ensure_ascii=False))
    sys.exit(0 if ok else 2)
