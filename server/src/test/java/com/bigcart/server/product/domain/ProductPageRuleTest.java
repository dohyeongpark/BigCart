package com.bigcart.server.product.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import org.junit.jupiter.api.Test;

class ProductPageRuleTest {

    @Test
    void 첫_페이지와_최대_크기는_받는다() {
        assertThatCode(() -> ProductPageRule.validate(0, 1)).doesNotThrowAnyException();
        assertThatCode(() -> ProductPageRule.validate(0, ProductPageRule.MAX_PAGE_SIZE)).doesNotThrowAnyException();
    }

    @Test
    void 페이지나_크기가_범위를_벗어나면_INVALID_INPUT이다() {
        assertThatThrownBy(() -> ProductPageRule.validate(-1, 10))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);
        assertThatThrownBy(() -> ProductPageRule.validate(0, 0))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> ProductPageRule.validate(0, ProductPageRule.MAX_PAGE_SIZE + 1))
                .isInstanceOf(BusinessException.class);
    }
}
