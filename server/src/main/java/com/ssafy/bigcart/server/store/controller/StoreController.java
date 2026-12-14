package com.ssafy.bigcart.server.store.controller;

import com.ssafy.bigcart.server.store.dto.StoreDto;
import com.ssafy.bigcart.server.store.service.StoreService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Store", description = "매장 (인증 없음)")
@RestController
@RequestMapping("/api/stores")
public class StoreController {

    private final StoreService storeService;

    public StoreController(StoreService storeService) {
        this.storeService = storeService;
    }

    @Operation(summary = "매장 목록", description = "코스트코 대구점·대구혁신도시점. 위치·전화 포함")
    @GetMapping
    public List<StoreDto> getStores() {
        return storeService.getStores();
    }
}
