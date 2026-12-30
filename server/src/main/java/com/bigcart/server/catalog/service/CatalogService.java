package com.bigcart.server.catalog.service;

import com.bigcart.server.catalog.dto.CatalogDto;

/** 온디바이스 AI(A01)에 내려줄 카탈로그 스냅샷. */
public interface CatalogService {

    /**
     * 지금 catalog_version 을 정한 뒤 수령 완료된 주문이 있으면 버전을 1 올린다.
     * 수령 완료 때 오르는 인기도(total_order_count)를 앱 캐시에 하루 한 번 반영하려고 새벽 4시에 돈다.
     */
    void bumpVersionIfPopularityChanged();

    /**
     * AI 가 추천해도 되는 상품 목록과 현재 버전(app_setting.catalog_version).
     *
     * <p>스냅샷은 버전마다 한 번만 만들어 메모리에 둔다. 버전이 같은 동안에는 DB 의 상품이 바뀌어도 둔 것을 그대로 준다.
     * 그래서 상품 데이터를 바꾸면 반드시 버전도 올린다. 올리지 않으면 서버를 다시 띄울 때까지 옛 내용이 나간다.
     * 인기도(누적 주문 수)는 {@link #bumpVersionIfPopularityChanged()} 가 버전을 올릴 때 반영된다.
     */
    CatalogDto getSnapshot();
}
