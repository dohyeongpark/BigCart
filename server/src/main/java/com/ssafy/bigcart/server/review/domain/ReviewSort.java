package com.ssafy.bigcart.server.review.domain;

import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import java.util.Locale;

/**
 * 후기 목록 정렬. 값마다 ORDER BY 절을 갖고 있고, 매퍼 XML 은 이 값만 그대로(${}) 넣는다.
 * 요청 문자열은 {@link #from(String)} 으로만 바꾸므로 SQL 에 사용자 입력이 들어가지 않는다.
 */
public enum ReviewSort {
    /** 최신순 (기본) */
    LATEST("r.created_at DESC, r.id DESC"),
    /** 별점 높은 순, 같으면 최신순 */
    HIGHEST("r.rating DESC, r.created_at DESC, r.id DESC"),
    /** 별점 낮은 순, 같으면 최신순 */
    LOWEST("r.rating ASC, r.created_at DESC, r.id DESC");

    private final String orderBy;

    ReviewSort(String orderBy) {
        this.orderBy = orderBy;
    }

    /** 매퍼 XML 의 ORDER BY 에 들어가는 절. review 테이블 별칭은 r 이다. */
    public String getOrderBy() {
        return orderBy;
    }

    /** sort 쿼리 값을 대소문자 구분 없이 읽는다. 비어 있으면 LATEST, 모르는 값이면 INVALID_INPUT. */
    public static ReviewSort from(String value) {
        if (value == null || value.isBlank()) {
            return LATEST;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "sort 는 LATEST·HIGHEST·LOWEST 중 하나여야 해요.");
        }
    }
}
