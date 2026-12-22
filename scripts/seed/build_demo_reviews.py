"""시연용 대량 후기 SQL 생성.

입력  scripts/seed/products.csv                (상품 이름, 보관 구역)
      scripts/seed/review_bank/general*.txt    (어느 상품에나 붙는 짧은 후기)
      scripts/seed/review_bank/groups_*.txt    (상품 종류별 후기)
      scripts/seed/review_bank/products_*.txt  (상품마다 고유한 후기, 인기, 목표 별점)
      scripts/seed/review_bank/nicknames.txt   (가상 작성자 닉네임)
출력  server/db-demo/reviews.sql

- 후기 문장은 모두 review_bank 에 사람이 적어 둔 것이다. 이 스크립트는 문장을 새로 만들지 않고,
  어느 상품에 어느 문장을 누가 언제 썼는지만 정한다. AI 요약은 여기서 만들지 않는다
  (상품 상세를 열 때 서버가 스스로 만든다).
- 같은 입력이면 항상 같은 SQL 이 나온다 (SEED 고정, 생성 시각을 넣지 않음).
- 테스트는 src/main/resources/db 를 통째로 읽어 시드 후기 수를 세므로, 출력은 거기 두지 않고 db-demo 에 둔다.
- SQL 은 여러 번 실행해도 결과가 같다. 04_seed_review.sql 의 후기 65개와 실제 고객이 쓴 후기는 건드리지 않는다.

- KEEP_AS_IS 에 적은 상품에는 후기를 붙이지 않는다 (시드 후기 수에 맞춘 시연이 있는 상품).

사용: python3 scripts/seed/build_demo_reviews.py [--check] [--show 상품ID,상품ID] [--all]
      --check    파일을 쓰지 않고 검증과 통계만
      --show     그 상품에 붙은 후기를 최신순으로 출력
      --all      KEEP_AS_IS 상품에도 후기를 붙인다
      --seasons  계절 표현이 든 문장과 그 문장을 쓸 수 있는 날짜 범위를 출력
      --dump     만든 후기 전체를 탭으로 구분한 파일로도 쓴다
"""
import argparse
import bisect
import collections
import csv
import datetime
import glob
import math
import os
import random
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
PRODUCTS = os.path.join(HERE, "products.csv")
BANK = os.path.join(HERE, "review_bank")
OUT = os.path.join(ROOT, "server", "db-demo", "reviews.sql")

SEED = 20261222
EXCLUDED_CATEGORIES = {"푸드코트"}  # ProductServiceImpl.EXCLUDED_CATEGORIES 와 같은 값. 고객에게 안 보이는 상품에는 후기를 달지 않는다
# 후기를 붙이지 않고 그대로 두는 상품. 신라면(124)은 시드 후기가 4개뿐이라 고객이 하나를 더 쓰면
# AI 요약이 처음 나타난다 (docs/BigCart DB 설계.md 의 주문 #1 시연). 여기에도 붙이려면 --all 을 준다.
KEEP_AS_IS = {124}
CONTENT_MAX = 1000  # 01_schema.sql 의 review.content 길이
NICKNAME_MIN, NICKNAME_MAX = 2, 20  # 01_schema.sql 의 users.nickname 설명

# 인기(1~5)별 후기 수 범위
POP_RANGE = {5: (85, 100), 4: (60, 84), 3: (38, 59), 2: (22, 37), 1: (10, 21)}
# 목표 평균 별점별 별점 1~5 비율(%). 사이 값은 두 줄을 섞어 쓴다
RATING_ANCHORS = [
    (4.8, (1, 1, 3, 10, 85)),
    (4.5, (2, 3, 7, 22, 66)),
    (4.2, (4, 5, 12, 27, 52)),
    (3.9, (6, 8, 16, 30, 40)),
    (3.6, (9, 11, 20, 30, 30)),
]

DATE_FROM = datetime.date(2026, 7, 1)
DATE_TO = datetime.date(2026, 12, 21)
DAYS = (DATE_TO - DATE_FROM).days + 1
YEAR = DATE_FROM.year

# 구역 이름. BASE 는 모든 상품에 붙고(bulk 는 "-bulk" 로 뺄 수 있다) 보관 구역은 products.csv 의 zone 을 따른다
BASE_SECTIONS = ("any", "service", "bulk")
ZONE_SECTION = {"냉동": "frozen", "냉장": "chilled"}
# 빈칸을 채울 때 출처를 고르는 가중치
SECTION_WEIGHT = {
    "any": 2.2, "service": 0.6, "bulk": 0.6,
    "tasty": 2.4, "use": 2.0, "drink": 1.0, "cook": 0.8, "home": 0.8, "staple": 0.5, "office": 0.25,
    "gone": 0.4, "kids": 0.3, "dated": 0.4, "short": 0.25, "fresh": 0.6,
    "frozen": 0.6, "chilled": 0.35, "bulky": 0.3, "heavy": 0.3, "bottle": 0.3,
}
POOL_WEIGHT = 4.5       # 구역을 가진 큰 묶음
SUBPOOL_WEIGHT = 2.2    # 구역이 없는 세부 묶음
BIG = 10 ** 9

JOIN_RATE = 0.12        # 별점 5 빈칸 가운데 짧은 문장 두 개를 이어 붙이는 비율
JOIN_PART_MAX = 14      # 이어 붙일 문장 하나의 최대 길이
JOIN_TOTAL_MAX = 32
GROW_MAX = 25           # 목표 평점을 맞추려고 후기 수를 늘릴 때의 상한

REVIEWERS = 1000
NICKNAME_RATE = 0.55
SNAP_DAYS = 5           # 같은 사람이 며칠 안에 쓴 후기는 한 날(한 번의 주문)로 모은다
SESSION_MAX = 7         # 한 사람이 하루에 쓰는 후기 수 상한
REVIEWER_MAX = 70       # 한 사람이 쓰는 후기 수 상한
# 로그인할 수 없는 계정으로 둔다. BCrypt 형식이 아니라서 어떤 비밀번호와도 맞지 않는다
NO_LOGIN_HASH = "!bulk-reviewer-no-login"
EMAIL_FORMAT = "bulk-reviewer-{:04d}@bigcart.test"
EMAIL_LIKE = "bulk-reviewer-%@bigcart.test"
PHONE_FORMAT = "010-0000-{:04d}"
PHONE_BASE = 2000       # 다른 시드 계정(0000~0108)과 겹치지 않는 번호대
BATCH = 500

LINE_RE = re.compile(r"^([1-5]{1,5}) (.+)$")
PLACEHOLDER_RE = re.compile(r"\{n(은|이|을|과|으로)?\}")


# ---------------------------------------------------------------------------
# 후기 문장 읽기
# ---------------------------------------------------------------------------

class Line:
    """후기 문장 한 줄. uses 는 지금까지 쓴 횟수, cap 은 쓸 수 있는 횟수(서로 다른 상품 수)."""
    __slots__ = ("ratings", "text", "length", "uses", "cap", "has_name")

    def __init__(self, ratings, text):
        self.ratings = ratings
        self.text = text
        self.has_name = "{n" in text
        self.length = len(PLACEHOLDER_RE.sub("가나다", text))
        self.uses = 0
        self.cap = BIG


def read_blocks(path, errors):
    """'## 머리줄' 로 나뉜 파일을 [(머리줄, [Line], 줄 번호)] 로 읽는다. '#' 으로 시작하는 줄은 설명이다."""
    blocks = []
    name = os.path.basename(path)
    with open(path, encoding="utf-8") as f:
        for no, raw in enumerate(f, 1):
            line = raw.rstrip("\n")
            if not line.strip():
                continue
            if line.startswith("## "):
                blocks.append((line[3:].strip(), [], no))
                continue
            if line.startswith("#"):
                continue
            m = LINE_RE.match(line)
            if not m or not blocks:
                errors.append(f"{name}:{no}: '별점 본문' 형식이 아님: {line[:40]}")
                continue
            text = m.group(2).strip()
            if len(text) > CONTENT_MAX:
                errors.append(f"{name}:{no}: 본문이 {CONTENT_MAX}자를 넘음")
            blocks[-1][1].append(Line(frozenset(int(c) for c in m.group(1)), text))
    return blocks


def read_bank(errors):
    general = collections.OrderedDict()   # 구역 이름 → [Line]
    pools = collections.OrderedDict()     # 묶음 이름 → {"sections": [구역] 또는 None, "lines": [Line], "members": 0}
    products = collections.OrderedDict()  # 상품 ID → {...}

    for path in sorted(glob.glob(os.path.join(BANK, "general*.txt"))):
        for head, lines, no in read_blocks(path, errors):
            general.setdefault(head, []).extend(lines)

    for path in sorted(glob.glob(os.path.join(BANK, "groups_*.txt"))):
        for head, lines, no in read_blocks(path, errors):
            name, _, sections = head.partition(":")
            pool = pools.setdefault(name.strip(), {"sections": None, "lines": [], "members": 0})
            if sections.strip():
                if pool["sections"] is not None:
                    errors.append(f"{os.path.basename(path)}:{no}: 묶음 {name.strip()} 의 구역을 두 번 적음")
                pool["sections"] = sections.split()
            pool["lines"].extend(lines)

    for path in sorted(glob.glob(os.path.join(BANK, "products_*.txt"))):
        where = os.path.basename(path)
        for head, lines, no in read_blocks(path, errors):
            parts = [p.strip() for p in head.split("|")]
            if len(parts) != 5 or not parts[0].isdigit() or not parts[2].isdigit():
                errors.append(f"{where}:{no}: 상품 머리줄 형식이 아님: {head}")
                continue
            pid = int(parts[0])
            if pid in products:
                errors.append(f"{where}:{no}: 상품 {pid} 머리줄이 두 번 나옴")
                continue
            try:
                avg = float(parts[3])
            except ValueError:
                errors.append(f"{where}:{no}: 목표 별점이 숫자가 아님: {parts[3]}")
                continue
            pop = int(parts[2])
            if pop not in POP_RANGE:
                errors.append(f"{where}:{no}: 인기는 1~5 여야 함: {pop}")
                continue
            products[pid] = {"short": parts[1], "pop": pop, "avg": avg, "tokens": parts[4].split(),
                             "lines": lines, "where": f"{where}:{no}"}
    return general, pools, products


def read_catalog():
    """고객에게 보이는 상품만. {상품 ID: {"name", "zone"}}"""
    with open(PRODUCTS, encoding="utf-8-sig", newline="") as f:
        rows = list(csv.DictReader(f))
    out = {}
    for r in rows:
        if r["include"].strip().upper() != "TRUE" or r["category"].strip() in EXCLUDED_CATEGORIES:
            continue
        out[int(r["id"])] = {"name": r["name"].strip(), "zone": r["zone"].strip()}
    return out


# ---------------------------------------------------------------------------
# 상품마다 쓸 수 있는 출처 정하기
# ---------------------------------------------------------------------------

def resolve_sources(pid, product, zone, general, pools, errors):
    """상품 머리줄의 묶음·구역 칸을 읽어 [(출처 이름, 가중치, [Line])] 과 제철 시작일을 돌려준다."""
    simple = {name for name in general if "+" not in name}
    add = set(BASE_SECTIONS)
    if zone in ZONE_SECTION:
        add.add(ZONE_SECTION[zone])
    remove = set()
    picked = []
    from_day = 0
    for tok in product["tokens"]:
        if tok.startswith("from="):
            try:
                month, day = (int(x) for x in tok[5:].split("-"))
                from_day = (datetime.date(YEAR, month, day) - DATE_FROM).days
            except ValueError:
                errors.append(f"{product['where']}: from=MM-DD 형식이 아님: {tok}")
            if not 0 <= from_day < DAYS:
                errors.append(f"{product['where']}: from 날짜가 후기 기간 밖: {tok}")
                from_day = 0
        elif tok.startswith("-"):
            if tok[1:] not in simple:
                errors.append(f"{product['where']}: 모르는 구역을 뺌: {tok}")
            remove.add(tok[1:])
        elif tok in pools:
            if tok not in picked:
                picked.append(tok)
        elif tok in simple:
            add.add(tok)
        else:
            errors.append(f"{product['where']}: 모르는 묶음·구역: {tok}")
    for name in picked:
        for s in pools[name]["sections"] or []:
            if s.lstrip("-") not in simple:
                errors.append(f"묶음 {name}: 모르는 구역: {s}")
            (remove if s.startswith("-") else add).add(s.lstrip("-"))
    sections = add - remove

    sources = []
    for name in picked:
        pool = pools[name]
        sources.append(("묶음:" + name, POOL_WEIGHT if pool["sections"] is not None else SUBPOOL_WEIGHT, pool["lines"]))
    for name, lines in general.items():  # general 은 파일에 적힌 순서라 실행할 때마다 같다
        if "+" in name:
            if all(part in sections for part in name.split("+")):
                sources.append((name, min(0.3, 0.03 * len(lines)), lines))
        elif name in sections:
            sources.append((name, SECTION_WEIGHT[name], lines))
    return sources, picked, from_day


FEE_RE = re.compile(r"수수료|배송비")
FEE_CAP = 12


def general_cap(length, text=""):
    """어느 상품에나 붙는 문장을 몇 개 상품에 쓸지. 짧은 말은 얼마든지 겹쳐도 되지만 긴 문장이 여러 상품에 똑같이 나오면 티가 난다.
    수수료·배송비 얘기는 상품 후기에 너무 자주 나오지 않게 따로 묶는다."""
    if FEE_RE.search(text):
        return FEE_CAP
    if length <= 8:
        return BIG
    if length <= 14:
        return 70
    if length <= 22:
        return 24
    if length <= 30:
        return 9
    return 5


def pool_cap(length, members):
    """종류별 문장을 그 묶음의 상품 몇 개에 쓸지. 형제 상품의 후기 목록이 서로 달라 보이게 긴 문장일수록 적게 쓴다."""
    if members <= 1:
        return 1
    if length <= 10:
        return members
    if length <= 18:
        return max(2, math.ceil(members * 0.55))
    if length <= 28:
        return max(2, math.ceil(members * 0.35))
    return max(1, math.ceil(members * 0.25))


def general_weight(length):
    """실제 후기 목록처럼 짧은 말이 더 자주 나오게 한다."""
    if length <= 6:
        return 2.6
    if length <= 10:
        return 2.0
    if length <= 16:
        return 1.4
    if length <= 24:
        return 1.0
    return 0.75


# ---------------------------------------------------------------------------
# 문장 다듬기: 상품 이름 넣기, 계절, 글쓴이 조건
# ---------------------------------------------------------------------------

def has_final_consonant(ch):
    return (ord(ch) - 0xAC00) % 28 != 0


def render(text, short):
    """{n} 자리에 상품의 짧은 이름을 넣는다. {n은} {n이} {n을} {n과} {n으로} 는 받침에 맞는 조사를 붙인다."""
    last = short[-1]
    final = has_final_consonant(last)
    rieul = (ord(last) - 0xAC00) % 28 == 8

    def repl(m):
        josa = m.group(1)
        if josa is None:
            return short
        if josa == "은":
            return short + ("은" if final else "는")
        if josa == "이":
            return short + ("이" if final else "가")
        if josa == "을":
            return short + ("을" if final else "를")
        if josa == "과":
            return short + ("과" if final else "와")
        return short + ("으로" if final and not rieul else "로")

    return PLACEHOLDER_RE.sub(repl, text)


def day_index(month, day):
    return (datetime.date(YEAR, month, day) - DATE_FROM).days


# 문장에 계절이 드러나면 그 계절에 쓴 후기로 만든다. 위에서부터 처음 맞는 규칙을 쓴다. None 은 날짜를 묶지 않는다는 뜻
SEASON_RULES = [
    (r"겨울.*여름|여름.*겨울|명절 선물세트로 받던|이불 빨래", None),
    (r"명절 전에|명절 음식 준비|차례상", ((9, 8), (9, 24))),
    (r"명절에 .*(대신했어요|구웠어요)|명절 음식 싸", ((9, 26), (10, 18))),
    (r"명절|추석", ((9, 1), (10, 20))),
    (r"여름 내내", ((8, 10), (9, 30))),
    (r"여름|빙수|수박|더워|더운|더위|폭염|열대야", ((7, 1), (9, 5))),
    (r"장마", ((7, 1), (8, 20))),
    (r"냉모밀|냉국|콩국수|물회|냉우동|냉샤브|냉파스타", ((7, 1), (9, 20))),
    (r"김장", ((11, 5), (12, 21))),
    (r"올해 첫 딸기", ((11, 20), (12, 10))),
    (r"군고구마", ((10, 10), (12, 21))),
    (r"겨울|추운 날|추워|이불 덮고|과메기|매생이|붕어빵|호빵|핫초코", ((11, 20), (12, 21))),
    (r"봄까지", ((11, 1), (12, 21))),
    (r"크리스마스|연말|송년", ((12, 5), (12, 21))),
    (r"환절기", ((9, 10), (11, 20))),
    (r"감기", ((10, 1), (12, 21))),
    (r"가을", ((9, 15), (11, 15))),
    (r"햇사과|햇배", ((8, 20), (10, 31))),
    (r"소풍", ((9, 5), (11, 5))),
]
SEASON_RULES = [(re.compile(p), r and (day_index(*r[0]), day_index(*r[1]))) for p, r in SEASON_RULES]
# 규칙이 놓친 계절 표현이 없는지 사람이 볼 때 쓰는 넓은 목록
SEASON_HINT = re.compile(r"여름|겨울|가을|봄|장마|추석|명절|설날|차례|김장|크리스마스|연말|새해|빙수|더워|더운|더위|추워|추운|추위|"
                         r"수박|환절기|휴가|방학|소풍|복날|한파|폭염|감기|이불|올해|햇사과|햇배|과메기|매생이|냉모밀|냉국|물회")

_season_cache = {}


def season_range(text):
    """(시작 날, 끝 날) 또는 None. 날은 DATE_FROM 부터 센 번호다."""
    if text not in _season_cache:
        found = None
        for pattern, days in SEASON_RULES:
            if pattern.search(text):
                found = days
                break
        _season_cache[text] = found
    return _season_cache[text]


# 문장에 드러난 글쓴이 사정. 성별과 생활 형태는 위에서부터 처음 맞는 규칙이 정한다
KIDS = (r"아이(?!스|보리|디|템|돌|쇼|러니|콘)|아기(?!자기)|애들|애기|우리 애|애가 |애 데리고|애를 |애한테|애도 |"
        r"어린이집(?!에서 쓰)|유치원|이유식|유아식|초등|학원|놀이터|등원|하원|육아|키즈")
PERSON_RULES = [
    # (정규식, 성별, 생활 형태)
    (r"손주|손자|손녀|사위|며느리|(자취하는|혼자 사는|시집간|장가간) (아들|딸)", None, ("senior",)),
    (r"임신|임산부|출산|수유", "F", ("couple", "parent")),
    (KIDS, None, ("parent",)),
    (r"(?<!받)아들|딸(이|은|도|한테|내미|아이| |들)", None, ("parent", "senior")),
    (r"시어머니|시댁|시부모|친정", "F", ("couple", "parent")),
    (r"남편|신랑", "F", ("couple", "parent", "senior")),
    (r"장모|처가", "M", ("couple", "parent")),
    (r"와이프|아내|집사람|마누라", "M", ("couple", "parent", "senior")),
    (r"남자친구|남친", "F", ("single",)),
    (r"여자친구|여친", "M", ("single",)),
    (r"신혼", None, ("couple",)),
    (r"맞벌이", None, ("couple", "parent")),
    (r"결혼기념일", None, ("couple", "parent", "senior")),
    (r"자취생|자취방|자취 (요리|시작|\d)|원룸(?! 건물)|혼자 (살아|사니|살면|사는)|혼밥|1인 가구", None, ("single",)),
    (r"식구|\d인 가족", None, ("parent", "senior")),
    (r"가족", None, ("couple", "parent", "senior")),
    (r"둘이 사는|둘이 먹기|둘이서|둘이 배부르게", None, ("couple", "senior")),
    (r"혼자 먹기|혼자서는|혼자 마시기|혼자 한 판|혼자 다 먹|혼자 밥", None, ("single", "couple")),
    (r"부모님|엄마|어머님|어머니|아버지|아빠|할머니|할아버지", None, ("single", "couple", "parent")),
    (r"언니|오빠", "F", None),
    (r"누나|형님|형이 |형한테", "M", None),
]
PERSON_RULES = [(re.compile(p), g, lives) for p, g, lives in PERSON_RULES]
# 가게를 하는 사람만 쓸 문장. "*" 는 업종을 가리지 않는다
BIZ_RULES = [
    ("어린이집", r"어린이집에서 쓰"),
    ("숙박", r"펜션 ?(하는|운영)|원룸 건물|게스트하우스"),
    ("카페", r"카페 ?(하는|운영)|(빙수|브런치) 가게 ?(하는|운영)"),
    ("빵집", r"빵집 ?(하는|운영)"),
    ("반찬", r"반찬가게 ?(하는|운영)|반찬가게에서 써"),
    ("분식", r"분식집 ?(하는|운영)|분식집에서 써|(토스트|핫도그|샌드위치) 가게 ?(하는|운영)|샌드위치 가게에서"),
    ("식당", r"식당 ?(하는|운영)|(?<!교회 )식당에서 (써|쓰기)|식당 (화장실|주방)"),
    ("*", r"가게에서|가게에 (오시는|두고)|가게 (손님|정수기|주방|스티커)|가게 ?(하는|운영)|매장에서 쓰|손님용으로|손님 포장"),
]
BIZ_RULES = [(biz, re.compile(p)) for biz, p in BIZ_RULES]
BIZ_TYPES = ("식당", "카페", "분식", "반찬", "빵집", "숙박", "어린이집")
WORK_RE = re.compile(r"회사|탕비실|출근|퇴근|야근|직장|재택")
OFFICE_RE = re.compile(r"사무실|직원들")
FAMILY_WORK_RE = re.compile(r"(남편|신랑|와이프|아내|아들|딸|아이)[이가은는도]? ?(출근|퇴근|회사|야근)")
CAMP_RE = re.compile(r"캠핑|차박|불멍")
FIT_RE = re.compile(r"헬스|운동|식단|벌크|단백질|다이어트|프로틴|근육|러닝|오운완|체지방")

Req = collections.namedtuple("Req", "gender lives need biz soft")
_req_cache = {}


def text_req(text):
    """이 문장을 쓸 수 있는 글쓴이 조건."""
    if text in _req_cache:
        return _req_cache[text]
    gender = lives = None
    for pattern, g, ls in PERSON_RULES:
        if (gender is None and g) or (lives is None and ls):
            if pattern.search(text):
                gender = gender or g
                lives = lives or ls
    biz = None
    for name, pattern in BIZ_RULES:
        if pattern.search(text):
            biz = name
            break
    need = None
    if not FAMILY_WORK_RE.search(text):
        if WORK_RE.search(text):
            need = ("office",)
        elif OFFICE_RE.search(text):
            need = ("office", "owner")
    soft = tuple(flag for flag, pattern in (("camper", CAMP_RE), ("fitness", FIT_RE)) if pattern.search(text))
    req = Req(gender, lives, need, biz, soft)
    _req_cache[text] = req
    return req


def req_conflict(a, b):
    """두 문장을 한 사람이 이어 쓸 수 없으면 True."""
    if a.gender and b.gender and a.gender != b.gender:
        return True
    if a.lives and b.lives and not set(a.lives) & set(b.lives):
        return True
    if a.biz and b.biz and "*" not in (a.biz, b.biz) and a.biz != b.biz:
        return True
    return False


# 이어 붙일 두 문장이 같은 얘기를 두 번 하지 않게 하는 주제 표시
TOPIC_RULES = [
    ("재구매", r"재구매|번째|또 (샀|주문|살|시킬|사)|재주문|계속 (사|삽)|정착|늘 (사|먹)|항상 사|이것만|떨어지|미리 (주문|시켰)"),
    ("구매", r"샀|삽니|사요|주문|구매|시켰|시켜|담았"),
    ("처음", r"처음|첫 (구매|주문)"),
    ("배송", r"배송|도착|왔어요|왔네요|왔습니다|받았|쇼퍼|문 앞|당일|빨리|빠르|빨라"),
    ("가격", r"가성비|가격|싸|저렴|단가|착해"),
    ("맛", r"맛"),
    ("양", r"양 |양이|양도|많"),
    ("추천", r"추천|강추"),
    ("가족", r"남편|와이프|아내|아이|애들|부모님|엄마|식구|가족|신랑|어머님|아버지|할머니"),
    ("만족", r"만족|좋아|좋습|좋네|조아|굿|굳|최고|짱|쵝오|👍"),
    ("믿음", r"믿고|역시|후기|평 좋"),
    ("매장", r"코스트코|매장|회원|시식"),
    ("보관", r"냉동|냉장|얼|녹"),
]
TOPIC_RULES = [(name, re.compile(p)) for name, p in TOPIC_RULES]
WORD_RE = re.compile(r"[가-힣A-Za-z0-9]{2,}")
_topic_cache = {}


def topics(text):
    if text not in _topic_cache:
        _topic_cache[text] = frozenset(name for name, pattern in TOPIC_RULES if pattern.search(text))
    return _topic_cache[text]


def joinable(a, b):
    """짧은 문장 a, b 를 한 후기로 이어도 어색하지 않은가."""
    if a[:2] == b[:2] or len(a) + len(b) + 2 > JOIN_TOTAL_MAX:
        return False
    ta, tb = topics(a), topics(b)
    if ta & tb or ("재구매" in ta | tb and "처음" in ta | tb):
        return False
    if set(WORD_RE.findall(a)) & set(WORD_RE.findall(b)):
        return False
    return not req_conflict(text_req(a), text_req(b))


def is_hangul(ch):
    return "가" <= ch <= "힣"


def join_texts(a, b, rng):
    glue = " "
    if is_hangul(a[-1]):
        glue = rng.choices((" ", ". ", "! ", "~ "), (55, 20, 12, 13))[0]
    return a + glue + b


# ---------------------------------------------------------------------------
# 가상 작성자
# ---------------------------------------------------------------------------

SURNAMES = ("김:215 이:147 박:84 최:47 정:43 강:24 조:21 윤:21 장:20 임:17 한:15 오:15 서:15 신:15 권:14 황:14 안:14 송:14 "
            "전:11 홍:11 유:10 고:9 문:9 양:9 손:9 배:8 백:8 허:7 류:6 남:6 심:5 노:5 하:5 곽:4 성:4 차:4 주:4 우:4 구:4 "
            "민:3 진:3 지:3 엄:3 채:3 원:3 천:2 방:2 공:2 현:2 함:2 변:2 염:1 여:1 추:1 도:1 석:1 선:1 설:1 마:1 길:1 "
            "연:1 표:1 명:1 기:1 반:1 왕:1 금:1 옥:1 육:1 인:1 맹:1 제:1 모:1 탁:1 국:1")
GIVEN = {
    ("F", "young"): ("지은 수진 민지 지현 은지 혜진 유진 지영 수빈 예진 소연 지혜 은영 현정 미진 보람 아름 다은 서연 지원 "
                     "하나 유리 수연 민정 혜원 주희 선영 나연 소희 지수 은정 미영 현주 정은 슬기 가영 예지 수정 윤아 채원 "
                     "다혜 은비 세영 혜인 지민 소영 연주 경민 태희 보영 유나 서윤 하은 민서 예린 수아 지유 채은 윤서 다인"),
    ("M", "young"): ("민수 지훈 성민 현우 준호 동현 상훈 재현 승현 영민 태현 진우 정훈 민호 준영 성훈 우진 지환 건우 재영 "
                     "동욱 상민 현준 태윤 승우 민석 종현 석진 용준 대현 재민 수호 진혁 기현 세훈 영호 정민 형준 인호 준혁 "
                     "시우 도윤 주원 하준 서진 은우 지호 선우 연우 민준 유준 정우 승민 준서 현서 동하 태민 규현 성진 원준"),
    ("F", "senior"): ("영숙 정희 순자 미경 경숙 영희 명숙 정숙 옥순 춘자 금순 혜숙 은숙 미숙 현숙 순옥 정자 영자 복희 경희 "
                      "미란 선희 인숙 명희 정순 말순 영순 순희 경자 미자 정애 영애 숙희 옥자 길순 은희 경애 명자 순덕 귀순"),
    ("M", "senior"): ("영수 성호 정호 광수 영철 상철 종수 병철 기영 재석 용수 동수 진호 창수 명수 경호 태식 영식 정식 상호 "
                      "만수 철수 봉수 덕수 영길 종철 병수 기철 동철 상수 영호 재철 성수 광호 종호 정수 태수 문수 인수 용철"),
}
EXCLUDED_NAMES = {"홍길동"}

# 후기 끝에 붙는 버릇 (가중치)
STYLES = (("plain", 56), ("period", 12), ("tilde", 9), ("exclaim", 8), ("laugh", 7), ("caret", 4), ("cry", 4))
# 글을 올리는 시각 (0~23시 가중치). 점심과 저녁에 몰린다
HOUR_WEIGHT = (2, 1, 0.5, 0.3, 0.2, 0.3, 1, 2.5, 4, 5, 5.5, 5.5, 7, 6.5, 5, 5, 5, 5, 6, 7, 8.5, 9.5, 9, 6)


class Reviewer:
    __slots__ = ("no", "gender", "life", "flags", "biz", "weight", "verbosity", "harsh", "style",
                 "joined", "name", "nickname", "days", "last_time", "day_count", "count")


def weighted(rng, pairs):
    return rng.choices([p[0] for p in pairs], [p[1] for p in pairs])[0]


def build_reviewers(rng):
    surnames = [(s.split(":")[0], int(s.split(":")[1])) for s in SURNAMES.split()]
    reviewers = []
    names_used = collections.Counter()
    for no in range(1, REVIEWERS + 1):
        r = Reviewer()
        r.no = no
        r.life = weighted(rng, (("parent", 44), ("couple", 18), ("single", 22), ("senior", 16)))
        female = {"parent": 0.68, "couple": 0.6, "single": 0.5, "senior": 0.6}[r.life]
        r.gender = "F" if rng.random() < female else "M"
        flags = set()
        if rng.random() < {"parent": 0.4, "couple": 0.6, "single": 0.6, "senior": 0.0}[r.life]:
            flags.add("office")
        if rng.random() < {"parent": 0.15, "couple": 0.15, "single": 0.08, "senior": 0.08}[r.life]:
            flags.add("camper")
        if rng.random() < {"parent": 0.1, "couple": 0.18, "single": 0.25, "senior": 0.08}[r.life]:
            flags.add("fitness")
        r.biz = None
        if rng.random() < {"parent": 0.07, "couple": 0.06, "single": 0.03, "senior": 0.08}[r.life]:
            flags.add("owner")
            flags.discard("office")
        r.flags = frozenset(flags)
        r.weight = rng.lognormvariate(0, 0.85)  # 후기를 많이 쓰는 사람은 소수다
        r.verbosity = weighted(rng, (("terse", 30), ("normal", 50), ("verbose", 20)))
        r.harsh = rng.random() < 0.12
        r.style = weighted(rng, STYLES)
        # 가입한 날. 10명 중 4명은 기간이 시작하기 전에 가입했고 나머지는 11월까지 고르게 늘어난다
        if rng.random() < 0.4:
            r.joined = -rng.randint(1, 20)
        else:
            r.joined = rng.randint(0, day_index(11, 30))
        cohort = "senior" if r.life == "senior" else "young"
        while True:
            name = weighted(rng, surnames) + rng.choice(GIVEN[(r.gender, cohort)].split())
            if name not in EXCLUDED_NAMES and names_used[name] < 2:
                break
        names_used[name] += 1
        r.name = name
        r.nickname = None
        r.days = []
        r.last_time = {}
        r.day_count = collections.Counter()
        r.count = 0
        reviewers.append(r)

    # 업종은 고르게 돌려 가며 붙여서 업종마다 두 명 이상 있게 한다
    cycle = ("식당", "카페", "분식", "식당", "카페", "반찬", "빵집", "식당", "분식", "숙박", "어린이집", "카페", "식당", "분식",
             "반찬", "빵집", "숙박", "어린이집")
    owners = [r for r in reviewers if "owner" in r.flags]
    for i, r in enumerate(owners):
        r.biz = cycle[i % len(cycle)]
    return reviewers


NICK_RULES = {
    "any": lambda r: True,
    "f": lambda r: r.gender == "F",
    "m": lambda r: r.gender == "M",
    "wife": lambda r: r.gender == "F" and r.life != "single",
    "husband": lambda r: r.gender == "M" and r.life != "single",
    "mom": lambda r: r.gender == "F" and r.life == "parent",
    "dad": lambda r: r.gender == "M" and r.life == "parent",
    "single": lambda r: r.life == "single",
    "student": lambda r: r.life == "single" and "office" not in r.flags and "owner" not in r.flags,
    "couple_f": lambda r: r.gender == "F" and r.life == "couple",
    "couple_m": lambda r: r.gender == "M" and r.life == "couple",
    "senior_f": lambda r: r.gender == "F" and r.life == "senior",
    "senior_m": lambda r: r.gender == "M" and r.life == "senior",
    "camper": lambda r: "camper" in r.flags,
    "fitness": lambda r: "fitness" in r.flags,
    "office": lambda r: "office" in r.flags,
    "owner": lambda r: "owner" in r.flags,
}
# 닉네임 구역을 고를 때의 가중치. 그 사람만 쓸 수 있는 구역일수록 먼저 쓴다
NICK_WEIGHT = {"any": 2.5, "f": 1.2, "m": 1.2}
NICK_DEFAULT_WEIGHT = 3.0


def read_nicknames(errors):
    sections = collections.OrderedDict()
    seen = {}
    path = os.path.join(BANK, "nicknames.txt")
    cur = None
    with open(path, encoding="utf-8") as f:
        for no, raw in enumerate(f, 1):
            line = raw.strip()
            if not line or (line.startswith("#") and not line.startswith("## ")):
                continue
            if line.startswith("## "):
                cur = line[3:].strip()
                if cur not in NICK_RULES and not (cur.startswith("owner_") and cur[6:] in BIZ_TYPES):
                    errors.append(f"nicknames.txt:{no}: 모르는 구역: {cur}")
                sections.setdefault(cur, [])
                continue
            if cur is None:
                errors.append(f"nicknames.txt:{no}: 구역 머리줄 앞에 닉네임이 있음")
                continue
            if not NICKNAME_MIN <= len(line) <= NICKNAME_MAX:
                errors.append(f"nicknames.txt:{no}: 닉네임은 {NICKNAME_MIN}~{NICKNAME_MAX}자: {line}")
            key = line.casefold()  # users.nickname 은 대소문자를 가리지 않는 UNIQUE 다
            if key in seen:
                errors.append(f"nicknames.txt:{no}: 닉네임 중복: {line} (줄 {seen[key]})")
            seen[key] = no
            sections[cur].append(line)
    return sections


def assign_nicknames(reviewers, sections, rng):
    pools = {name: rng.sample(names, len(names)) for name, names in sections.items()}
    order = rng.sample(reviewers, len(reviewers))
    for r in order:
        if rng.random() >= NICKNAME_RATE:
            continue
        fits = []
        for name in sections:
            if not pools[name]:
                continue
            if name.startswith("owner_"):
                ok = r.biz == name[6:]
            else:
                ok = NICK_RULES[name](r)
            if ok:
                fits.append((name, NICK_WEIGHT.get(name, NICK_DEFAULT_WEIGHT)))
        if fits:
            r.nickname = pools[weighted(rng, fits)].pop()


LEN_FACTOR = {"terse": (2.2, 0.9, 0.35), "normal": (1.0, 1.0, 1.0), "verbose": (0.4, 1.1, 2.4)}


def fits(r, req):
    if req.gender and r.gender != req.gender:
        return False
    if req.lives and r.life not in req.lives:
        return False
    if req.biz and (r.biz is None or (req.biz != "*" and r.biz != req.biz)):
        return False
    if req.need and not any(flag in r.flags for flag in req.need):
        return False
    return True


class ReviewerPicker:
    """문장의 조건에 맞는 작성자를 활동량에 비례해 고른다. 같은 조건은 누적 가중치를 만들어 두고 다시 쓴다."""

    def __init__(self, reviewers):
        self.reviewers = reviewers
        self.cache = {}
        self.relaxed = 0

    def _table(self, req, len_class, low):
        key = (req, len_class, low)
        if key not in self.cache:
            idx, cum, total = [], [], 0.0
            for i, r in enumerate(self.reviewers):
                if not fits(r, req):
                    continue
                w = r.weight * LEN_FACTOR[r.verbosity][len_class]
                if low and r.harsh:
                    w *= 3.0
                for flag in req.soft:
                    if flag in r.flags:
                        w *= 5.0
                total += w
                idx.append(i)
                cum.append(total)
            self.cache[key] = (idx, cum, total)
        return self.cache[key]

    def pick(self, rng, text, rating, day, used):
        req = text_req(text)
        len_class = 0 if len(text) <= 10 else (1 if len(text) <= 28 else 2)
        idx, cum, total = self._table(req, len_class, rating <= 3)
        if idx:
            for _ in range(40):
                r = self.reviewers[idx[bisect.bisect_left(cum, rng.random() * total)]]
                if r.no not in used and r.joined < day and r.count < REVIEWER_MAX:
                    return r
            # 표본이 계속 빗나가면 남은 사람을 다 훑는다. 먼저 가입일까지 지키고, 없으면 가입일은 봐준다
            for check_joined in (True, False):
                rest = [self.reviewers[i] for i in idx
                        if self.reviewers[i].no not in used and self.reviewers[i].count < REVIEWER_MAX
                        and (not check_joined or self.reviewers[i].joined < day)]
                if rest:
                    return rng.choices(rest, [r.weight for r in rest])[0]
        self.relaxed += 1
        rest = [r for r in self.reviewers if r.no not in used and r.count < REVIEWER_MAX]
        return rng.choices(rest, [r.weight for r in rest])[0]


def apply_style(text, style, rating, rng):
    """글쓴이의 말버릇을 끝에 붙인다. 한글로 끝나는 문장에만, 그리고 매번은 아니다."""
    if style == "plain" or not is_hangul(text[-1]):
        return text
    if style == "period":
        return text + "." if rng.random() < 0.75 else text
    if rng.random() >= 0.6:
        return text
    if rating >= 4:
        if style == "tilde":
            return text + "~"
        if style == "exclaim":
            return text + ("!!" if rng.random() < 0.2 else "!")
        if style == "laugh":
            return text + " ㅎㅎ"
        if style == "caret" and rating == 5:
            return text + " ^^"
        return text
    if style in ("cry", "laugh"):
        return text + " ㅠㅠ"
    if style in ("tilde", "caret"):
        return text + ".."
    return text


# ---------------------------------------------------------------------------
# 별점 나누기
# ---------------------------------------------------------------------------

def rating_shares(avg):
    anchors = RATING_ANCHORS
    if avg >= anchors[0][0]:
        return anchors[0][1]
    if avg <= anchors[-1][0]:
        return anchors[-1][1]
    for (hi_avg, hi), (lo_avg, lo) in zip(anchors, anchors[1:]):
        if lo_avg <= avg <= hi_avg:
            t = (avg - lo_avg) / (hi_avg - lo_avg)
            return tuple(l + (h - l) * t for h, l in zip(hi, lo))
    raise AssertionError(avg)


def shown_avg(counts):
    """별점 수 [1점, .., 5점] 의 평균을 MySQL ROUND(AVG(rating), 1) 처럼 소수 첫째 자리로 반올림한다."""
    n = sum(counts)
    total = sum((i + 1) * c for i, c in enumerate(counts))
    return math.floor(total * 10 / n + 0.5) / 10


def allocate_ratings(n, avg, fixed):
    """후기 n 개의 별점을 정한다. fixed 는 고유 문장들이 받을 수 있는 별점 집합 목록이다.
    돌려주는 값: (고유 문장마다의 별점, 남은 빈칸의 별점 수 [1점, .., 5점])"""
    shares = rating_shares(avg)
    raw = [s * n / 100 for s in shares]
    target = [int(x) for x in raw]
    for i in sorted(range(5), key=lambda i: (raw[i] - target[i], i), reverse=True)[:n - sum(target)]:
        target[i] += 1

    remain = target[:]
    fixed_ratings = [0] * len(fixed)
    for i in sorted(range(len(fixed)), key=lambda i: (len(fixed[i]), i)):
        rating = max(sorted(fixed[i]), key=lambda r: (remain[r - 1], r))
        fixed_ratings[i] = rating
        remain[rating - 1] -= 1
    free = [max(0, x) for x in remain]
    have = [target[i] - remain[i] for i in range(5)]  # 고유 문장이 차지한 수

    def mean(counts):
        return sum((i + 1) * (counts[i] + have[i]) for i in range(5)) / (sum(counts) + len(fixed))

    # 고유 문장이 어떤 별점의 몫보다 많으면 그만큼 다른 별점의 빈칸을 줄인다. 평균이 목표에 가장 가까워지는 칸부터 뺀다
    while sum(free) + len(fixed) > n:
        best = None
        for i in range(5):
            if free[i]:
                free[i] -= 1
                gap = abs(mean(free) - avg)
                free[i] += 1
                if best is None or gap < best[0]:
                    best = (gap, i)
        free[best[1]] -= 1
    # 평균을 목표에 가깝게: 빈칸을 한 칸씩 올리거나 내린다
    for _ in range(4 * n):
        gap = mean(free) - avg
        if abs(gap) <= 0.03:
            break
        moved = False
        order = (3, 2, 1, 0) if gap < 0 else (4, 3, 2, 1)
        for i in order:
            src, dst = (i, i + 1) if gap < 0 else (i, i - 1)
            if free[src]:
                free[src] -= 1
                free[dst] += 1
                if abs(mean(free) - avg) < abs(gap):
                    moved = True
                else:
                    free[src] += 1
                    free[dst] -= 1
                break
        if not moved:
            break
    return fixed_ratings, free


# ---------------------------------------------------------------------------
# 날짜
# ---------------------------------------------------------------------------

def build_day_weights():
    """날마다의 후기 비중. 서비스가 커지면서 뒤로 갈수록 늘고 주말이 조금 많다. 누적합을 돌려준다."""
    prefix = [0.0]
    for d in range(DAYS):
        date = DATE_FROM + datetime.timedelta(days=d)
        w = 0.45 + 1.1 * d / (DAYS - 1)
        w *= {5: 1.15, 6: 1.15, 0: 1.05}.get(date.weekday(), 1.0)
        prefix.append(prefix[-1] + w)
    return prefix


def sample_day(prefix, lo, hi, u):
    """lo~hi 날 사이에서 비중에 따라 하루를 고른다. u 는 0 이상 1 미만."""
    target = prefix[lo] + u * (prefix[hi + 1] - prefix[lo])
    return min(hi, max(lo, bisect.bisect_right(prefix, target) - 1))


# ---------------------------------------------------------------------------
# 상품 하나의 후기 만들기
# ---------------------------------------------------------------------------

class Stats:
    def __init__(self):
        self.kind = collections.Counter()
        self.source = collections.Counter()
        self.shortage = collections.Counter()
        self.season_clash = []
        self.grown = []
        self.avg_miss = []


def weighted_order(rng, sources):
    """출처를 가중치에 비례한 확률로 줄 세운다."""
    keyed = [(rng.random() ** (1.0 / w), i) for i, (name, w, lines) in enumerate(sources)]
    return [sources[i] for key, i in sorted(keyed, reverse=True)]


def build_product(pid, product, sources, from_day, rng, prefix, picker, stats):
    short = product["short"]
    fixed = product["lines"]
    n = rng.randint(*POP_RANGE[product["pop"]])
    first_n = n = max(n, len(fixed))
    while True:
        fixed_ratings, free = allocate_ratings(n, product["avg"], [l.ratings for l in fixed])
        counts = [free[i] + fixed_ratings.count(i + 1) for i in range(5)]
        if abs(shown_avg(counts) - product["avg"]) < 0.001 or n >= first_n + GROW_MAX:
            break
        n += 1
    if n != first_n:
        stats.grown.append((pid, first_n, n))

    items = []          # [본문, 별점, 종류]
    texts = set()
    used_lines = set()  # id(Line)
    prefix_count = collections.Counter()
    prefix_limit = max(2, n // 25)

    def take(text):
        texts.add(text)
        prefix_count[text[:2]] += 1

    for line, rating in zip(fixed, fixed_ratings):
        text = render(line.text, short)
        if text in texts:
            raise ValueError(f"상품 {pid}: 고유 문장이 겹침: {text}")
        take(text)
        items.append([text, rating, "고유"])

    def candidates(lines, rating, short_only):
        out, weights = [], []
        for line in lines:
            if rating not in line.ratings or line.uses >= line.cap or id(line) in used_lines:
                continue
            if short_only and (line.length > JOIN_PART_MAX or len(line.ratings) > 1):
                continue
            text = render(line.text, short) if line.has_name else line.text
            if text in texts or prefix_count[text[:2]] >= prefix_limit:
                continue
            left = 1.0 if line.cap >= BIG else 1.0 - line.uses / line.cap
            out.append((line, text))
            weights.append(left * line_weight[id(line)])
        return out, weights

    def pick_one(rating, short_only=False, skip=None):
        for name, w, lines in weighted_order(rng, sources):
            if name == skip:
                continue
            out, weights = candidates(lines, rating, short_only)
            if out:
                line, text = rng.choices(out, weights)[0]
                return name, line, text
        return None

    def commit(name, line, text):
        line.uses += 1
        used_lines.add(id(line))
        stats.source[name.split(":")[0]] += 1

    slots = [r for r in range(1, 6) for _ in range(free[r - 1])]
    rng.shuffle(slots)
    for rating in slots:
        done = False
        if rating == 5 and n >= 15 and rng.random() < JOIN_RATE:
            for _ in range(5):
                a = pick_one(5, short_only=True)
                b = a and pick_one(5, short_only=True, skip=a[0])
                if not b:
                    break
                if b[1] is a[1] or not joinable(a[2], b[2]):
                    continue
                text = join_texts(a[2], b[2], rng)
                if text in texts:
                    continue
                commit(*a)
                commit(*b)
                take(text)
                items.append([text, 5, "이음"])
                done = True
                break
        if done:
            continue
        got = pick_one(rating)
        if got is None:
            stats.shortage[pid] += 1
            continue
        name, line, text = got
        commit(name, line, text)
        take(text)
        items.append([text, rating, "묶음" if name.startswith("묶음:") else "일반"])

    # 날짜: 고유 문장과 나머지를 따로 기간에 고르게 펼친다(최신 목록에 고유 문장이 빠지지 않게)
    for kind_set in (("고유",), ("묶음", "일반", "이음")):
        group = [it for it in items if it[2] in kind_set]
        rng.shuffle(group)
        for i, it in enumerate(group):
            lo, hi = from_day, DAYS - 1
            season = season_range(it[0])
            if season:
                s_lo, s_hi = max(lo, season[0]), min(hi, season[1])
                if s_lo <= s_hi:
                    lo, hi = s_lo, s_hi
                else:
                    stats.season_clash.append((pid, it[0]))
            day = sample_day(prefix, lo, hi, (i + rng.random()) / len(group))
            it.extend([day, lo, hi])

    # 작성자와 시각
    rows = []
    used_reviewers = set()
    order = list(range(len(items)))
    rng.shuffle(order)
    for i in order:
        text, rating, kind, day, lo, hi = items[i]
        r = picker.pick(rng, text, rating, day, used_reviewers)
        used_reviewers.add(r.no)
        r.count += 1
        if r.joined >= day:  # 조건에 맞는 사람이 모자라 가입 전 날짜가 걸렸으면 가입일을 앞당긴다
            r.joined = day - rng.randint(1, 10)
        # 그 사람이 며칠 안에 쓴 후기가 있으면 같은 날로 모은다
        days = r.days
        j = bisect.bisect_left(days, day)
        near = [d for d in days[max(0, j - 1):j + 1]
                if abs(d - day) <= SNAP_DAYS and lo <= d <= hi and r.day_count[d] < SESSION_MAX]
        if near:
            day = min(near, key=lambda d: (abs(d - day), d))
        elif r.day_count[day] == 0:
            bisect.insort(days, day)
        r.day_count[day] += 1
        if day in r.last_time:
            second = r.last_time[day] + rng.randint(35, 240)
        else:
            hour = rng.choices(range(24), HOUR_WEIGHT)[0]
            second = hour * 3600 + rng.randint(0, 3599 if hour < 23 else 1200)
        second = min(second, 86399)
        r.last_time[day] = second
        styled = apply_style(text, r.style, rating, rng)
        if styled != text and styled in texts:
            styled = text
        texts.add(styled)
        created = datetime.datetime.combine(DATE_FROM, datetime.time()) + datetime.timedelta(days=day, seconds=second)
        rows.append({"pid": pid, "reviewer": r, "rating": rating, "content": styled, "created": created, "kind": kind})
        stats.kind[kind] += 1

    counts = [sum(1 for row in rows if row["rating"] == rating) for rating in range(1, 6)]
    if abs(shown_avg(counts) - product["avg"]) > 0.001:
        stats.avg_miss.append((pid, product["avg"], shown_avg(counts), len(rows)))
    return rows


line_weight = {}  # id(Line) → 고를 때의 기본 가중치


# ---------------------------------------------------------------------------
# SQL
# ---------------------------------------------------------------------------

def sql_str(s):
    if s is None:
        return "NULL"
    return "'" + s.replace("\\", "\\\\").replace("'", "''") + "'"


def build_sql(reviewers, rows, product_count, kept=()):
    active = [r for r in reviewers if r.count]
    base = datetime.datetime.combine(DATE_FROM, datetime.time())
    lines = [
        "-- =====================================================================",
        "-- 시연용 대량 후기 (is_seed = TRUE). scripts/seed/build_demo_reviews.py 가 만든 파일이라 직접 고치지 않는다.",
        f"-- 가상 작성자 {len(active)}명, 상품 {product_count}개에 후기 {len(rows)}개. 문장은 scripts/seed/review_bank 에 있다.",
        "-- 실행(VM): docker compose -f compose.prod.yaml --env-file /srv/bigcart/.env exec -T mysql \\",
        "--             sh -c 'mysql -uroot -p\"$MYSQL_ROOT_PASSWORD\" bigcart' < db-demo/reviews.sql",
        "-- 여러 번 실행해도 결과가 같다: 전에 이 파일로 넣은 후기를 지우고 다시 넣는다.",
        "-- 04_seed_review.sql 의 후기와 실제 고객이 쓴 후기는 건드리지 않는다. 상품의 후기 수와 평점은 전체 후기로 다시 계산한다.",
        f"-- 작성자 계정은 이메일이 {EMAIL_LIKE.replace('%', 'NNNN')} 이고 로그인할 수 없다(비밀번호 해시 자리에 BCrypt 가 아닌 값).",
        "-- AI 요약은 여기서 만들지 않는다. 상품 상세를 열면 서버가 후기 수가 늘어난 것을 보고 스스로 다시 만든다.",
        "-- 되돌리기: 아래 DELETE 문(전에 넣은 후기 지우기)과 맨 아래 UPDATE 문(후기 수·평점 다시 계산)만 실행한다.",
    ]
    if kept:
        lines.append("-- 후기를 붙이지 않은 상품: " + ", ".join(kept) + " (시드 후기 수에 맞춘 시연용. 생성할 때 --all 을 주면 붙인다)")
    lines += [
        "-- =====================================================================",
        "",
        "SET NAMES utf8mb4;",
        "",
        "START TRANSACTION;",
        "",
        "DROP TEMPORARY TABLE IF EXISTS tmp_bulk_reviewer;",
        "CREATE TEMPORARY TABLE tmp_bulk_reviewer (",
        "  no         INT          NOT NULL PRIMARY KEY,",
        "  email      VARCHAR(100) NOT NULL,",
        "  name       VARCHAR(50)  NOT NULL,",
        "  nickname   VARCHAR(20)  NULL,",
        "  phone      VARCHAR(20)  NOT NULL,",
        "  created_at DATETIME     NOT NULL",
        ");",
        "",
    ]
    for i in range(0, len(active), BATCH):
        lines.append("INSERT INTO tmp_bulk_reviewer (no, email, name, nickname, phone, created_at) VALUES")
        chunk = []
        for r in active[i:i + BATCH]:
            joined = base + datetime.timedelta(days=r.joined, seconds=r.no * 7919 % 50400 + 28800)
            chunk.append(f"  ({r.no}, {sql_str(EMAIL_FORMAT.format(r.no))}, {sql_str(r.name)}, {sql_str(r.nickname)}, "
                         f"{sql_str(PHONE_FORMAT.format(PHONE_BASE + r.no))}, '{joined:%Y-%m-%d %H:%M:%S}')")
        lines.append(",\n".join(chunk) + ";")
        lines.append("")
    lines += [
        "-- 작성자 계정: 없는 사람만 만든다",
        "INSERT INTO users (email, password_hash, name, phone, role, created_at, updated_at)",
        f"SELECT t.email, {sql_str(NO_LOGIN_HASH)}, t.name, t.phone, 'CUSTOMER', t.created_at, t.created_at",
        "  FROM tmp_bulk_reviewer t",
        " WHERE NOT EXISTS (SELECT 1 FROM users u WHERE u.email = t.email);",
        "",
        "-- 가상 작성자의 닉네임을 모두 비우고 이 파일 값으로 다시 넣는다.",
        "-- 전에 다른 내용으로 넣었다가 이번 파일에서 빠진 작성자가 닉네임을 쥐고 있지 않게 한다(계정은 지우지 않는다).",
        f"UPDATE users SET nickname = NULL WHERE email LIKE {sql_str(EMAIL_LIKE)} AND nickname IS NOT NULL;",
        "UPDATE users u JOIN tmp_bulk_reviewer t ON u.email = t.email",
        "   SET u.name = t.name, u.phone = t.phone, u.created_at = t.created_at, u.updated_at = t.created_at;",
        "-- 실제 회원이 이미 쓰는 닉네임이면 그 작성자는 닉네임 없이 둔다(IGNORE)",
        "UPDATE IGNORE users u JOIN tmp_bulk_reviewer t ON u.email = t.email",
        "   SET u.nickname = t.nickname, u.updated_at = t.created_at",
        " WHERE t.nickname IS NOT NULL;",
        "",
        "-- 전에 이 파일로 넣은 후기 지우기",
        "DELETE r FROM review r JOIN users u ON u.id = r.user_id",
        f" WHERE r.is_seed = TRUE AND u.email LIKE {sql_str(EMAIL_LIKE)};",
        "",
        "DROP TEMPORARY TABLE IF EXISTS tmp_bulk_review;",
        "CREATE TEMPORARY TABLE tmp_bulk_review (",
        "  seq         INT           NOT NULL PRIMARY KEY,",
        "  reviewer_no INT           NOT NULL,",
        "  product_id  BIGINT        NOT NULL,",
        "  rating      TINYINT       NOT NULL,",
        "  content     VARCHAR(1000) NOT NULL,",
        "  created_at  DATETIME      NOT NULL",
        ");",
        "",
    ]
    for i in range(0, len(rows), BATCH):
        lines.append("INSERT INTO tmp_bulk_review (seq, reviewer_no, product_id, rating, content, created_at) VALUES")
        lines.append(",\n".join(
            f"  ({i + k + 1}, {row['reviewer'].no}, {row['pid']}, {row['rating']}, {sql_str(row['content'])}, "
            f"'{row['created']:%Y-%m-%d %H:%M:%S}')"
            for k, row in enumerate(rows[i:i + BATCH])) + ";")
        lines.append("")
    lines += [
        "-- 쓴 순서대로 넣어서 후기 번호도 시간 순서가 되게 한다. DB 에 없는 상품의 후기는 빠진다",
        "INSERT INTO review (user_id, product_id, order_item_id, rating, content, is_seed, created_at, updated_at)",
        "SELECT u.id, t.product_id, NULL, t.rating, t.content, TRUE, t.created_at, t.created_at",
        "  FROM tmp_bulk_review t",
        "  JOIN tmp_bulk_reviewer w ON w.no = t.reviewer_no",
        "  JOIN users u ON u.email = w.email",
        "  JOIN product p ON p.id = t.product_id",
        " ORDER BY t.seq;",
        "",
        "DROP TEMPORARY TABLE tmp_bulk_review;",
        "DROP TEMPORARY TABLE tmp_bulk_reviewer;",
        "",
        "-- 상품의 후기 수와 평점을 남은 후기 전체로 다시 계산한다 (04_seed_review.sql 맨 아래와 같은 계산)",
        "UPDATE product p",
        "  LEFT JOIN (SELECT product_id, COUNT(*) AS cnt, ROUND(AVG(rating), 1) AS avg_rating",
        "               FROM review GROUP BY product_id) r ON r.product_id = p.id",
        "   SET p.review_count = COALESCE(r.cnt, 0), p.rating_avg = COALESCE(r.avg_rating, 0);",
        "",
        "COMMIT;",
        "",
    ]
    return "\n".join(lines)


# ---------------------------------------------------------------------------
# 실행
# ---------------------------------------------------------------------------

def percentile(values, p):
    values = sorted(values)
    return values[min(len(values) - 1, int(len(values) * p))]


def report(rows, reviewers, products, stats, picker, general, pools):
    by_product = collections.Counter(row["pid"] for row in rows)
    counts = sorted(by_product.values())
    print(f"후기 {len(rows)}개, 상품 {len(by_product)}개 (상품당 최소 {counts[0]}, 중간 {counts[len(counts) // 2]}, 최대 {counts[-1]})")
    rating = collections.Counter(row["rating"] for row in rows)
    total = len(rows)
    print("별점: " + ", ".join(f"{r}점 {rating[r]}개({rating[r] * 100 / total:.1f}%)" for r in range(5, 0, -1))
          + f", 전체 평균 {sum(r * c for r, c in rating.items()) / total:.2f}")
    print("문장 종류: " + ", ".join(f"{k} {v}개({v * 100 / total:.1f}%)" for k, v in stats.kind.most_common()))
    print("출처별 사용: " + ", ".join(f"{k} {v}" for k, v in stats.source.most_common()))
    lengths = [len(row["content"]) for row in rows]
    buckets = collections.Counter(min(l // 10, 6) for l in lengths)
    print("길이: " + ", ".join(f"{b * 10}{'자 이상' if b == 6 else '~' + str(b * 10 + 9) + '자'} {buckets[b]}개" for b in sorted(buckets))
          + f", 중간 {percentile(lengths, 0.5)}자")
    text_count = collections.Counter(row["content"] for row in rows)
    print(f"서로 다른 본문 {len(text_count)}개. 가장 많이 겹친 본문: "
          + ", ".join(f"{t}({c})" for t, c in text_count.most_common(8)))
    long_dup = [(t, c) for t, c in text_count.items() if len(t) > 22 and c > 1]
    print(f"23자 이상인데 두 상품 이상에 똑같이 나온 본문 {len(long_dup)}개"
          + (", 가장 많이: " + ", ".join(f"{t}({c})" for t, c in sorted(long_dup, key=lambda x: -x[1])[:3]) if long_dup else ""))
    months = collections.Counter(row["created"].strftime("%m") for row in rows)
    print("월별: " + ", ".join(f"{m}월 {months[m]}" for m in sorted(months)))
    active = [r for r in reviewers if r.count]
    per = sorted(r.count for r in active)
    with_nick = sum(1 for r in active if r.nickname)
    nick_rows = sum(1 for row in rows if row["reviewer"].nickname)
    print(f"작성자 {len(active)}명 (닉네임 {with_nick}명, 후기의 {nick_rows * 100 / total:.0f}%가 닉네임으로 보임). "
          f"한 사람당 후기 최소 {per[0]}, 중간 {per[len(per) // 2]}, 최대 {per[-1]}")
    sessions = collections.Counter((row["reviewer"].no, row["created"].date()) for row in rows)
    print(f"같은 사람이 같은 날 쓴 후기 묶음 {len(sessions)}개 (묶음당 평균 {total / len(sessions):.2f}개, 최대 {max(sessions.values())}개)")
    if picker.relaxed:
        print(f"주의: 조건에 맞는 작성자가 없어 아무에게나 붙인 후기 {picker.relaxed}개")
    if stats.shortage:
        print(f"주의: 쓸 문장이 모자라 비운 자리 {sum(stats.shortage.values())}개 (상품 {sorted(stats.shortage)})")
    if stats.grown:
        print(f"참고: 목표 평점에 맞추려고 후기 수를 늘린 상품 {[(pid, f'{a}→{b}') for pid, a, b in stats.grown]}")
    if stats.avg_miss:
        print(f"참고: 표시 평점이 목표와 다른 상품 {len(stats.avg_miss)}개: "
              + ", ".join(f"{pid}(목표 {t}, 실제 {a}, {n}개)" for pid, t, a, n in stats.avg_miss[:12]))
    if stats.season_clash:
        print(f"주의: 계절 표현과 제철 시작일이 안 맞는 문장 {len(stats.season_clash)}개: {stats.season_clash[:5]}")
    exhausted = [(name, sum(1 for l in pool['lines'] if l.uses >= l.cap), len(pool['lines']))
                 for name, pool in pools.items()]
    print("문장을 절반 넘게 한도까지 쓴 묶음: " + (", ".join(f"{name} {a}/{b}" for name, a, b in exhausted if a * 2 >= b) or "없음"))
    capped = sum(1 for lines in general.values() for l in lines if l.uses >= l.cap)
    print(f"한도까지 쓴 일반 문장 {capped}개 / {sum(len(v) for v in general.values())}개")


def lint_bank(general, pools, products, catalog, errors):
    for pid in catalog:
        if pid not in products:
            errors.append(f"상품 {pid} ({catalog[pid]['name']}) 의 머리줄이 products_*.txt 에 없음")
    for pid, product in products.items():
        if pid not in catalog:
            errors.append(f"{product['where']}: products.csv 에 없거나 고객에게 안 보이는 상품 {pid}")
        if not product["short"] or not is_hangul(product["short"][-1]):
            errors.append(f"{product['where']}: 짧은 이름은 한글로 끝나야 조사를 붙일 수 있음: {product['short']}")
        if not product["lines"]:
            errors.append(f"{product['where']}: 고유 문장이 없음")
    # 같은 문장이 한 출처 안에서 두 번 나오면 한 상품에 같은 후기가 두 번 붙을 수 있다
    for name, lines in list(general.items()) + [("묶음 " + k, v["lines"]) for k, v in pools.items()]:
        seen = collections.Counter(l.text for l in lines)
        for text, c in seen.items():
            if c > 1:
                errors.append(f"{name}: 같은 문장이 {c}번 나옴: {text}")


def show(rows, pid, catalog):
    print(f"\n== {pid} {catalog[pid]['name']}")
    for row in sorted((r for r in rows if r["pid"] == pid), key=lambda r: r["created"], reverse=True):
        r = row["reviewer"]
        who = r.nickname or (r.name[0] + "○" * (len(r.name) - 1))
        print(f"  {row['created']:%m-%d %H:%M} {'★' * row['rating']:<5} {who} | {row['content']}  [{row['kind']}]")


def main():
    parser = argparse.ArgumentParser(description="시연용 대량 후기 SQL 생성")
    parser.add_argument("--check", action="store_true", help="파일을 쓰지 않고 검증과 통계만")
    parser.add_argument("--show", default="", help="후기를 출력해 볼 상품 ID (쉼표로 구분)")
    parser.add_argument("--seasons", action="store_true", help="계절 표현이 든 문장과 적용된 날짜 범위를 출력")
    parser.add_argument("--dump", default="", help="만든 후기를 탭으로 구분한 파일로도 쓴다 (눈으로 검토할 때)")
    parser.add_argument("--all", action="store_true", help="그대로 두기로 한 상품(KEEP_AS_IS)에도 후기를 붙인다")
    args = parser.parse_args()

    errors = []
    catalog = read_catalog()
    general, pools, products = read_bank(errors)
    nick_sections = read_nicknames(errors)
    lint_bank(general, pools, products, catalog, errors)

    kept = set() if args.all else KEEP_AS_IS & set(catalog)
    resolved = {}
    for pid in sorted(products):
        if pid in catalog:
            entry = resolve_sources(pid, products[pid], catalog[pid]["zone"], general, pools, errors)
            if pid in kept:
                continue  # 머리줄과 묶음 이름은 검사하되 후기는 만들지 않는다
            resolved[pid] = entry
            for name in entry[1]:
                pools[name]["members"] += 1
    if errors:
        print(f"오류 {len(errors)}개", file=sys.stderr)
        for e in errors:
            print("  " + e, file=sys.stderr)
        return 1

    for name, pool in pools.items():
        if not pool["members"]:
            print(f"참고: 아무 상품도 고르지 않은 묶음: {name}")
        for line in pool["lines"]:
            line.cap = pool_cap(line.length, pool["members"])
            line_weight[id(line)] = 1.0
    for lines in general.values():
        for line in lines:
            line.cap = general_cap(line.length, line.text)
            line_weight[id(line)] = general_weight(line.length)

    if args.seasons:
        every = [l.text for v in general.values() for l in v] + [l.text for p in pools.values() for l in p["lines"]] \
            + [l.text for p in products.values() for l in p["lines"]]
        for text in every:
            if SEASON_HINT.search(text) or season_range(text):
                days = season_range(text)
                span = "묶지 않음" if not days else "~".join(
                    (DATE_FROM + datetime.timedelta(days=d)).strftime("%m-%d") for d in days)
                print(f"  {span:<13} {text}")
        return 0

    rng = random.Random(f"{SEED}:reviewers")
    reviewers = build_reviewers(rng)
    assign_nicknames(reviewers, nick_sections, rng)
    picker = ReviewerPicker(reviewers)
    prefix = build_day_weights()
    stats = Stats()
    rows = []
    for pid in sorted(resolved):
        sources, picked, from_day = resolved[pid]
        rows.extend(build_product(pid, products[pid], sources, from_day, random.Random(f"{SEED}:{pid}"),
                                  prefix, picker, stats))
    rows.sort(key=lambda row: (row["created"], row["pid"], row["reviewer"].no))

    # 한 사람이 같은 시각에 두 번 쓰지 않았는지, 한 상품에 같은 본문이나 같은 사람이 두 번 없는지 확인
    for key, what in (("content", "본문"), ("reviewer", "작성자")):
        seen = set()
        for row in rows:
            k = (row["pid"], row[key].no if key == "reviewer" else row[key])
            if k in seen:
                errors.append(f"상품 {row['pid']}: 같은 {what}가 두 번: {k[1]}")
            seen.add(k)
    for row in rows:
        if not row["content"] or len(row["content"]) > CONTENT_MAX:
            errors.append(f"상품 {row['pid']}: 본문 길이가 잘못됨")
        if row["created"].date() < DATE_FROM or row["created"].date() > DATE_TO:
            errors.append(f"상품 {row['pid']}: 날짜가 기간 밖: {row['created']}")
    if errors:
        print(f"오류 {len(errors)}개", file=sys.stderr)
        for e in errors[:50]:
            print("  " + e, file=sys.stderr)
        return 1

    report(rows, reviewers, products, stats, picker, general, pools)
    kept_names = [f"{pid} {catalog[pid]['name']}" for pid in sorted(kept)]
    if kept_names:
        print("참고: 후기를 붙이지 않고 그대로 둔 상품(--all 로 포함): " + ", ".join(kept_names))
    for pid in (int(x) for x in args.show.split(",") if x.strip()):
        show(rows, pid, catalog)

    if args.dump:
        with open(args.dump, "w", encoding="utf-8", newline="\n") as f:
            for row in rows:
                r = row["reviewer"]
                f.write("\t".join([f"{row['created']:%Y-%m-%d %H:%M:%S}", str(row["pid"]), str(row["rating"]), row["kind"],
                                   str(r.no), r.nickname or "", f"{r.gender}/{r.life}/{r.biz or ''}/{','.join(sorted(r.flags))}",
                                   row["content"]]) + "\n")

    sql = build_sql(reviewers, rows, len(resolved), kept_names)
    if args.check:
        print("--check: 파일을 쓰지 않았습니다.")
        return 0
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        f.write(sql)
    print(f"썼습니다: {os.path.relpath(OUT, ROOT)} ({len(sql.encode('utf-8')) / 1024 / 1024:.1f} MB)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
