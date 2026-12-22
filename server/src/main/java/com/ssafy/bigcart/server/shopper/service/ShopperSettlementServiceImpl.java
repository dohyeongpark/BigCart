package com.ssafy.bigcart.server.shopper.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.Role;
import com.ssafy.bigcart.server.shopper.dto.ShopperSettlementDto;
import com.ssafy.bigcart.server.shopper.mapper.ShopperOrderMapper;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 완료한 주문에서 그때그때 계산하고 따로 저장하지 않는다. 배달을 완료하면 바로 정산 내역에 들어간다.
 * 소분 구매는 배송지마다 주문이 따로라 주문 한 건이 곧 배달 한 건이다.
 */
@Service
public class ShopperSettlementServiceImpl implements ShopperSettlementService {

    /**
     * 배달 한 건의 정산 금액. 상품값과 대행 수수료는 넣지 않는다.
     * 고객이 낸 배송비(orders.delivery_fee)와 별개로 고정이라 할증 주문도 같다.
     */
    static final int AMOUNT_PER_DELIVERY = 3500;

    private final ShopperOrderMapper mapper;

    public ShopperSettlementServiceImpl(ShopperOrderMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    @Transactional(readOnly = true)
    public ShopperSettlementDto getSettlement(AuthUser user) {
        user.requireRole(Role.SHOPPER);
        List<ShopperSettlementDto.Item> deliveries = mapper.selectCompletedOrders(user.id()).stream()
                .map(o -> new ShopperSettlementDto.Item(o.getId(), AMOUNT_PER_DELIVERY, o.getCompletedAt(),
                        ShopperOrderServiceImpl.destination(o), o.getSplitRoomTitle()))
                .toList();
        return new ShopperSettlementDto(AMOUNT_PER_DELIVERY, deliveries.size(),
                Math.multiplyExact(AMOUNT_PER_DELIVERY, deliveries.size()), deliveries);
    }
}
