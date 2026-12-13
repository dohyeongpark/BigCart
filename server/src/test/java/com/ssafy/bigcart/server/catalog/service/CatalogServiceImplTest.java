package com.ssafy.bigcart.server.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CatalogServiceImplTest {

    @Test
    void 태그_문자열을_쉼표로_나누고_공백과_빈_태그를_없앤다() {
        assertThat(CatalogServiceImpl.splitTags(" 우유, 아침 ,,유제품 ,")).containsExactly("우유", "아침", "유제품");
    }

    @Test
    void 태그가_없으면_빈_목록을_돌려준다() {
        assertThat(CatalogServiceImpl.splitTags(null)).isEmpty();
        assertThat(CatalogServiceImpl.splitTags("  ")).isEmpty();
    }
}
