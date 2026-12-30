package com.bigcart.server.product.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ProductSearchRuleTest {

    @Test
    void 앞뒤_공백을_떼고_빈_값은_null로_본다() {
        assertThat(ProductSearchRule.normalize("  우유 ")).isEqualTo("우유");
        assertThat(ProductSearchRule.normalize("흰 우유")).isEqualTo("흰 우유");
        assertThat(ProductSearchRule.normalize(null)).isNull();
        assertThat(ProductSearchRule.normalize("")).isNull();
        assertThat(ProductSearchRule.normalize("   ")).isNull();
    }

    @Test
    void 길이는_한도까지_되고_한_글자라도_넘으면_안_된다() {
        int max = ProductSearchRule.MAX_KEYWORD_LENGTH;

        assertThat(ProductSearchRule.isLongerThan("가".repeat(max), max)).isFalse();
        assertThat(ProductSearchRule.isLongerThan("가".repeat(max + 1), max)).isTrue();
        assertThat(ProductSearchRule.isLongerThan(null, max)).isFalse();
    }

    @Test
    void 이모지는_char_두_개여도_한_글자로_센다() {
        int max = ProductSearchRule.MAX_KEYWORD_LENGTH;
        String emoji = "🥛";
        assertThat(emoji.length()).isEqualTo(2);

        assertThat(ProductSearchRule.isLongerThan(emoji.repeat(max), max)).isFalse();
        assertThat(ProductSearchRule.isLongerThan(emoji.repeat(max + 1), max)).isTrue();
    }

    @Test
    void LIKE_특수_문자와_이스케이프_글자_앞에_이스케이프_글자를_붙인다() {
        assertThat(ProductSearchRule.escapeLike("%")).isEqualTo("!%");
        assertThat(ProductSearchRule.escapeLike("_")).isEqualTo("!_");
        assertThat(ProductSearchRule.escapeLike("!")).isEqualTo("!!");
        assertThat(ProductSearchRule.escapeLike("100%_할인!")).isEqualTo("100!%!_할인!!");
        assertThat(ProductSearchRule.escapeLike("!%")).isEqualTo("!!!%");
    }

    @Test
    void 역슬래시와_따옴표와_보통_글자는_그대로_둔다() {
        // 이스케이프 글자를 ! 로 정해 두면 역슬래시는 LIKE 에서 보통 글자다. 따옴표는 #{} 바인딩이 처리한다.
        assertThat(ProductSearchRule.escapeLike("a\\b")).isEqualTo("a\\b");
        assertThat(ProductSearchRule.escapeLike("it's \"x\"")).isEqualTo("it's \"x\"");
        assertThat(ProductSearchRule.escapeLike("흰 우유 1L")).isEqualTo("흰 우유 1L");
        assertThat(ProductSearchRule.escapeLike("")).isEmpty();
        assertThat(ProductSearchRule.escapeLike(null)).isNull();
    }
}
