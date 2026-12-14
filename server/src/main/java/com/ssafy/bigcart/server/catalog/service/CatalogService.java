package com.ssafy.bigcart.server.catalog.service;

import com.ssafy.bigcart.server.catalog.dto.CatalogDto;

/** 온디바이스 AI(A01)에 내려줄 카탈로그 스냅샷. */
public interface CatalogService {

    /** app_setting.catalog_version 값. 상품 데이터가 바뀌면 이 값을 올린다. */
    long getCurrentVersion();

    /** AI 가 추천해도 되는 상품 목록과 현재 버전. */
    CatalogDto getSnapshot();
}
