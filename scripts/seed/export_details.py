"""단계 F: 받아 둔 코스트코 응답에서 상품 상세(설명·상품정보제공 고시)를 글자만 뽑아 product_details.json 으로 쓴다.

네트워크를 쓰지 않는다. 같은 입력이면 항상 같은 파일이 나온다.

입력  scripts/seed/products.csv                 source_code 가 있는 행 (products.csv 순서대로 쓴다)
      scripts/seed/raw/costco_detail_*.json      costco_detail.py 가 받은 상세 (features = 고시, description = 설명 HTML)
      scripts/seed/raw/costco_search_*.json      검색 응답 (상품마다 설명 HTML 이 들어 있다)
출력  scripts/seed/product_details.json         { source_code: {"description": "...", "notices": [{"name", "value"}]} }
                                               빈 값은 키를 빼고, 둘 다 없는 상품은 아예 뺀다

설명은 상세 응답 것을 먼저 쓰고, 없으면 가장 늦게 받은 검색 응답 것을 쓴다.
코스트코 설명에는 온라인몰 배송 안내가 섞여 있다. 빅카트는 쇼퍼가 매장에서 사 문 앞까지 가져다주므로
배송 안내는 틀린 말이 된다. 그래서 제목에 "배송"·"택배"·"구매 전 확인" 이 든 절을 통째로 빼고,
남은 절에서도 "배송"·"택배"·"출고"·"아이스팩" 이 든 문장을 뺀다. 문장은 줄 안에서 마침표·물음표·느낌표 뒤로
나누되 "1.36kg" 처럼 바로 숫자가 오면 나누지 않는다. 고시 정보는 법정 표시 항목이라 순서·내용을 그대로 둔다.

사용: python3 scripts/seed/export_details.py
"""
import csv
import glob
import html
import json
import os
import re
from collections import Counter

HERE = os.path.dirname(os.path.abspath(__file__))
RAW_DIR = os.path.join(HERE, "raw")
PRODUCTS = os.path.join(HERE, "products.csv")
OUT = os.path.join(HERE, "product_details.json")

NOTICE_NAME_MAX = 100  # 01_schema.sql 의 product_notice.name 길이
DELIVERY_WORDS = ("배송", "택배", "출고", "아이스팩")  # 이 말이 든 문장은 빅카트에 맞지 않는다
DROP_HEADING_WORDS = ("배송", "택배", "구매 전 확인")  # 제목에 이 말이 들면 절을 통째로 뺀다

_REMOVE_ELEMENTS = re.compile(r"<(script|style|iframe)\b[^>]*>.*?</\1\s*>", re.I | re.S)
_STRAY_TAGS = re.compile(r"<(?:img|iframe)\b[^>]*>|</iframe\s*>", re.I)  # 닫는 짝이 없는 iframe, 그림
_HEADING = re.compile(r"(<h[1-6]\b[^>]*>.*?</h[1-6]\s*>)", re.I | re.S)
_BR = re.compile(r"<br\s*/?>", re.I)
_LI_OPEN = re.compile(r"<li\b[^>]*>", re.I)
_BLOCK_TAG = re.compile(r"</?(?:p|div|li|tr|ul|ol|table)\b[^>]*>", re.I)
_ANY_TAG = re.compile(r"<[^>]*>")
_SPACES = re.compile(r"[ \t\r\f\v\u00a0]+")
_WHITESPACE = re.compile(r"\s+")
_SENTENCE_END = re.compile(r"(?<=[.!?])(?!\d)\s*")  # 문장 끝. "1.36kg" 의 점에서는 나누지 않는다
LI_MARK = "\ue000"  # 목록 항목 줄 표시 (사용자 정의 영역 글자라 원문에 나오지 않는다)
BULLET = "• "

# 검증용: 남으면 안 되는 태그·문자 참조
LEFTOVER_TAG = re.compile(r"<\s*/?\s*[a-zA-Z][^>]*>")
LEFTOVER_ENTITY = re.compile(r"&(?:[a-zA-Z]+|#\d+|#x[0-9a-fA-F]+);")


# ---------------------------------------------------------------------------
# 정리 (순수 함수)
# ---------------------------------------------------------------------------
def _plain(fragment):
    """태그를 지우고 문자 참조를 풀어 한 줄로 만든다 (제목용)."""
    text = html.unescape(_ANY_TAG.sub("", fragment))
    return _WHITESPACE.sub(" ", text.replace("\u00a0", " ")).strip()


def _drop_delivery_sentences(line, dropped_sentences):
    """줄에서 배송 문구가 든 문장을 빼고 dropped_sentences 에 센다. 뺀 게 없으면 줄을 그대로 돌려준다.
    뺀 게 있으면 남은 문장을 공백 하나로 잇는다 (붙어 있던 문장 사이에도 공백이 생긴다)."""
    if not any(w in line for w in DELIVERY_WORDS):
        return line
    kept = []
    for sentence in _SENTENCE_END.split(line):
        if any(w in sentence for w in DELIVERY_WORDS):
            dropped_sentences[sentence] += 1
        elif sentence:
            kept.append(sentence)
    return " ".join(kept)


def _lines(fragment, dropped_sentences):
    """본문 조각 → 글자 줄 목록. 원문의 줄바꿈은 HTML 처럼 공백으로 보고, br·블록 태그에서만 줄을 나눈다.
    배송 문구가 든 문장은 빼고 dropped_sentences 에 센다. 문장이 다 빠진 줄은 목록 표시째 뺀다."""
    text = _WHITESPACE.sub(" ", fragment)
    text = _BR.sub("\n", text)
    text = _LI_OPEN.sub("\n" + LI_MARK, text)
    text = _BLOCK_TAG.sub("\n", text)
    text = html.unescape(_ANY_TAG.sub("", text))
    out = []
    for line in text.split("\n"):
        bullet = LI_MARK in line
        line = _SPACES.sub(" ", line.replace(LI_MARK, "")).strip()
        if not line:
            continue
        line = _drop_delivery_sentences(line, dropped_sentences)
        if not line:
            continue
        out.append(BULLET + line if bullet else line)
    return out


def clean_description(raw, dropped_sections=None, dropped_sentences=None):
    """설명 HTML → 줄바꿈(\\n)으로 나눈 글자. 남는 게 없으면 빈 문자열.

    dropped_sections, dropped_sentences 에 Counter 를 넘기면 뺀 절 제목과 뺀 문장을 센다."""
    dropped_sections = Counter() if dropped_sections is None else dropped_sections
    dropped_sentences = Counter() if dropped_sentences is None else dropped_sentences
    text = _STRAY_TAGS.sub("", _REMOVE_ELEMENTS.sub("", raw or ""))
    parts = _HEADING.split(text)  # [본문, 제목, 본문, 제목, 본문, ...]
    out = _lines(parts[0], dropped_sentences)
    for i in range(1, len(parts), 2):
        heading, body = _plain(parts[i]), parts[i + 1]
        if any(w in heading for w in DROP_HEADING_WORDS):
            dropped_sections[heading] += 1
            continue
        lines = _lines(body, dropped_sentences)
        if lines and heading:
            out.append(heading)
        out.extend(lines)
    return "\n".join(out)


def clean_notice_value(raw):
    """고시 값 → br 은 줄바꿈, 나머지 태그는 지우고, 줄마다 공백을 모은다. 빈 줄은 뺀다."""
    text = html.unescape(_ANY_TAG.sub("", _BR.sub("\n", raw or "")))
    lines = (_SPACES.sub(" ", line).strip() for line in text.split("\n"))
    return "\n".join(line for line in lines if line)


def clean_notices(features):
    """{이름: 값} (코스트코 표시 순서) → [{"name", "value"}]. 값이 빈 항목은 뺀다."""
    out = []
    for name, value in (features or {}).items():
        value = clean_notice_value(value)
        if value:
            out.append({"name": name.strip(), "value": value})
    return out


# ---------------------------------------------------------------------------
# 입력
# ---------------------------------------------------------------------------
def load_codes():
    with open(PRODUCTS, encoding="utf-8-sig", newline="") as f:
        rows = list(csv.DictReader(f))
    return list(dict.fromkeys(r["source_code"].strip() for r in rows
                              if r["source_code"].strip() and r["include"].strip().upper() == "TRUE"))


def load_details():
    """code → 상세 항목. 날짜가 늦은 파일이 이긴다 (costco_detail.load_cache 와 같은 규칙)."""
    cache = {}
    for path in sorted(glob.glob(os.path.join(RAW_DIR, "costco_detail_*.json"))):
        with open(path, encoding="utf-8") as f:
            for e in json.load(f):
                cache[e["code"]] = e
    return cache


def load_search_descriptions():
    """code → 가장 늦게 받은 검색 응답의 설명 HTML."""
    best = {}
    for path in sorted(glob.glob(os.path.join(RAW_DIR, "costco_search_*.json"))):
        with open(path, encoding="utf-8") as f:
            for query in json.load(f):
                for p in query.get("products") or []:
                    code, desc = p.get("code"), p.get("description")
                    if code and desc and (code not in best or query["fetched_at"] >= best[code][0]):
                        best[code] = (query["fetched_at"], desc)
    return {code: desc for code, (_, desc) in best.items()}


# ---------------------------------------------------------------------------
# 실행
# ---------------------------------------------------------------------------
def build(codes, details, search):
    """(product_details 딕셔너리, 통계). 통계는 출력·검증에만 쓴다."""
    stats = {"sections": Counter(), "sentences": Counter(), "from_detail": 0, "from_search": 0,
             "both_sources": 0, "both_differ": 0}
    result = {}
    for code in codes:
        entry = details.get(code) or {}
        raw = entry.get("description")
        if raw:
            stats["from_detail"] += 1
        elif search.get(code):
            raw = search[code]
            stats["from_search"] += 1
        description = clean_description(raw, stats["sections"], stats["sentences"]) if raw else ""
        if entry.get("description") and search.get(code):
            stats["both_sources"] += 1
            if clean_description(entry["description"]) != clean_description(search[code]):
                stats["both_differ"] += 1
        notices = clean_notices(entry.get("features"))
        item = {}
        if description:
            item["description"] = description
        if notices:
            item["notices"] = notices
        if item:
            result[code] = item
    return result, stats


def check(result):
    """남은 태그·문자 참조, 배송 문구, 고시 이름 길이를 확인한다. 어기면 AssertionError."""
    for code, item in result.items():
        texts = [item.get("description", "")]
        for n in item.get("notices", []):
            assert n["name"] and n["value"], f"{code}: 고시 이름이나 값이 비어 있음"
            assert len(n["name"]) <= NOTICE_NAME_MAX, f"{code}: 고시 이름 {len(n['name'])}자 > {NOTICE_NAME_MAX}"
            texts += [n["name"], n["value"]]
        for t in texts:
            assert not LEFTOVER_TAG.search(t), f"{code}: 태그가 남음 {LEFTOVER_TAG.search(t).group(0)!r}"
            assert not LEFTOVER_ENTITY.search(t), f"{code}: 문자 참조가 남음 {LEFTOVER_ENTITY.search(t).group(0)!r}"
        desc = item.get("description", "")
        left = [w for w in DELIVERY_WORDS if w in desc]
        assert not left, f"{code}: 설명에 배송 문구가 남음 {left}"


def main():
    codes = load_codes()
    result, stats = build(codes, load_details(), load_search_descriptions())
    check(result)

    with_desc = sum(1 for v in result.values() if "description" in v)
    with_notices = sum(1 for v in result.values() if "notices" in v)
    print(f"source_code 가 있는 상품 {len(codes)}개")
    print(f"  설명 {with_desc}개 (상세 응답 {stats['from_detail']}, 검색 응답 {stats['from_search']}), "
          f"고시 {with_notices}개 ({sum(len(v.get('notices', [])) for v in result.values())}항목), "
          f"둘 다 없음 {len(codes) - len(result)}개")
    print(f"  상세·검색 설명이 둘 다 있는 상품 {stats['both_sources']}개 중 정리 뒤 다른 것 {stats['both_differ']}개")
    print(f"뺀 배송 절 {sum(stats['sections'].values())}개:")
    for heading, n in stats["sections"].most_common():
        print(f"  {n:4d}  {heading}")
    print(f"뺀 배송 문장 {sum(stats['sentences'].values())}개 (서로 다른 문장 {len(stats['sentences'])}개):")
    for sentence, n in stats["sentences"].most_common():
        print(f"  {n:4d}  {sentence[:80]}")
    print(f"검증 통과: 남은 태그·문자 참조 없음, 설명에 {'·'.join(DELIVERY_WORDS)} 없음, 고시 이름 100자 이하")

    tmp = OUT + ".tmp"
    with open(tmp, "w", encoding="utf-8", newline="\n") as f:
        json.dump(result, f, ensure_ascii=False, indent=1)
        f.write("\n")
    os.replace(tmp, OUT)
    print(f"생성: {os.path.relpath(OUT, os.path.dirname(os.path.dirname(HERE)))} (상품 {len(result)}개)")

    for code in list(result)[:3]:
        item = result[code]
        print(f"--- 예시 {code}")
        print("  설명: " + item.get("description", "(없음)")[:160].replace("\n", " / "))
        for n in item.get("notices", [])[:2]:
            print(f"  고시: {n['name']} = {n['value'][:60]!r}")


if __name__ == "__main__":
    main()
