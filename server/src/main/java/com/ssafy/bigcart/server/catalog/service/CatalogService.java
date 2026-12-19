package com.ssafy.bigcart.server.catalog.service;

import com.ssafy.bigcart.server.catalog.dto.CatalogDto;

/** 온디바이스 AI(A01)에 내려줄 카탈로그 스냅샷. */
public interface CatalogService {

    /**
     * 지금 catalog_version 을 정한 뒤 수령 완료된 주문이 있으면 버전을 1 올린다.
     * 수령 완료 때 오르는 인기도(total_order_count)를 앱 캐시에 하루 한 번 반영하려고 새벽 4시에 돈다.
     */
    void bumpVersionIfPopularityChanged();

    /** app_setting.catalog_version 값. 상품 데이터가 바뀌면 이 값을 올린다. */
    long getCurrentVersion();

    /** AI 가 추천해도 되는 상품 목록과 현재 버전. */
    CatalogDto getSnapshot();
}
