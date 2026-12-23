package com.ssafy.bigcart.server.shopper.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.order.domain.DeliveryProgress;
import com.ssafy.bigcart.server.shopper.dto.ShopperLocationRequestDto;
import com.ssafy.bigcart.server.shopper.dto.ShopperLocationResponseDto;

/**
 * 배송 중인 쇼퍼의 위치. 고객 주문 상세의 배달 현황(쇼퍼가 몇 % 왔는지)을 계산하는 데만 쓰고, 좌표는 고객에게 주지 않는다.
 * 쇼퍼마다 마지막 위치 하나만 서버 메모리에 둔다. 서버를 다시 켜면 다음 위치가 올 때까지 시간으로 추정한다.
 */
public interface ShopperLocationService {

    /**
     * 쇼퍼 앱이 배송 중에 10초마다 부른다. 배송 중(DELIVERING)인 주문이 있을 때만 위치를 기억한다.
     * 배송 중인 주문이 없으면 기억한 위치를 지우고 delivering=false 로 답한다.
     * 좌표가 하나만 있거나 범위를 벗어나면 INVALID_INPUT.
     */
    ShopperLocationResponseDto report(AuthUser user, ShopperLocationRequestDto request);

    /** 쇼퍼가 마지막으로 보낸 위치와 그 뒤 지난 시간. 받은 적이 없으면 null. */
    DeliveryProgress.Fix lastFix(Long shopperId);
}
