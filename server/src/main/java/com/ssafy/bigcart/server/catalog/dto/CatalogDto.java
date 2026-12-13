package com.ssafy.bigcart.server.catalog.dto;

import java.util.List;

/** GET /api/catalog 응답 본문. JSON 필드 이름은 안드로이드 core 의 CatalogResponse 와 같다. */
public record CatalogDto(long version, List<CatalogItemDto> items) {
}
