package com.bigcart.server.product.domain;

/**
 * 상품 목록의 검색어·카테고리 규칙. Spring·DB 없이 쓴다.
 *
 * <p>검색어는 SQL 의 LIKE 패턴 안에 들어간다. LIKE 는 {@code %}(아무 글자나 여러 개)와 {@code _}(아무 글자 하나)를
 * 특수 문자로 읽기 때문에, 그대로 넣으면 "%" 를 검색했을 때 전체 상품이 나온다. {@link #escapeLike} 가 이 글자들 앞에
 * {@link #LIKE_ESCAPE} 를 붙여 글자 그대로 찾게 한다. 매퍼 XML(ProductMapper.xml)의 {@code ESCAPE '!'} 와 같은 글자여야 한다.
 */
public final class ProductSearchRule {

    /** 검색어 길이 한도(글자 수). 앱 검색 칸(ProductSearchRule.MAX_KEYWORD)과 같다. */
    public static final int MAX_KEYWORD_LENGTH = 50;

    /** 카테고리 이름 길이 한도. product.category 컬럼이 VARCHAR(30) 이라 더 긴 이름의 상품은 있을 수 없다. */
    public static final int MAX_CATEGORY_LENGTH = 30;

    /**
     * LIKE 패턴에서 다음 글자를 글자 그대로 읽게 하는 글자.
     * MySQL 기본값인 역슬래시를 쓰지 않는 이유: 역슬래시는 SQL 문자열에서도 특수 문자라 겹쳐 쓰기가 헷갈리고,
     * sql_mode 가 NO_BACKSLASH_ESCAPES 이면 기본 이스케이프 글자가 없어진다. 이 글자를 정해 두면 역슬래시는 보통 글자가 된다.
     */
    public static final char LIKE_ESCAPE = '!';

    private ProductSearchRule() {
    }

    /** 앞뒤 공백을 뗀 값. null 이거나 공백뿐이면 null(조건 없음). */
    public static String normalize(String raw) {
        return (raw == null || raw.isBlank()) ? null : raw.trim();
    }

    /** 글자 수(이모지처럼 char 두 개로 된 글자도 하나로 센다)가 한도를 넘는가. null 은 넘지 않는다. */
    public static boolean isLongerThan(String value, int maxLength) {
        return value != null && value.codePointCount(0, value.length()) > maxLength;
    }

    /** LIKE 패턴에 넣어도 글자 그대로 찾도록 {@code % _ !} 앞에 {@code !} 를 붙인다. null 은 null. */
    public static String escapeLike(String keyword) {
        if (keyword == null) {
            return null;
        }
        StringBuilder escaped = new StringBuilder(keyword.length() + 8);
        for (int i = 0; i < keyword.length(); i++) {
            char c = keyword.charAt(i);
            if (c == '%' || c == '_' || c == LIKE_ESCAPE) {
                escaped.append(LIKE_ESCAPE);
            }
            escaped.append(c);
        }
        return escaped.toString();
    }
}
