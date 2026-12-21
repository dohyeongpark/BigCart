"""단계 E: 코스트코 상품 상세 API로 products.csv 의 unit_desc(포장 용량)를 바로잡고, 상품 상세(설명·고시)를 받아 둔다.

검색 결과에는 포장 용량이 없어 costco_probe.py 는 상품명에서 추정했다.
상세 응답의 고시 정보 `포장단위별 내용물의 용량(중량), 수량, 크기` 값으로 바꾼다.
받아 둔 상품 설명(description, HTML 원문)과 고시 정보는 export_details.py 가 product_details.json 으로 정리한다.

입력: scripts/seed/products.csv 에서 source_code 가 있는 행 (가상 상품 등 source_code 가 빈 행은 건드리지 않음)
     매장 전용이라 온라인몰에 없는 상품(raw/costco_store_codes_*.json 에 found: false 로 기록)은 호출하지 않는다

출력 (scripts/seed/raw/)
  costco_detail_YYYYMMDD.json      상세 응답 중 필요한 부분(고시 정보, 가격·단위, 설명 HTML). 이미 받은 상품은 다시 호출하지 않는다
  unit_desc_changes_YYYYMMDD.csv   행마다 이전 값 / 상세 값 / 적용 값 / 이유

예의 있는 호출: costco_probe.py 와 같음 (3~6초 무작위 대기, 403/429/5xx 면 즉시 중단, 받은 것은 저장)

사용
  python3 scripts/seed/costco_detail.py --dry-run    # 상세 조회 + 변경 보고서만 (products.csv 그대로)
  python3 scripts/seed/costco_detail.py              # 상세 조회 + products.csv 에 적용
  python3 scripts/seed/costco_detail.py --offline    # 호출 없이 받아 둔 상세로만 적용
"""
import argparse
import csv
import datetime
import glob
import html
import json
import os
import random
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

from costco_probe import BASE, DELAY_RANGE, UA, HERE, _PACK_RE

DETAIL = BASE + "/rest/v2/korea/products/{code}"
PRODUCTS = os.path.join(HERE, "products.csv")
RAW_DIR = os.path.join(HERE, "raw")
PACK_FEATURE = "포장단위별 내용물의 용량"  # 고시 항목 이름의 앞부분
UNIT_DESC_MAX = 50  # product.unit_desc 컬럼 길이 VARCHAR(50)
SAVE_EVERY = 10
# 값이 이런 문구면 쓸 수 없다고 본다
USELESS_RE = re.compile(r"상세|참조|별도|표기|라벨|^-$|^\.$")


class Stop(Exception):
    pass


# ---------------------------------------------------------------------------
# 원본
# ---------------------------------------------------------------------------
def load_cache():
    cache = {}
    for path in sorted(glob.glob(os.path.join(RAW_DIR, "costco_detail_*.json"))):
        with open(path, encoding="utf-8") as f:
            for e in json.load(f):
                cache[e["code"]] = e
    return cache


def load_store_only():
    """온라인몰 상세가 404 인 매장 전용 상품 코드. costco_store_codes_*.json 에 found: false 로 남아 있다."""
    codes = set()
    for path in sorted(glob.glob(os.path.join(RAW_DIR, "costco_store_codes_*.json"))):
        with open(path, encoding="utf-8") as f:
            codes |= {code for code, e in json.load(f).items() if not e.get("found")}
    return codes


def save_cache(entries, stamp):
    path = os.path.join(RAW_DIR, f"costco_detail_{stamp}.json")
    merged = {}
    if os.path.exists(path):
        with open(path, encoding="utf-8") as f:
            merged = {e["code"]: e for e in json.load(f)}
    for e in entries:
        merged[e["code"]] = e
    with open(path, "w", encoding="utf-8") as f:
        json.dump(list(merged.values()), f, ensure_ascii=False, indent=1)
    return path


def compact(data):
    """상세 응답에서 쓸 부분만 남긴다 (고시 정보 전체 + 가격·단위 + 상품 설명 HTML 원문, 없으면 None)."""
    features = {}
    for c in data.get("classifications") or []:
        for feat in c.get("features") or []:
            vals = [v.get("value", "") for v in feat.get("featureValues") or []]
            features[feat.get("name", "")] = " / ".join(v for v in vals if v)
    return {
        "code": data.get("code"),
        "name": data.get("name"),
        "fetched_at": datetime.datetime.now().isoformat(timespec="seconds"),
        "price": (data.get("price") or {}).get("value"),
        "pricePerUnit": (data.get("pricePerUnit") or {}).get("value"),
        "unitType": data.get("unitType"),
        "features": features,
        "description": data.get("description") or None,
    }


class Client:
    def __init__(self):
        self.calls = 0
        self._last = None

    def detail(self, code):
        if self._last is not None:
            time.sleep(random.uniform(*DELAY_RANGE))
        params = {"fields": "FULL", "lang": "ko", "curr": "KRW"}
        url = DETAIL.format(code=urllib.parse.quote(code)) + "?" + urllib.parse.urlencode(params)
        req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept": "application/json"})
        self.calls += 1
        try:
            with urllib.request.urlopen(req, timeout=20) as res:
                return json.load(res)
        except urllib.error.HTTPError as e:
            if e.code in (403, 429) or e.code >= 500:
                raise Stop(f"HTTP {e.code} ({code})")
            print(f"  [건너뜀] HTTP {e.code} ({code})")
            return None
        finally:
            self._last = time.time()


def fetch_all(codes, cache, stamp):
    store_only = load_store_only()
    todo = [c for c in codes if c not in cache and c not in store_only]
    skipped = sum(1 for c in codes if c not in cache and c in store_only)
    print(f"상세 조회: {len(codes)}개 중 새로 받을 것 {len(todo)}개, 매장 전용이라 건너뜀 {skipped}개"
          f" (예상 {len(todo) * 4.5 / 60:.0f}분)")
    client, fresh = Client(), []
    try:
        for i, code in enumerate(todo, 1):
            data = client.detail(code)
            if data is not None:
                entry = compact(data)
                entry["code"] = entry["code"] or code
                cache[code] = entry
                fresh.append(entry)
                print(f"  [{i}/{len(todo)}] {code} {entry['name']}")
            if len(fresh) >= SAVE_EVERY:
                save_cache(fresh, stamp)
                fresh = []
    except Stop as e:
        print(f"!! 중단: {e} — 받은 것까지 저장합니다")
        if fresh:
            save_cache(fresh, stamp)
        raise
    if fresh:
        save_cache(fresh, stamp)
    print(f"호출 {client.calls}번")


# ---------------------------------------------------------------------------
# unit_desc 결정
# ---------------------------------------------------------------------------
def clean(value):
    v = html.unescape(value or "")
    v = re.sub(r"<[^>]+>", " ", v)
    v = re.sub(r"\s*[xX×*]\s*(?=\d)", " x ", v)  # 곱셈 기호 통일 (숫자 앞에서만)
    return re.sub(r"\s+", " ", v).strip(" ,/")


def normalize_units(v):
    """단위 표기만 소문자로 맞춘다: 400G → 400g, 1.6KG → 1.6kg, 300ML → 300ml."""
    v = re.sub(r"(?<=\d)\s*(KG|Kg|G|ML|Ml)\b", lambda m: m.group(1).lower(), v)
    return re.sub(r"\s+", " ", v).strip()


_HANGUL_OK = re.compile(r"(?:개입|개|입|매|구|팩|병|캔|봉)")


def name_span(name):
    """상품명에 용량 표기가 2개 이상이면(묶음·혼합 상품) 상품명에서 용량 부분을 만든다.
    - 사이에 상품명이 없으면 첫 표기부터 마지막 표기까지: '2L x 24 + 500ml x 40', '945g (45g x 21)'
    - 사이에 상품명(한글)이 끼면 표기만 ' + '로 이음: '부침 두부 350g x 4 + 찌개용 두부 350g x 4' → '350g x 4 + 350g x 4'"""
    found = list(_PACK_RE.finditer(name or ""))
    if len(found) < 2:
        return ""
    end = found[-1].end()
    tail = re.match(r"\s*[)）]?\s*(?:[xX×*]\s*\d+\s*(?:개입|개|입|팩|봉|ea)?)?", name[end:])
    if tail and re.search(r"[xX×*]", tail.group(0)):  # 예: '198g(14.14g x 14개입） x 4' 의 ') x 4'
        end += len(tail.group(0).rstrip())
    span = name[found[0].start():end].replace("（", "(").replace("）", ")")
    if re.search(r"[가-힣]", _HANGUL_OK.sub("", span)):
        span = " + ".join(m.group(1) for m in found)
    else:
        span += ")" * (span.count("(") - span.count(")"))  # 닫는 괄호가 뒤에 있으면 붙임
    span = re.sub(r"\s*[xX×*]\s*", " x ", span)
    return normalize_units(span)


def decide(row, entry):
    """(적용 값, 이유).

    상세 값은 상품명이 섞이거나 묶음 수량이 빠진 경우가 많아 전부 쓰지 않는다.
      1. 지금 값이 비었으면 상세 값
      2. 상품명에 용량 표기가 여럿(묶음·혼합)이면 상품명에서 만든 값
      3. 그 밖에는 지금 값을 두고 단위 표기만 소문자로
    """
    before = row["unit_desc"]
    detail = ""
    if entry is not None:
        raw = next((v for k, v in entry["features"].items() if k.startswith(PACK_FEATURE)), "")
        detail = clean(raw)
        if (USELESS_RE.search(detail) or not re.search(r"\d", detail)
                or len(detail) > UNIT_DESC_MAX):
            detail = ""
    if not before.strip():
        if detail:
            return normalize_units(detail), "비어 있어 상세 값으로 채움"
        return before, "비어 있음 (상세 값도 없음)"
    span = name_span(row["name"])
    if span and len(span) <= UNIT_DESC_MAX and span != before:
        return span, "묶음 상품이라 상품명 구간으로 바꿈"
    after = normalize_units(before)
    if after != before:
        return after, "단위 표기 정리"
    return before, "그대로"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--offline", action="store_true", help="호출하지 않음")
    ap.add_argument("--dry-run", action="store_true", help="products.csv 를 고치지 않음")
    args = ap.parse_args()

    stamp = datetime.date.today().strftime("%Y%m%d")
    os.makedirs(RAW_DIR, exist_ok=True)
    with open(PRODUCTS, encoding="utf-8-sig", newline="") as f:
        reader = csv.DictReader(f)
        columns, rows = reader.fieldnames, list(reader)
    codes = list(dict.fromkeys(r["source_code"].strip() for r in rows if r["source_code"].strip()))

    cache = load_cache()
    if not args.offline:
        try:
            fetch_all(codes, cache, stamp)
        except Stop:
            sys.exit(1)

    report, changed = [], 0
    for r in rows:
        code = r["source_code"].strip()
        if not code:
            continue
        entry = cache.get(code)
        raw = ""
        if entry:
            raw = next((v for k, v in entry["features"].items() if k.startswith(PACK_FEATURE)), "")
        after, reason = decide(r, entry)
        report.append({"source_code": code, "name": r["name"], "before": r["unit_desc"],
                       "detail": clean(raw), "after": after, "reason": reason})
        if after != r["unit_desc"]:
            r["unit_desc"] = after
            changed += 1

    rpath = os.path.join(RAW_DIR, f"unit_desc_changes_{stamp}.csv")
    with open(rpath, "w", encoding="utf-8-sig", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["source_code", "name", "before", "detail", "after", "reason"])
        w.writeheader()
        w.writerows(report)

    counts = {}
    for x in report:
        counts[x["reason"]] = counts.get(x["reason"], 0) + 1
    print("결과:", counts)
    print("보고서:", rpath)
    empty = [r["name"] for r in rows if not r["unit_desc"].strip()]
    if empty:
        print("unit_desc 빈 행:", empty)

    if args.dry_run:
        print(f"--dry-run: products.csv 는 그대로 ({changed}행이 바뀔 예정)")
        return
    with open(PRODUCTS, "w", encoding="utf-8-sig", newline="") as f:
        w = csv.DictWriter(f, fieldnames=columns)
        w.writeheader()
        w.writerows(rows)
    print(f"products.csv: {changed}행 고침")


if __name__ == "__main__":
    main()
