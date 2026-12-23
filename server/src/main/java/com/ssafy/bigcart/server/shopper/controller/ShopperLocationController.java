package com.ssafy.bigcart.server.shopper.controller;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.LoginUser;
import com.ssafy.bigcart.server.shopper.dto.ShopperLocationRequestDto;
import com.ssafy.bigcart.server.shopper.dto.ShopperLocationResponseDto;
import com.ssafy.bigcart.server.shopper.service.ShopperLocationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 배송 중인 쇼퍼의 위치. 경로는 앱 core/network/api/ShopperApi.kt 와 같다. */
@Tag(name = "Shopper Location", description = "배송 중 쇼퍼 위치 (고객 배달 현황용)")
@RestController
@RequestMapping("/api/shopper/location")
public class ShopperLocationController {

    private final ShopperLocationService service;

    public ShopperLocationController(ShopperLocationService service) {
        this.service = service;
    }

    @Operation(summary = "배송 중 내 위치 보내기",
            description = "쇼퍼 앱이 배송 중에 10초마다 부른다. 위치를 못 얻었으면 latitude·longitude 를 둘 다 null 로 보낸다. "
                    + "배송 중인 주문이 없으면 위치를 버리고 delivering=false 로 답하며, 앱은 보내기를 멈춘다. "
                    + "좌표가 하나만 있거나 범위를 벗어나면 INVALID_INPUT. 좌표는 고객에게 주지 않고 진행률 계산에만 쓴다")
    @PostMapping
    public ShopperLocationResponseDto report(@LoginUser AuthUser user,
                                             @RequestBody(required = false) ShopperLocationRequestDto request) {
        return service.report(user, request);
    }
}
