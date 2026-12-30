package com.bigcart.server.catalog.controller;

import com.bigcart.server.catalog.dto.CatalogDto;
import com.bigcart.server.catalog.service.CatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Catalog", description = "온디바이스 AI(A01)용 카탈로그 스냅샷")
@RestController
@RequestMapping("/api/catalog")
public class CatalogController {

    private final CatalogService catalogService;

    public CatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @Operation(summary = "카탈로그 스냅샷 (A01)",
            description = "앱이 가진 version 이 서버와 같으면 304 와 빈 본문을 준다. 인증 없이 호출한다. "
                    + "푸드코트 메뉴는 주문 흐름이 생길 때까지 빠진다.")
    @ApiResponse(responseCode = "200", description = "새 스냅샷")
    @ApiResponse(responseCode = "304", description = "앱 캐시가 최신")
    @GetMapping
    public ResponseEntity<CatalogDto> getCatalog(
            @Parameter(description = "앱 로컬 캐시의 카탈로그 버전. 처음이면 생략")
            @RequestParam(required = false) Long version) {
        CatalogDto snapshot = catalogService.getSnapshot();
        if (version != null && version == snapshot.version()) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED).build();
        }
        return ResponseEntity.ok(snapshot);
    }
}
