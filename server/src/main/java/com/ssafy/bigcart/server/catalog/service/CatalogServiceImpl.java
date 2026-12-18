package com.ssafy.bigcart.server.catalog.service;

import com.ssafy.bigcart.server.catalog.dto.CatalogDto;
import com.ssafy.bigcart.server.catalog.dto.CatalogItemDto;
import com.ssafy.bigcart.server.product.dto.ProductDto;
import com.ssafy.bigcart.server.product.mapper.ProductMapper;
import com.ssafy.bigcart.server.setting.SettingKey;
import com.ssafy.bigcart.server.setting.mapper.AppSettingMapper;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CatalogServiceImpl implements CatalogService {

    /**
     * A01 스냅샷에서 빼는 카테고리.
     * 푸드코트 메뉴는 진열대에서 집는 상품이 아니라 카운터에서 주문하는 메뉴라서,
     * 별도 주문 흐름이 생기기 전까지 AI 가 장바구니에 담지 않도록 뺀다.
     * 이 목록을 바꾸면 스냅샷 내용이 바뀌므로 app_setting.catalog_version 도 함께 올린다.
     */
    static final List<String> EXCLUDED_CATEGORIES = List.of("푸드코트");

    private final ProductMapper productMapper;
    private final AppSettingMapper appSettingMapper;

    public CatalogServiceImpl(ProductMapper productMapper, AppSettingMapper appSettingMapper) {
        this.productMapper = productMapper;
        this.appSettingMapper = appSettingMapper;
    }

    @Override
    public long getCurrentVersion() {
        String value = appSettingMapper.selectValue(SettingKey.CATALOG_VERSION);
        if (value == null) {
            throw new IllegalStateException("app_setting.catalog_version is missing");
        }
        return Long.parseLong(value.trim());
    }

    @Override
    public CatalogDto getSnapshot() {
        long version = getCurrentVersion();
        List<CatalogItemDto> items = productMapper.selectAllExcludingCategories(EXCLUDED_CATEGORIES).stream()
                .map(CatalogServiceImpl::toItem)
                .toList();
        return new CatalogDto(version, items);
    }

    static CatalogItemDto toItem(ProductDto p) {
        return new CatalogItemDto(
                p.getId(),
                p.getName(),
                p.getCategory(),
                p.getPrice(),
                p.getUnitDesc(),
                p.getTotalOrderCount(),
                splitTags(p.getTags()),
                p.getImage());
    }

    static List<String> splitTags(String tags) {
        if (tags == null || tags.isBlank()) {
            return List.of();
        }
        return Arrays.stream(tags.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
