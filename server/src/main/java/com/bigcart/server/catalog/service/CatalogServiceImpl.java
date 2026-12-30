package com.bigcart.server.catalog.service;

import com.bigcart.server.catalog.dto.CatalogDto;
import com.bigcart.server.catalog.dto.CatalogItemDto;
import com.bigcart.server.product.dto.ProductDto;
import com.bigcart.server.product.mapper.ProductMapper;
import com.bigcart.server.setting.SettingKey;
import com.bigcart.server.setting.mapper.AppSettingMapper;
import java.util.Arrays;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CatalogServiceImpl implements CatalogService {

    private static final Logger log = LoggerFactory.getLogger(CatalogServiceImpl.class);

    /**
     * A01 스냅샷에서 빼는 카테고리.
     * 푸드코트 메뉴는 진열대에서 집는 상품이 아니라 카운터에서 주문하는 메뉴라서,
     * 별도 주문 흐름이 생기기 전까지 AI 가 장바구니에 담지 않도록 뺀다.
     * 이 목록을 바꾸면 스냅샷 내용이 바뀌므로 app_setting.catalog_version 도 함께 올린다.
     */
    static final List<String> EXCLUDED_CATEGORIES = List.of("푸드코트");

    private final ProductMapper productMapper;
    private final AppSettingMapper appSettingMapper;

    /**
     * 마지막으로 만든 스냅샷. 처음에는 null.
     * 버전과 상품 목록이 바뀌지 않는 객체 하나에 같이 들어 있어서, 여러 요청이 동시에 바꿔 넣어도 버전과 내용이 엇갈린 짝은 생기지 않는다.
     */
    private volatile CatalogDto cached;

    public CatalogServiceImpl(ProductMapper productMapper, AppSettingMapper appSettingMapper) {
        this.productMapper = productMapper;
        this.appSettingMapper = appSettingMapper;
    }

    /** app_setting.catalog_version 값. */
    private long currentVersion() {
        String value = appSettingMapper.selectValue(SettingKey.CATALOG_VERSION);
        if (value == null) {
            throw new IllegalStateException("app_setting.catalog_version is missing");
        }
        return Long.parseLong(value.trim());
    }

    /** 매 주문마다 올리면 앱이 카탈로그를 너무 자주 다시 받아서 하루 한 번(새벽 4시) 모아서 올린다. */
    @Override
    @Transactional
    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    public void bumpVersionIfPopularityChanged() {
        if (appSettingMapper.bumpCatalogVersionIfOrdersCompleted() > 0) {
            log.info("수령 완료된 주문이 있어 catalog_version 을 {} 로 올렸습니다", currentVersion());
        }
    }

    /**
     * 요청마다 DB 에서 버전만 읽고, 둔 스냅샷의 버전과 같으면 그것을 준다. 다르면(올랐든 내렸든) 상품 목록을 읽어 새로 만든다.
     *
     * <p>버전과 상품 목록은 한 트랜잭션(REPEATABLE READ)에서 읽는다. 그래서 스냅샷의 내용은 그 버전을 읽은 시점의 것이고,
     * 읽는 사이에 버전이 오르면서 바뀐 상품이 섞이지 않는다. 버전이 바뀌는 순간 여러 요청이 저마다 새로 만들 수 있지만
     * (드문 일이라 막지 않는다), 각 요청은 자기가 읽은 버전의 스냅샷만 돌려주고, 늦게 끝난 옛 버전이 자리를 차지해도
     * 다음 요청이 버전이 다른 것을 보고 다시 만든다.
     */
    @Override
    public CatalogDto getSnapshot() {
        long version = currentVersion();
        CatalogDto snapshot = cached;
        if (snapshot != null && snapshot.version() == version) {
            return snapshot;
        }
        List<CatalogItemDto> items = productMapper.selectAllExcludingCategories(EXCLUDED_CATEGORIES).stream()
                .map(CatalogServiceImpl::toItem)
                .toList();
        snapshot = new CatalogDto(version, items);
        cached = snapshot;
        return snapshot;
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
