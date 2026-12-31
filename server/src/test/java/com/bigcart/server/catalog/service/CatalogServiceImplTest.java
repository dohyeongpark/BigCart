package com.bigcart.server.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bigcart.server.catalog.dto.CatalogDto;
import com.bigcart.server.product.service.ProductService;
import com.bigcart.server.setting.SettingKey;
import com.bigcart.server.setting.service.SettingService;
import java.util.List;
import org.junit.jupiter.api.Test;

class CatalogServiceImplTest {

    final ProductService productService = mock(ProductService.class);
    final SettingService settingService = mock(SettingService.class);
    final CatalogServiceImpl service = new CatalogServiceImpl(productService, settingService);

    @Test
    void 버전이_같은_동안에는_상품을_한_번만_읽고_같은_스냅샷을_준다() {
        version("9");

        CatalogDto first = service.getSnapshot();
        CatalogDto second = service.getSnapshot();
        CatalogDto third = service.getSnapshot();

        assertThat(first.version()).isEqualTo(9);
        assertThat(second).isSameAs(first);
        assertThat(third).isSameAs(first);
        verify(productService, times(1)).listVisibleProducts();
        // 버전은 요청마다 DB 에서 읽는다
        verify(settingService, times(3)).findValue(SettingKey.CATALOG_VERSION);
    }

    @Test
    void 버전이_오르거나_내리면_상품을_다시_읽어_새_스냅샷을_만든다() {
        version("9");
        CatalogDto v9 = service.getSnapshot();

        version("10");
        CatalogDto v10 = service.getSnapshot();
        assertThat(v10.version()).isEqualTo(10);
        assertThat(v10).isNotSameAs(v9);
        verify(productService, times(2)).listVisibleProducts();

        version("9");
        CatalogDto back = service.getSnapshot();
        assertThat(back.version()).isEqualTo(9);
        assertThat(back).as("전에 만든 버전 9 를 다시 쓰지 않는다").isNotSameAs(v9);
        verify(productService, times(3)).listVisibleProducts();
    }

    private void version(String value) {
        when(settingService.findValue(SettingKey.CATALOG_VERSION)).thenReturn(value);
        when(productService.listVisibleProducts()).thenReturn(List.of());
    }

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
