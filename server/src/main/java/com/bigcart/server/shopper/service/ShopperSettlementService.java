package com.bigcart.server.shopper.service;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.shopper.domain.SettlementPeriod;
import com.bigcart.server.shopper.dto.ShopperSettlementDto;

/** 쇼퍼 배달비 정산 (SCRUM-122). 금액을 계산해 보여 주기만 하고 송금은 하지 않는다. */
public interface ShopperSettlementService {

    ShopperSettlementDto getSettlement(AuthUser user, SettlementPeriod period);
}
