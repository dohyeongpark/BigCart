"""시드 CSV·JSON → MySQL init 스크립트 생성.

입력  scripts/seed/products.csv          (include=TRUE 인 행만)
      scripts/seed/reviews.json          (가상 후기 작성자와 후기)
      scripts/seed/product_details.json  (상품 설명·고시. export_details.py 가 만든다)
출력  server/db-seed/03_seed_product.sql
      server/db-seed/04_seed_review.sql
      server/db-seed/06_seed_product_detail.sql

- id 가 빈 행에는 기존 최대 id 다음 번호를 붙여 products.csv 에 다시 쓴다.
  후기·시연 주문이 이 id 로 상품을 찾으므로, 한 번 붙은 id 는 바꾸지 않는다.
- 같은 입력이면 항상 같은 SQL 이 나온다 (생성 시각을 넣지 않음).
- 03 은 total_order_count, rating_avg, review_count 를 0 으로 넣고,
  04 가 후기를 넣은 뒤 rating_avg, review_count 를 후기에서 다시 계산한다.
- demo_review=TRUE 인 상품은 후기가 5개 이상이어야 한다 (A02 요약 기준).
- share_unit_count 는 소분 구매 때 묶음을 나누는 낱개 수(예: 120g x 30개 → 30). 라면·생수처럼 낱개로 나눌 수 있는
  상품만 사람이 채우고, 비어 있으면 소분할 수 없는 상품이다.
- 06 은 두 상세 테이블을 비우고 다시 넣으므로 여러 번 실행해도 결과가 같다. 운영 DB 에도 그대로 실행한다.

사용: python3 scripts/seed/build_seed.py [--check]   # --check: 파일을 쓰지 않고 검증만
"""
import argparse
import csv
import datetime
import io
import json
import os
import sys
import unicodedata

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
PRODUCTS = os.path.join(HERE, "products.csv")
REVIEWS = os.path.join(HERE, "reviews.json")
DETAILS = os.path.join(HERE, "product_details.json")
# 시드 SQL 은 서버 jar 와 운영 DB 초기화에 들어가지 않게 src/main/resources 밖에 둔다. 로컬 DB 와 테스트 DB 만 읽는다.
OUT_DIR = os.path.join(ROOT, "server", "db-seed")
PRODUCT_SQL = os.path.join(OUT_DIR, "03_seed_product.sql")
REVIEW_SQL = os.path.join(OUT_DIR, "04_seed_review.sql")
DETAIL_SQL = os.path.join(OUT_DIR, "06_seed_product_detail.sql")

# 02_seed_base.sql 의 시연 계정과 같은 비밀번호 해시 (비밀번호는 저장소 밖에서 따로 공유). 후기 작성자는 로그인할 일이 없다.
DEMO_PASSWORD_HASH = "$2a$10$cTRGm573MEUCwHWsOdUWK.AI4oc8.hKar1yknHGsprG/ittCGLtEy"
REVIEWER_MIN_ID = 100  # 02_seed_base.sql 의 계정(2~4)과 겹치지 않게
SUMMARY_MIN_REVIEWS = 5
REVIEW_CONTENT_MAX = 1000

# 01_schema.sql 의 product 컬럼 길이
LIMITS = {"name": 100, "category": 30, "zone": 30, "unit_desc": 50,
          "unit_basis": 20, "image_url": 500, "tags": 500}
ZONES = {"상온", "냉장", "냉동"}
SHARE_UNIT_MIN = 2  # 01_schema.sql 의 ck_product_share_unit 과 같은 값
BATCH = 50  # INSERT 한 문장에 넣을 행 수
NOTICE_NAME_MAX = 100  # 01_schema.sql 의 product_notice.name 길이
TEXT_MAX_BYTES = 65535  # MySQL TEXT 최대 바이트


def clean(s):
    """앞뒤 공백(전각 공백 　 포함)을 지우고 NFC 로 맞춘다."""
    return unicodedata.normalize("NFC", (s or "").strip())


def norm_unit_basis(s):
    """'100G' → '100g', '10㎖' 그대로, '개　　　' → '개'."""
    s = clean(s)
    return s.replace("KG", "kg").replace("G", "g").replace("ML", "ml")


def norm_tags(s):
    """쉼표 구분 태그: 공백 제거, 빈 값·중복 제거, 순서 유지."""
    seen, out = set(), []
    for t in (clean(x) for x in (s or "").split(",")):
        if t and t not in seen:
            seen.add(t)
            out.append(t)
    return ",".join(out)


def sql_str(s):
    if s is None or s == "":
        return "NULL"
    return "'" + s.replace("\\", "\\\\").replace("'", "''") + "'"


def sql_text(s):
    """여러 줄 글자. 줄바꿈을 \\n 으로 적어 한 행이 SQL 한 줄에 들어가게 한다 (sql_str 이 역슬래시를 먼저 겹쳐 둔다)."""
    return sql_str(s).replace("\n", "\\n")


def sql_int(s):
    return str(int(s)) if s not in (None, "") else "NULL"


def read_rows():
    with open(PRODUCTS, encoding="utf-8-sig", newline="") as f:
        text = f.read()
    reader = csv.DictReader(io.StringIO(text))
    return reader.fieldnames, list(reader), "\r\n" if "\r\n" in text else "\n"


def assign_ids(rows):
    """빈 id 에 번호를 붙인다. 바뀐 행 수를 돌려준다."""
    used = [int(r["id"]) for r in rows if clean(r["id"])]
    next_id = max(used, default=0) + 1
    assigned = 0
    for r in rows:
        if not clean(r["id"]):
            r["id"] = str(next_id)
            next_id += 1
            assigned += 1
    return assigned


def validate(rows):
    errors = []
    ids, codes = set(), set()
    for n, r in enumerate(rows, start=2):  # 2 = 머리글 다음 줄
        where = f"products.csv:{n} ({r.get('source_code') or r.get('name')})"
        if not clean(r["id"]).isdigit():
            errors.append(f"{where}: id 가 숫자가 아님")
        elif r["id"] in ids:
            errors.append(f"{where}: id {r['id']} 중복")
        ids.add(r["id"])
        code = clean(r["source_code"])
        if code:
            if code in codes:
                errors.append(f"{where}: source_code 중복")
            codes.add(code)
        if clean(r["include"]).upper() != "TRUE":
            continue
        for col in ("name", "category", "zone", "price", "unit_desc"):
            if not clean(r[col]):
                errors.append(f"{where}: {col} 가 비어 있음")
        if clean(r["zone"]) and clean(r["zone"]) not in ZONES:
            errors.append(f"{where}: zone '{r['zone']}' 는 {sorted(ZONES)} 중 하나여야 함")
        if not clean(r["price"]).isdigit() or int(clean(r["price"])) <= 0:
            errors.append(f"{where}: price '{r['price']}' 가 양의 정수가 아님")
        if clean(r["unit_price"]) and not clean(r["unit_price"]).isdigit():
            errors.append(f"{where}: unit_price '{r['unit_price']}' 가 정수가 아님")
        share = clean(r["share_unit_count"])
        if share and (not share.isdigit() or int(share) < SHARE_UNIT_MIN):
            errors.append(f"{where}: share_unit_count '{share}' 는 비워 두거나 {SHARE_UNIT_MIN} 이상의 정수여야 함")
        for col, limit in LIMITS.items():
            if len(clean(r[col])) > limit:
                errors.append(f"{where}: {col} 길이 {len(clean(r[col]))} > {limit}")
    return errors


def product_values(r):
    unit_price = clean(r["unit_price"])
    unit_basis = norm_unit_basis(r["unit_basis"])
    if not unit_price or not unit_basis:  # 둘 중 하나만 있으면 표시할 수 없으므로 둘 다 비운다
        unit_price, unit_basis = "", ""
    return "(" + ", ".join([
        sql_int(clean(r["id"])),
        sql_str(clean(r["name"])),
        sql_str(clean(r["category"])),
        sql_str(clean(r["zone"])),
        sql_int(clean(r["price"])),
        sql_str(clean(r["unit_desc"])),
        sql_int(unit_price),
        sql_str(unit_basis),
        sql_int(clean(r["share_unit_count"])),
        sql_str(clean(r["image_url"])),
        sql_str(norm_tags(r["tags"])),
    ]) + ")"


def build_product_sql(rows):
    included = sorted((r for r in rows if clean(r["include"]).upper() == "TRUE"),
                      key=lambda r: int(r["id"]))
    lines = [
        "-- =====================================================================",
        "-- BigCart 시드: 상품",
        "-- scripts/seed/build_seed.py 가 scripts/seed/products.csv 로 생성한 파일. 직접 고치지 않는다.",
        f"-- 상품 {len(included)}개. 가격은 products.csv 의 collected_at 날짜에 수집한 값.",
        "-- =====================================================================",
        "",
        "USE bigcart;",
        "SET NAMES utf8mb4;",
        "",
    ]
    cols = "(id, name, category, zone, price, unit_desc, unit_price, unit_basis, share_unit_count, image, tags)"
    for i in range(0, len(included), BATCH):
        chunk = included[i:i + BATCH]
        lines.append(f"INSERT INTO product {cols} VALUES")
        lines.append(",\n".join("  " + product_values(r) for r in chunk) + ";")
        lines.append("")
    return "\n".join(lines), len(included)


def load_reviews():
    with open(REVIEWS, encoding="utf-8") as f:
        return json.load(f)


def validate_reviews(data, rows):
    errors = []
    products = {clean(r["id"]): r for r in rows if clean(r["include"]).upper() == "TRUE"}
    reviewers, emails = {}, set()
    for u in data.get("reviewers", []):
        uid = u.get("id")
        if not isinstance(uid, int) or uid < REVIEWER_MIN_ID:
            errors.append(f"reviewers: id {uid} 는 {REVIEWER_MIN_ID} 이상의 정수여야 함")
        if uid in reviewers:
            errors.append(f"reviewers: id {uid} 중복")
        if u.get("email") in emails:
            errors.append(f"reviewers: email {u.get('email')} 중복")
        for col in ("email", "name", "phone"):
            if not clean(u.get(col)):
                errors.append(f"reviewers: id {uid} 의 {col} 가 비어 있음")
        reviewers[uid] = u
        emails.add(u.get("email"))

    counts = {}
    for p in data.get("products", []):
        pid = str(p.get("product_id"))
        where = f"reviews.json product_id {pid}"
        row = products.get(pid)
        if row is None:
            errors.append(f"{where}: products.csv 에 없거나 include=FALSE 인 상품")
            continue
        if clean(p.get("product_name")) != clean(row["name"]):
            errors.append(f"{where}: product_name '{p.get('product_name')}' 이 products.csv 의 '{row['name']}' 과 다름")
        seen = set()
        for i, rv in enumerate(p.get("reviews", []), start=1):
            w = f"{where} #{i}"
            if rv.get("reviewer") not in reviewers:
                errors.append(f"{w}: reviewer {rv.get('reviewer')} 가 reviewers 에 없음")
            if rv.get("reviewer") in seen:
                errors.append(f"{w}: 같은 작성자가 같은 상품에 후기를 두 번 씀")
            seen.add(rv.get("reviewer"))
            if rv.get("rating") not in (1, 2, 3, 4, 5):
                errors.append(f"{w}: rating 은 1~5 정수여야 함")
            content = clean(rv.get("content"))
            if not content or len(content) > REVIEW_CONTENT_MAX:
                errors.append(f"{w}: content 는 1~{REVIEW_CONTENT_MAX}자여야 함")
            try:
                datetime.date.fromisoformat(rv.get("date", ""))
            except ValueError:
                errors.append(f"{w}: date '{rv.get('date')}' 는 YYYY-MM-DD 여야 함")
        counts[pid] = counts.get(pid, 0) + len(p.get("reviews", []))

    for pid, r in products.items():
        if clean(r["demo_review"]).upper() == "TRUE" and counts.get(pid, 0) < SUMMARY_MIN_REVIEWS:
            errors.append(f"products.csv id {pid}: demo_review=TRUE 인데 후기가 "
                          f"{counts.get(pid, 0)}개 (최소 {SUMMARY_MIN_REVIEWS})")
    return errors


def build_review_sql(data):
    reviewers = sorted(data["reviewers"], key=lambda u: u["id"])
    reviews = []
    for p in sorted(data["products"], key=lambda p: p["product_id"]):
        for rv in sorted(p["reviews"], key=lambda rv: (rv["date"], rv["reviewer"])):
            reviews.append((p["product_id"], rv))
    lines = [
        "-- =====================================================================",
        "-- BigCart 시드: A02 요약 시연용 가상 후기 (is_seed = TRUE)",
        "-- scripts/seed/build_seed.py 가 scripts/seed/reviews.json 으로 생성한 파일. 직접 고치지 않는다.",
        f"-- 후기 작성자 {len(reviewers)}명, 상품 {len(data['products'])}개에 후기 {len(reviews)}개.",
        "-- =====================================================================",
        "",
        "USE bigcart;",
        "SET NAMES utf8mb4;",
        "",
        "-- 후기 작성자 계정 (02_seed_base.sql 과 같은 시연용 비밀번호 해시. 로그인에는 쓰지 않는다)",
        "INSERT INTO users (id, email, password_hash, name, phone, role) VALUES",
        ",\n".join(
            f"  ({u['id']}, {sql_str(clean(u['email']))}, {sql_str(DEMO_PASSWORD_HASH)}, "
            f"{sql_str(clean(u['name']))}, {sql_str(clean(u['phone']))}, 'CUSTOMER')"
            for u in reviewers) + ";",
        "",
        "INSERT INTO review (user_id, product_id, order_item_id, rating, content, is_seed, created_at, updated_at) VALUES",
        ",\n".join(
            f"  ({rv['reviewer']}, {pid}, NULL, {rv['rating']}, {sql_str(clean(rv['content']))}, TRUE, "
            f"'{rv['date']} 12:00:00', '{rv['date']} 12:00:00')"
            for pid, rv in reviews) + ";",
        "",
        "-- 상품 평점과 후기 수는 수집한 사이트 값이 아니라 우리 후기로 계산한다",
        "UPDATE product p",
        "  JOIN (SELECT product_id, COUNT(*) AS cnt, ROUND(AVG(rating), 1) AS avg_rating",
        "          FROM review GROUP BY product_id) r ON r.product_id = p.id",
        "   SET p.review_count = r.cnt, p.rating_avg = r.avg_rating;",
        "",
    ]
    return "\n".join(lines), len(reviewers), len(reviews)


def load_details():
    with open(DETAILS, encoding="utf-8") as f:
        return json.load(f)


def detail_rows(details, rows):
    """(설명 행 [(id, content)], 고시 행 [(id, seq, name, value)], 오류). 상품 id 순, 고시는 코스트코 표시 순서."""
    ids = {clean(r["source_code"]): int(r["id"]) for r in rows
           if clean(r["source_code"]) and clean(r["include"]).upper() == "TRUE" and clean(r["id"]).isdigit()}
    errors, descriptions, notices = [], [], []
    for code, item in details.items():
        where = f"product_details.json {code}"
        if code not in ids:
            errors.append(f"{where}: products.csv 에 없거나 include=FALSE 인 source_code")
            continue
        pid = ids[code]
        content = item.get("description")
        if content is not None:
            if not content.strip():
                errors.append(f"{where}: description 이 비어 있음 (없으면 키를 뺀다)")
            elif len(content.encode("utf-8")) > TEXT_MAX_BYTES:
                errors.append(f"{where}: description 이 {TEXT_MAX_BYTES}바이트를 넘음")
            else:
                descriptions.append((pid, content))
        for seq, n in enumerate(item.get("notices", []), start=1):
            name, value = n.get("name") or "", n.get("value") or ""
            if not name.strip() or not value.strip():
                errors.append(f"{where} 고시 #{seq}: name, value 가 비어 있으면 안 됨")
            elif len(name) > NOTICE_NAME_MAX:
                errors.append(f"{where} 고시 #{seq}: name 길이 {len(name)} > {NOTICE_NAME_MAX}")
            elif len(value.encode("utf-8")) > TEXT_MAX_BYTES:
                errors.append(f"{where} 고시 #{seq}: value 가 {TEXT_MAX_BYTES}바이트를 넘음")
            else:
                notices.append((pid, seq, name, value))
        if not content and not item.get("notices"):
            errors.append(f"{where}: description, notices 가 둘 다 없음 (그런 상품은 뺀다)")
    descriptions.sort()
    notices.sort(key=lambda n: (n[0], n[1]))
    return descriptions, notices, errors


def build_detail_sql(descriptions, notices):
    products = len({d[0] for d in descriptions} | {n[0] for n in notices})
    lines = [
        "-- =====================================================================",
        "-- BigCart 시드: 상품 상세 (설명, 상품정보제공 고시)",
        "-- scripts/seed/build_seed.py 가 scripts/seed/product_details.json 으로 생성한 파일. 직접 고치지 않는다.",
        f"-- 상품 {products}개: 설명 {len(descriptions)}개, 고시 {len(notices)}항목. 코스트코 몰에서 받아 배송 안내를 뺀 글자.",
        "-- 두 테이블을 비우고 다시 넣으므로 여러 번 실행해도 결과가 같다.",
        "-- 운영 DB: 테이블은 Flyway 가 만든다. 예전에는 db-archive/migrations/2026-12-21_product_detail.sql 로 만들었다.",
        "-- =====================================================================",
        "",
        "USE bigcart;",
        "SET NAMES utf8mb4;",
        "",
        "START TRANSACTION;",
        "DELETE FROM product_notice;",
        "DELETE FROM product_description;",
        "",
    ]
    for i in range(0, len(descriptions), BATCH):
        lines.append("INSERT INTO product_description (product_id, content) VALUES")
        lines.append(",\n".join(f"  ({pid}, {sql_text(content)})"
                                for pid, content in descriptions[i:i + BATCH]) + ";")
        lines.append("")
    for i in range(0, len(notices), BATCH):
        lines.append("INSERT INTO product_notice (product_id, seq, name, value) VALUES")
        lines.append(",\n".join(f"  ({pid}, {seq}, {sql_str(name)}, {sql_text(value)})"
                                for pid, seq, name, value in notices[i:i + BATCH]) + ";")
        lines.append("")
    lines += ["COMMIT;", ""]
    return "\n".join(lines), products


def write_rows(fieldnames, rows, newline):
    buf = io.StringIO()
    w = csv.DictWriter(buf, fieldnames=fieldnames, lineterminator=newline)
    w.writeheader()
    w.writerows(rows)
    with open(PRODUCTS, "w", encoding="utf-8-sig", newline="") as f:
        f.write(buf.getvalue())


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true", help="검증만 하고 파일은 쓰지 않음")
    args = ap.parse_args()

    fieldnames, rows, newline = read_rows()
    assigned = assign_ids(rows)
    reviews = load_reviews()
    descriptions, notices, detail_errors = detail_rows(load_details(), rows)
    errors = validate(rows) + validate_reviews(reviews, rows) + detail_errors
    if errors:
        print(f"검증 실패 {len(errors)}건:")
        for e in errors:
            print("  " + e)
        sys.exit(1)

    product_sql, count = build_product_sql(rows)
    review_sql, n_users, n_reviews = build_review_sql(reviews)
    detail_sql, n_detail = build_detail_sql(descriptions, notices)
    if args.check:
        print(f"검증 통과: 상품 {count}개 (새로 붙일 id {assigned}개), "
              f"후기 작성자 {n_users}명, 후기 {n_reviews}개, "
              f"상세 상품 {n_detail}개 (설명 {len(descriptions)}개, 고시 {len(notices)}항목). 파일은 쓰지 않음")
        return
    if assigned:
        write_rows(fieldnames, rows, newline)
        print(f"products.csv: 빈 id {assigned}개에 번호를 붙임")
    os.makedirs(OUT_DIR, exist_ok=True)
    for path, sql, msg in ((PRODUCT_SQL, product_sql, f"상품 {count}개"),
                           (REVIEW_SQL, review_sql, f"작성자 {n_users}명, 후기 {n_reviews}개"),
                           (DETAIL_SQL, detail_sql,
                            f"상세 상품 {n_detail}개, 설명 {len(descriptions)}개, 고시 {len(notices)}항목")):
        with open(path, "w", encoding="utf-8", newline="\n") as f:
            f.write(sql)
        print(f"생성: {os.path.relpath(path, ROOT)} ({msg})")


if __name__ == "__main__":
    main()
