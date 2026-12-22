package com.ssafy.bigcart.server.shopper.controller;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.LoginUser;
import com.ssafy.bigcart.server.shopper.domain.SettlementPeriod;
import com.ssafy.bigcart.server.shopper.dto.ShopperSettlementDto;
import com.ssafy.bigcart.server.shopper.service.ShopperSettlementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Shopper Settlement", description = "쇼퍼 배달비 정산")
@RestController
@RequestMapping("/api/shopper/settlements")
public class ShopperSettlementController {

    private final ShopperSettlementService service;

    public ShopperSettlementController(ShopperSettlementService service) {
        this.service = service;
    }

    @Operation(summary = "내 배달비 정산 내역",
            description = "완료한 배달 한 건마다 3,500원. 상품값과 대행 수수료는 넣지 않는다. 소분 구매는 배송지 한 곳이 한 건이다. "
                    + "period: DAY(오늘, 배달별 deliveries), WEEK(이번 주 월~일, 날짜별 groups), MONTH(이번 달, 주별 groups). 한국 날짜 기준")
    @GetMapping
    public ShopperSettlementDto getSettlement(@LoginUser AuthUser user,
                                              @RequestParam(defaultValue = "DAY") SettlementPeriod period) {
        return service.getSettlement(user, period);
    }
}
