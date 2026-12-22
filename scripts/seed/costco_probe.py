"""코스트코코리아 상품 검색 API로 시드 상품 후보를 수집한다.

입력: 수집 후보 목록 CSV (docs/BigCart 온라인 수집 상품 후보 목록 - 수집 후보.csv)
      각 행의 `검색 키워드`로 OCC 검색 API(/rest/v2/korea/products/search)를 호출한다.

단계
  R. 규칙 검색     RULES 에 규칙이 있는 행: 지정한 세부 카테고리 안에서 검색하고 상품명 정규식으로 거름
                   (추천 상한의 2배가 모이거나 MAX_PAGES 에 닿으면 페이지 넘김을 멈춤)
  A. 키워드 검색   규칙이 없는 행: 키워드로 1번, 상위 PAGE_SIZE개
  B. 재검색        A 결과에 식품이 아닌 것이 30% 이상이면, 가장 많이 나온 식품 세부 카테고리로 한 번 더
  C. 거르기·추천   식품이 아님 / 가격 없음 / 품절 / 무게 따라 가격이 바뀌는 상품 / 이름 불일치를 빼고,
                   코스트코 후기 수(인기) 순으로 행당 상한(P0 12 · P1 10 · P2 6)까지 include=TRUE 로 표시
                   후기 수는 순위에만 쓰고 저장하지 않는다

출력 (--out-dir, 기본 scripts/seed/raw/)
  costco_search_YYYYMMDD.json      검색 응답 원본. 이미 받은 검색은 다시 호출하지 않는다
  products_draft_YYYYMMDD.csv      products.csv 와 같은 17열 + 검토용 열 (priority, keyword, candidate_rank)
  candidates_checked_YYYYMMDD.csv  후보 목록 사본. 온라인몰 확인 / 검색 건수 / 추천 수 를 채움

예의 있는 호출
  - 호출 사이 3~6초 무작위 대기, 403/429/5xx 응답이면 즉시 중단 (받은 것은 저장)
  - 원본은 raw/costco_search_*.json 전체에서 읽어, 같은 검색은 다시 보내지 않는다

매핑 원칙
  - category / zone 은 코스트코 분류가 아니라 후보 목록의 `카테고리` / `보관`
  - unitType 은 단위당 가격의 기준 단위(예: 100㎖) → unit_basis
  - 포장 용량(unit_desc)은 상품명에서 추정 → 단계 E(상세 조회)에서 바로잡는다
  - 코스트코 평점·후기 수는 쓰지 않는다 (BigCart 값은 가상 후기에서 계산)

사용
  python3 scripts/seed/costco_probe.py --only P0          # P0 행만 검색
  python3 scripts/seed/costco_probe.py --only P0,P1
  python3 scripts/seed/costco_probe.py --offline          # 호출 없이 원본으로 초안만 다시 만듦
"""
import argparse
import csv
import datetime
import glob
import json
import os
import random
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

BASE = "https://www.costco.co.kr"
SEARCH = BASE + "/rest/v2/korea/products/search"
UA = "BigCart-SeedProbe/0.2 (SSAFY student project; low-rate seed collection)"

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
DEFAULT_CANDIDATES = os.path.join(ROOT, "docs", "BigCart 온라인 수집 상품 후보 목록 - 수집 후보.csv")

PAGE_SIZE = 40
DELAY_RANGE = (3.0, 6.0)
CAP = {"P0": 12, "P1": 10, "P2": 6}  # 행당 include=TRUE 상한
# 행별 수집 규칙 (키: 후보 목록의 `검색 키워드`)
#   leaf    코스트코 세부 카테고리 코드. 이 안에서만 찾는다 (식품이 아닌 결과가 섞이지 않음)
#   q       세부 카테고리 안에서 정렬에 쓸 검색어 (없으면 카테고리 전체를 훑음)
#   match   상품명에 이 정규식이 있어야 후보가 됨
#   exclude 상품명에 이 정규식이 있으면 뺌 (다른 행이 담당하는 상품 등)
#   queries 세부 카테고리마다 검색어가 다를 때: [(검색어, 카테고리), ...]  (leaf·q 대신)
#   prefer  상품명에 이 정규식이 있으면 추천 순위를 앞으로 (행의 주 상품이 묻히지 않게)
#   cap     행당 include=TRUE 상한 (없으면 우선순위별 CAP)
#   non_food True 면 식품이 아닌 상품도 받는다 (생활용품 행)
# 규칙이 없는 행은 키워드 검색(단계 A·B)으로 받고, 이름에 키워드가 있는지만 본다.
RULES = {
    "커클랜드 아몬드": {"leaf": ["cos_10.5.5"],
                    "match": r"아몬드|믹스\s*넛|믹스\s*너트|넛|너트|캐슈|피스타치오|호두|마카다미아|피칸|땅콩|견과|잣|트레일\s*믹스|칼몬드"},
    "커클랜드 원두": {"leaf": ["cos_10.2.7", "cos_10.2.3"],
                   "match": r"원두|홀빈|그라운드|캡슐|블렌드|커피|에스프레소|돌체구스토|네스프레소",
                   "exclude": r"머신|machine|클리닝"},
    "생수": {"leaf": ["cos_10.2.6"], "match": r"샘물|생수|광천수|워터|water|삼다수|에비앙",
           "exclude": r"탄산|스파클링|sparkling|레몬|라임|자몽"},
    "우유": {"leaf": ["cos_10.11.1"], "match": r"우유|밀크|milk",
           "exclude": r"두유|아몬드|오트|귀리|코코넛|soy|라떼|초코|딸기|바나나|커피"},
    "그릭 요거트": {"leaf": ["cos_10.10.6"], "q": "요거트",
                "match": r"요거트|요구르트|yogurt", "exclude": r"파우더|드링크|마시는"},
    "치즈": {"leaf": ["cos_10.10.5"], "q": "치즈",
           "match": r"치즈|모[짜차]렐라|체다|브리|까망베르|파마산|파르미|파마지아노|그라나|고다|에담|마스담|하바티|마스카르포네|부라타|리코타|에멘탈|만체고",
           "exclude": r"버터"},
    "계란": {"leaf": ["cos_10.10.2"], "q": "계란",
           "match": r"계란|달걀|유정란|복지란|구운란|맥반석|란\s*\d+\s*(?:구|ea|개)"},
    "냉동 블루베리": {"leaf": ["cos_10.14.5"],
                  "match": r"베리|딸기|망고|체리|아사이|파인애플|과일|복숭아",
                  "exclude": r"채소|마늘|옥수수|브로콜리|감자|양파|완두"},
    "만두": {"leaf": ["cos_10.14.4"], "q": "만두", "match": r"만두|교자|딤섬|하가우|샤오롱|완탕|군만두"},
    # ---- P1 ----
    "탄산수": {"leaf": ["cos_10.2.6"],
            "match": r"탄산|스파클링|sparkling|페리에|산펠레그리노|트레비|씨그램|미네마인"},
    "콜드브루": {"leaf": ["cos_10.2.2", "cos_10.11.4"], "q": "커피",
             "match": r"(?=.*(?:콜드\s*브루|커피|라떼|아메리카노|cold\s*brew))(?=.*\d\s*(?:ml|㎖|l\b|L\b))",
             "exclude": r"스틱|믹스|분말|파우더"},
    "감자칩": {"leaf": ["cos_10.5.2"], "q": "칩",
            "match": r"칩|스낵|프링글|팝콘|감자|나쵸|콘\b|꼬북|새우깡|과자|크리스프|chips?"},
    "그래놀라": {"leaf": ["cos_10.1.3"], "match": r"그래놀라|시리얼|오트|귀리|뮤즐리|플레이크|푸레이크|콘푸|첵스|그래놀라"},
    "즉석밥": {"leaf": ["cos_10.3.3"], "q": "즉석밥",
            "match": r"햇반|즉석\s*밥|오뚜기\s*밥|백미|흑미밥|현미밥|잡곡밥|곤약밥|밥\s*\d|\d+\s*g\s*x\s*\d+.*밥"},
    "라면": {"leaf": ["cos_10.3.5"], "q": "라면",
           "match": r"라면|짜파|너구리|불닭|비빔면|짬뽕|탕면|육개장|컵누들|진라면|신라면|안성|팔도|삼양|오뚜기.*면",
           "exclude": r"파스타|스파게티|소면|국수|우동|쌀국수|냉면|당면"},
    "참치": {"leaf": ["cos_10.3.1"], "q": "참치", "match": r"참치|tuna"},
    "베이컨": {"leaf": ["cos_10.10.4"],
            "match": r"베이컨|소시지|소세지|후랑크|프랑크|비엔나|햄|살라미|하몽|페퍼로니|스팸|부어스트"},
    "버터": {"leaf": ["cos_10.10.5"], "q": "버터", "match": r"버터|butter", "exclude": r"피넛|땅콩"},
    "오렌지 주스": {"leaf": ["cos_10.2.5", "cos_10.10.6"], "q": "주스",
               "match": r"주스|착즙|juice|오렌지|자몽|NFC", "exclude": r"분말|농축액|청\b"},
    "닭가슴살": {"leaf": ["cos_10.10.6", "cos_10.10.2"], "q": "닭가슴살",
             "match": r"닭\s*가슴살|닭\s*안심|치킨\s*브레스트|chicken\s*breast",
             "exclude": r"강아지|고양이|펫"},
    "냉동 새우": {"leaf": ["cos_10.14.1"], "q": "새우", "match": r"새우|쉬림프|shrimp|칵테일"},
    "연어": {"leaf": ["cos_10.14.1", "cos_10.10.7"], "q": "연어", "match": r"연어|salmon"},
    "냉동 피자": {"leaf": ["cos_10.14.4"], "q": "피자", "match": r"피자|pizza"},
    # ---- P2 ----
    "올리브 오일": {"leaf": ["cos_10.3.4"], "match": r"올리브|olive"},
    "메이플 시럽": {"leaf": ["cos_10.6.2"], "match": r"메이플|꿀|시럽|아가베|honey|maple",
               "exclude": r"잼|스프레드|누텔라"},
    "프로틴": {"leaf": ["cos_12.5.2", "cos_10.5.4"], "q": "프로틴",
            "match": r"프로틴|단백질|protein|웨이|whey|퓨어틴|셀렉스"},
    "건망고": {"leaf": ["cos_10.4.1"],
            "match": r"망고|건과일|말린|건조|크랜베리|자두|푸룬|무화과|대추|건포도|살구|블루베리|감말랭이|곶감|바나나칩|코코넛",
            "exclude": r"채소|버섯|고사리|무말랭이|시래기|호박"},
    "파스타": {"leaf": ["cos_10.3.5"], "q": "파스타",
            "match": r"파스타|스파게티|펜네|푸실리|링귀니|마카로니|파르팔레|탈리아텔레|라자냐|뇨끼|오르조|바릴라|데체코|pasta",
            "exclude": r"소스"},
    "두부": {"queries": [("두부", "cos_10.10.6"), ("", "cos_10.10.3")],
           "match": r"두부|반찬|장조림|멸치|나물|무침|볶음|조림|콩자반|김치|깍두기|젓갈|순두부",
           "exclude": r"(?:[3-9]|\d{2,})\s*kg", "prefer": r"두부"},
    "아이스크림": {"leaf": ["cos_10.14.2"],
              "match": r"아이스크림|젤라또|하겐|아이스\s*바|파인트|콘\b|모찌|빙수|ice\s*cream|소르베|셔벗|부라보|메로나|월드콘|빵빠레"},
    "소고기": {"leaf": ["cos_10.10.2"], "q": "소고기",
            "match": r"소\s*불고기|한우|우삼겹|등심|안심|갈비|척|와규|스테이크|차돌|채끝|양지|사태|살치|부채|토시|안창|치마|국거리|"
                     r"돼지|돈육|삼겹|목심|항정|앞다리|뒷다리|포크",
            "exclude": r"닭|계란|란\s*\d"},
    "과일": {"leaf": ["cos_10.10.1", "cos_10.10.8"]},
    # ---- 기름·조미료·소스 ----
    "식용유": {"leaf": ["cos_10.3.4"],
            "match": r"카놀라|포도씨|해바라기|식용유|대두유|콩기름|현미유|아보카도\s*오일|미강유|옥수수유|튀김",
            "exclude": r"올리브|참기름|들기름|스프레이", "cap": 4},
    "참기름": {"leaf": ["cos_10.3.4", "cos_10.6.3"], "match": r"참기름|들기름", "cap": 4},
    "간장": {"leaf": ["cos_10.6.3", "cos_10.6.1"],
           "match": r"간장|된장|고추장|쌈장|청국장|춘장|양조|진간장", "exclude": r"게장|불고기|갈비", "cap": 8},
    "소금": {"leaf": ["cos_10.6.4", "cos_10.6.3"],
           "match": r"소금|천일염|죽염|설탕|자일로스|알룰로스|후추|페퍼|pepper|salt|sugar",
           "exclude": r"밀가루|믹스|팬케이크|크래커|칩|소금빵|땅콩|견과", "cap": 6},
    "식초": {"leaf": ["cos_10.6.1", "cos_10.6.3"],
           "match": r"식초|비네거|발사믹|vinegar|맛술|미림|굴소스|액젓|참치액|멸치액|연두|육수|다시",
           "exclude": r"드레싱", "cap": 6},
    "케첩": {"leaf": ["cos_10.6.1"], "match": r"케첩|케찹|ketchup|마요|mayo|머스타드|머스터드|mustard", "cap": 6},
    "드레싱": {"leaf": ["cos_10.6.1"],
            "match": r"드레싱|파스타\s*소스|토마토\s*소스|알프레도|페스토|바베큐|바비큐|BBQ|스테이크\s*소스|"
                     r"살사|핫\s*소스|스리라차|타바스코|피자\s*소스|데리야끼|칠리",
            "exclude": r"케첩|케찹|마요", "cap": 8},
    # ---- 생활용품 (식품 아님) ----
    "화장지": {"leaf": ["cos_2.6.1"], "q": "화장지", "match": r"화장지|롤", "exclude": r"물티슈|홀더|케이스",
            "non_food": True, "cap": 6},
    "물티슈": {"leaf": ["cos_2.6.1"], "q": "물티슈", "match": r"물티슈", "non_food": True, "cap": 4},
    "키친타월": {"leaf": ["cos_2.6.2"], "match": r"키친|타월|타올", "exclude": r"홀더|거치",
             "non_food": True, "cap": 4},
    "세탁세제": {"leaf": ["cos_2.7.1"], "match": r"세제|캡슐|시트|섬유유연제", "non_food": True, "cap": 6},
    "주방세제": {"leaf": ["cos_2.7.2"], "match": r"세제|주방|식기", "exclude": r"수세미",
             "non_food": True, "cap": 6},
    "일회용 접시": {"leaf": ["cos_2.5.12"],
               "match": r"종이\s*(?:컵|접시|보울|용기)|일회용|수저|포크|스푼|젓가락|도시락\s*용기|컵\s*\d",
               "exclude": r"호일|랩|장갑|지퍼", "non_food": True, "cap": 8},
    "위생장갑": {"leaf": ["cos_2.5.11", "cos_2.5.12"],
             "match": r"위생\s*(?:장갑|백|롤)|비닐\s*장갑|지퍼\s*(?:백|락)|지퍼락|랩|호일",
             "exclude": r"다회용|실리콘", "non_food": True, "cap": 8},
}
MAX_PAGES = 3  # 규칙 검색 한 건당 최대 페이지 (40 x 3 = 120개)
MAX_PRICE = 200_000                  # 이보다 비싸면 사업자용 대량 묶음(예: 2.72kg x 162개)으로 보고 뺌
NOISE_RATIO = 0.3                    # 식품이 아닌 결과 비율이 이 이상이면 단계 B
FOOD_ROOTS = {"Foods", "Food", "Snacks", "HealthSupplement"}  # 상품 URL 첫 경로 (/Foods/..., /HealthSupplement/...)
FOOD_CATEGORY_PREFIXES = ("cos_10.", "cos_12.")  # 식품, 건강보조식품 세부 카테고리

# products.csv 와 같은 열 순서 (build_seed.py 가 이 열 이름으로 읽는다)
CSV_COLUMNS = [
    "id", "include", "source_code", "name", "category", "zone",
    "price", "unit_desc", "unit_price", "unit_basis", "share_unit_count", "tags",
    "image_url", "demo_review", "source_url", "collected_at", "note",
]
REVIEW_COLUMNS = ["priority", "keyword", "candidate_rank"]  # 검토용. build_seed.py 는 무시

# 상품명 속 포장 용량 추정: "1.36kg", "2L x 12", "400G X 6", "120g x 30입", "30구"
_UNIT = r"(?:kg|㎏|mg|g|ml|㎖|ℓ|l|개입|개|입|매|구|팩|병|캔|봉|ea)"
_PACK_RE = re.compile(
    rf"(\d+(?:[.,]\d+)?\s*{_UNIT}(?:\s*[x×*]\s*\d+(?:[.,]\d+)?\s*{_UNIT}?)*)",
    re.IGNORECASE,
)


# ---------------------------------------------------------------------------
# 값 정리
# ---------------------------------------------------------------------------
def guess_unit_desc(name):
    """상품명에서 포장 용량 표기를 추정한다. 가장 긴 후보를 고른다. 없으면 빈 문자열."""
    if not name:
        return ""
    found = [m.group(1) for m in _PACK_RE.finditer(name)]
    if not found:
        return ""
    best = max(found, key=len)
    best = re.sub(r"\s*[xX×*]\s*", " x ", best)  # 곱셈 기호 통일
    return re.sub(r"\s+", " ", best).strip()


def to_int(value):
    if value is None or value == "":
        return None
    try:
        return int(round(float(str(value).replace(",", ""))))
    except ValueError:
        return None


def absolute_url(url):
    if not url:
        return ""
    return url if url.startswith("http") else BASE + url


def url_root(product):
    parts = (product.get("url") or "").strip("/").split("/")
    return parts[0] if parts else ""


def make_tags(row):
    """초안 태그: 검색 키워드 + 상품 유형 + 카테고리 + 보관. 최종 기준은 A 담당과 맞춘다."""
    words = []
    for src in (row["검색 키워드"], row["상품 유형"], row["카테고리"]):
        words += re.split(r"[\s·,()/]+", src)
    words.append(row["보관"])
    seen, out = set(), []
    for w in words:
        w = w.strip()
        if w and w not in seen:
            seen.add(w)
            out.append(w)
    return ",".join(out)


def keyword_hit(name, keyword):
    """상품명에 키워드 단어 중 하나라도 들어 있는지 (공백 무시)."""
    flat = re.sub(r"\s+", "", name or "").lower()
    tokens = [t for t in re.split(r"\s+", keyword) if t and t != "커클랜드"]
    return any(t.lower() in flat for t in tokens) if tokens else True


# ---------------------------------------------------------------------------
# 입력·원본
# ---------------------------------------------------------------------------
def load_candidates(path):
    with open(path, encoding="utf-8-sig", newline="") as f:
        rows = [r for r in csv.DictReader(f) if (r.get("우선순위") or "").strip()]
    for i, r in enumerate(rows):
        r["_row"] = i + 2  # CSV 줄 번호 (머리글이 1)
    return rows


def cache_key(query, page=0):
    return f"{query}#p{page}"


def load_raw(out_dir):
    """raw/costco_search_*.json 전체를 읽어 (query, page) 별 최신 응답을 돌려준다."""
    cache = {}
    for path in sorted(glob.glob(os.path.join(out_dir, "costco_search_*.json"))):
        with open(path, encoding="utf-8") as f:
            for entry in json.load(f):
                cache[cache_key(entry["query"], entry.get("page", 0))] = entry
    return cache


def save_raw(entries, out_dir, stamp):
    path = os.path.join(out_dir, f"costco_search_{stamp}.json")
    existing = []
    if os.path.exists(path):
        with open(path, encoding="utf-8") as f:
            existing = json.load(f)
    merged = {cache_key(e["query"], e.get("page", 0)): e for e in existing}
    for e in entries:
        merged[cache_key(e["query"], e.get("page", 0))] = e
    with open(path, "w", encoding="utf-8") as f:
        json.dump(list(merged.values()), f, ensure_ascii=False, indent=1)
    return path


# ---------------------------------------------------------------------------
# 호출
# ---------------------------------------------------------------------------
class Stop(Exception):
    pass


class Client:
    def __init__(self):
        self.calls = 0
        self._last = None

    def search(self, query, page=0):
        if self._last is not None:
            wait = random.uniform(*DELAY_RANGE)
            print(f"    ... {wait:.1f}s 대기")
            time.sleep(wait)
        params = {
            "query": query, "pageSize": PAGE_SIZE, "currentPage": page,
            "lang": "ko", "curr": "KRW", "fields": "FULL",
        }
        req = urllib.request.Request(
            SEARCH + "?" + urllib.parse.urlencode(params),
            headers={"User-Agent": UA, "Accept": "application/json"},
        )
        t0 = time.time()
        self.calls += 1
        try:
            with urllib.request.urlopen(req, timeout=20) as res:
                data = json.load(res)
        except urllib.error.HTTPError as e:
            if e.code in (403, 429) or e.code >= 500:
                raise Stop(f"HTTP {e.code} ({query} p{page})")
            print(f"    [건너뜀] HTTP {e.code} ({query} p{page})")
            return None
        finally:
            self._last = time.time()
        print(f"    [OK] {query!r} p{page} {len(data.get('products', []))}개 "
              f"(전체 {data.get('pagination', {}).get('totalResults')}개, {time.time() - t0:.2f}s)")
        return data


def summarize(row, query, page, data, stage):
    facets = {}
    for f in data.get("facets", []):
        if f.get("name") == "category":
            facets = {v["code"]: {"name": v["name"], "count": v["count"]} for v in f["values"]}
    return {
        "query": query,
        "page": page,
        "stage": stage,
        "priority": row["우선순위"],
        "keyword": row["검색 키워드"],
        "candidate_row": row["_row"],
        "fetched_at": datetime.datetime.now().isoformat(timespec="seconds"),
        "pagination": data.get("pagination", {}),
        "category_facet": facets,
        "products": data.get("products", []),
    }


def get_page(row, query, page, stage, cache, client, fresh):
    key = cache_key(query, page)
    if key in cache:
        print(f"    (원본에 있음, 호출 생략) {query!r} p{page}")
        return cache[key]
    data = client.search(query, page)
    if data is None:
        return None
    entry = summarize(row, query, page, data, stage)
    cache[key] = entry
    fresh.append(entry)
    return entry


def rule_queries(rule):
    if "queries" in rule:
        return [f"{q}:relevance:category:{leaf}" for q, leaf in rule["queries"]]
    return [f"{rule.get('q', '')}:relevance:category:{leaf}" for leaf in rule["leaf"]]


def query_leaf(query):
    return query.split(":category:")[1] if ":category:" in query else ""


def zone_for(name, leaf, row_zone):
    """보관 구역: 기본은 후보 목록의 `보관`. 상품명·코스트코 카테고리로 바로잡고, 바꾼 이유를 돌려준다."""
    if "멸균" in name and row_zone == "냉장":
        return "상온", "멸균 제품이라 상온으로 바꿈"
    if row_zone != "냉동" and ("냉동" in name or leaf.startswith("cos_10.14.")):
        return "냉동", "냉동 상품이라 냉동으로 바꿈"
    if row_zone == "냉동" and leaf.startswith("cos_10.10.") and "냉동" not in name:
        return "냉장", "냉장 카테고리 상품이라 냉장으로 바꿈"
    if row_zone == "냉장" and leaf.startswith("cos_10.2."):
        return "상온", "상온 음료 카테고리라 상온으로 바꿈"
    return row_zone, ""


def rule_match(p, rule):
    name = p.get("name") or ""
    if rule.get("match") and not re.search(rule["match"], name, re.IGNORECASE):
        return False
    if rule.get("exclude") and re.search(rule["exclude"], name, re.IGNORECASE):
        return False
    return True


def collect(rows, cache, client):
    """규칙이 있는 행은 세부 카테고리 안에서, 없는 행은 키워드 검색(A·B)으로 받는다."""
    fresh = []
    for row in rows:
        kw = row["검색 키워드"]
        rule = RULES.get(kw)
        print(f"[{row['우선순위']}] {row['카테고리']} / {row['상품 유형']} → '{kw}'"
              + (f" (규칙: {', '.join(query_leaf(q) for q in rule_queries(rule))})" if rule
                 else " (규칙 없음: 키워드 검색)"))
        if rule:
            cap = rule.get("cap") or CAP.get(row["우선순위"], 6)
            for query in rule_queries(rule):
                matched, page = 0, 0
                while page < MAX_PAGES:
                    entry = get_page(row, query, page, "R", cache, client, fresh)
                    if entry is None:
                        break
                    matched += sum(1 for p in entry["products"] if rule_match(p, rule))
                    total_pages = entry["pagination"].get("totalPages", 0)
                    page += 1
                    # 추천 상한의 2배가 모이면 더 넘기지 않는다
                    if page >= total_pages or matched >= cap * 2:
                        break
            continue

        q_a = f"{kw}:relevance"
        entry = get_page(row, q_a, 0, "A", cache, client, fresh)
        if not entry or not entry["products"]:
            continue
        prods = entry["products"]
        non_food = sum(1 for p in prods if url_root(p) not in FOOD_ROOTS)
        if non_food / len(prods) < NOISE_RATIO:
            continue
        food_leaves = sorted(
            ((c, v) for c, v in entry["category_facet"].items() if c.startswith(FOOD_CATEGORY_PREFIXES)),
            key=lambda cv: -cv[1]["count"],
        )
        if food_leaves:
            leaf, info = food_leaves[0]
            print(f"    식품 아닌 결과 {non_food}/{len(prods)} → '{info['name']}'({leaf})로 재검색")
            get_page(row, f"{kw}:relevance:category:{leaf}", 0, "B", cache, client, fresh)
    return fresh


# ---------------------------------------------------------------------------
# 단계 C: 초안 만들기
# ---------------------------------------------------------------------------
def exclusion_reason(p, rule=None):
    price = to_int((p.get("price") or {}).get("value"))
    if url_root(p) not in FOOD_ROOTS and not (rule or {}).get("non_food"):
        return "non_food"
    if not price or price <= 0 or p.get("hidePriceValue"):
        return "no_price"
    if p.get("randomWeight"):
        return "random_weight"
    if price > MAX_PRICE:
        return "bulk_business"
    if (p.get("stock") or {}).get("stockLevelStatus") == "outOfStock":
        return "out_of_stock"
    if p.get("purchasable") is False:
        return "not_purchasable"
    return None


def pages_for(query, cache):
    out, page = [], 0
    while cache_key(query, page) in cache:
        out.append(cache[cache_key(query, page)])
        page += 1
    return out


def build_draft(rows, cache, collected_at):
    order = {"P0": 0, "P1": 1, "P2": 2}
    rows = sorted(rows, key=lambda r: (order.get(r["우선순위"], 9), r["_row"]))
    seen, draft, stats = set(), [], {}
    for row in rows:
        kw = row["검색 키워드"]
        rule = RULES.get(kw)
        if rule:
            groups = [pages_for(q, cache) for q in rule_queries(rule)]
        else:
            groups = [pages_for(f"{kw}:relevance:category:{c}", cache)
                      for c in sorted({k.split(":category:")[1].split("#")[0]
                                       for k in cache if k.startswith(f"{kw}:relevance:category:")})]
            groups.append(pages_for(f"{kw}:relevance", cache))  # 재검색(B) 결과가 앞
        groups = [g for g in groups if g]
        st = stats.setdefault(row["_row"], {"searched": bool(groups), "total": 0, "kept": 0,
                                            "include": 0, "excluded": {}})
        if not groups:
            continue
        st["total"] = sum(g[0]["pagination"].get("totalResults", 0) for g in groups)

        picked, order_idx = [], 0
        for g in groups:
            for e in g:
                for p in e["products"]:
                    order_idx += 1
                    code = p.get("code")
                    if code in seen:
                        continue
                    reason = exclusion_reason(p, rule)
                    if not reason:
                        if rule and not rule_match(p, rule):
                            reason = "no_match"
                        elif not rule and not keyword_hit(p.get("name"), kw):
                            reason = "no_match"
                    if reason:
                        st["excluded"][reason] = st["excluded"].get(reason, 0) + 1
                        continue
                    seen.add(code)
                    picked.append((order_idx, p, query_leaf(e["query"])))
        # 인기순(코스트코 후기 수) → 검색 순서. 후기 수는 순위에만 쓰고 저장하지 않는다
        prefer = (rule or {}).get("prefer")
        picked.sort(key=lambda t: (not (prefer and re.search(prefer, t[1].get("name") or "")),
                                   -(t[1].get("numberOfReviews") or 0), t[0]))
        cap = (rule or {}).get("cap") or CAP.get(row["우선순위"], 6)
        for rank, (_, p, leaf) in enumerate(picked, 1):
            include = rank <= cap
            st["include"] += include
            st["kept"] += 1
            draft.append(to_draft_row(p, row, collected_at, rank, include, leaf))
    return draft, stats


def to_draft_row(p, row, collected_at, rank, include, leaf=""):
    images = {i.get("format"): i.get("url") for i in p.get("images") or []}
    price = p.get("price") or {}
    ppu = p.get("pricePerUnit") or {}
    name = p.get("name") or ""
    unit_desc = guess_unit_desc(name)
    zone, zone_note = zone_for(name, leaf, row["보관"])
    notes = [zone_note] if zone_note else []
    if not unit_desc:
        notes.append("unit_desc 없음")
    if len(name) > 100:
        notes.append("이름 100자 초과")
    stock = (p.get("stock") or {}).get("stockLevelStatus") or ""
    if stock not in ("", "inStock"):
        notes.append(f"stock={stock}")
    return {
        "id": "",
        "include": "TRUE" if include else "FALSE",
        "source_code": p.get("code") or "",
        "name": name,
        "category": row["카테고리"],
        "zone": zone,
        "price": to_int(price.get("value")) or "",
        "unit_desc": unit_desc,
        "unit_price": to_int(ppu.get("value")) or "",
        "unit_basis": p.get("unitType") or "",
        "share_unit_count": "",  # 소분할 수 있는 상품만 사람이 채운다
        "tags": make_tags(row),
        "image_url": absolute_url(images.get("product") or images.get("thumbnail")),
        "demo_review": "FALSE",
        "source_url": absolute_url(p.get("url")),
        "collected_at": collected_at,
        "note": "; ".join(notes),
        "priority": row["우선순위"],
        "keyword": row["검색 키워드"],
        "candidate_rank": rank,
    }


def write_outputs(draft, stats, candidates_path, out_dir, stamp):
    draft_path = os.path.join(out_dir, f"products_draft_{stamp}.csv")
    with open(draft_path, "w", encoding="utf-8-sig", newline="") as f:  # BOM: 엑셀에서 한글이 깨지지 않게
        w = csv.DictWriter(f, fieldnames=CSV_COLUMNS + REVIEW_COLUMNS)
        w.writeheader()
        w.writerows(draft)

    with open(candidates_path, encoding="utf-8-sig", newline="") as f:
        reader = csv.DictReader(f)
        fields = list(reader.fieldnames) + ["검색 건수", "추천 수"]
        src = list(reader)
    checked_path = os.path.join(out_dir, f"candidates_checked_{stamp}.csv")
    with open(checked_path, "w", encoding="utf-8-sig", newline="") as f:
        w = csv.DictWriter(f, fieldnames=fields)
        w.writeheader()
        for i, r in enumerate(src):
            st = stats.get(i + 2)
            if st and st["searched"]:
                r["온라인몰 확인"] = "TRUE" if st["include"] > 0 else "FALSE"
                r["검색 건수"] = st["total"]
                r["추천 수"] = st["include"]
            else:
                r["검색 건수"] = ""
                r["추천 수"] = ""
            w.writerow(r)
    return draft_path, checked_path


# ---------------------------------------------------------------------------
def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--candidates", default=DEFAULT_CANDIDATES)
    ap.add_argument("--only", default="", help="우선순위 필터, 예: P0 또는 P0,P1")
    ap.add_argument("--out-dir", default=os.path.join(HERE, "raw"))
    ap.add_argument("--offline", action="store_true", help="호출 없이 원본으로 초안만 다시 만듦")
    args = ap.parse_args()

    os.makedirs(args.out_dir, exist_ok=True)
    today = datetime.date.today()
    stamp, collected_at = today.strftime("%Y%m%d"), today.isoformat()

    candidates = load_candidates(args.candidates)
    only = {p.strip() for p in args.only.split(",") if p.strip()}
    targets = [r for r in candidates if not only or r["우선순위"] in only]
    cache = load_raw(args.out_dir)

    client, fresh, stopped = Client(), [], None
    if not args.offline:
        try:
            fresh = collect(targets, cache, client)
        except Stop as e:
            stopped = str(e)
            print(f"[중단] {stopped}")
        except KeyboardInterrupt:
            stopped = "사용자 중단"
        finally:
            # 중단돼도 그때까지 받은 것은 저장
            fresh = [e for e in cache.values() if e.get("fetched_at", "").startswith(collected_at)] or fresh
            if fresh:
                print("원본 저장:", save_raw(fresh, args.out_dir, stamp))

    # 초안은 원본에 있는 모든 행으로 만든다 (P0 만 받았으면 P0 만 채워짐)
    draft, stats = build_draft(candidates, cache, collected_at)
    draft_path, checked_path = write_outputs(draft, stats, args.candidates, args.out_dir, stamp)

    print()
    print(f"API 호출 {client.calls}번" + (f", 중단: {stopped}" if stopped else ""))
    print(f"{'행':>3} {'우선':<3} {'키워드':<12} {'검색':>5} {'남음':>4} {'추천':>4}  제외")
    for r in sorted(candidates, key=lambda r: r["_row"]):
        st = stats.get(r["_row"])
        if not st or not st["searched"]:
            continue
        ex = ", ".join(f"{k} {v}" for k, v in st["excluded"].items())
        print(f"{r['_row']:>3} {r['우선순위']:<3} {r['검색 키워드']:<12} {st['total']:>5} "
              f"{st['kept']:>4} {st['include']:>4}  {ex}")
    print(f"초안: {draft_path} ({len(draft)}행, include=TRUE {sum(d['include'] == 'TRUE' for d in draft)}행)")
    print(f"후보 확인: {checked_path}")
    return 1 if stopped and stopped != "사용자 중단" else 0


if __name__ == "__main__":
    sys.exit(main())
