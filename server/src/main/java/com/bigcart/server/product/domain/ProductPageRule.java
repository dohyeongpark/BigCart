package com.bigcart.server.product.domain;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;

/** 상품 목록과 후기 목록이 같이 쓰는 페이지 요청 규칙. 어기면 INVALID_INPUT. */
public final class ProductPageRule {

    public static final int MAX_PAGE_SIZE = 100;

    private ProductPageRule() {
    }

    public static void validate(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(ErrorCode.INVALID_INPUT,
                    "page 는 0 이상, size 는 1~" + MAX_PAGE_SIZE + " 이어야 해요.");
        }
    }
}
