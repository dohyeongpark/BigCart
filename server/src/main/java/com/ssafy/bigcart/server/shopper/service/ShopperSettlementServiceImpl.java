package com.ssafy.bigcart.server.shopper.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.Role;
import com.ssafy.bigcart.server.shopper.domain.SettlementPeriod;
import com.ssafy.bigcart.server.shopper.dto.ShopperOrderRowDto;
import com.ssafy.bigcart.server.shopper.dto.ShopperSettlementDto;
import com.ssafy.bigcart.server.shopper.mapper.ShopperOrderMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
    private final Clock clock;

    public ShopperSettlementServiceImpl(ShopperOrderMapper mapper, Clock clock) {
        this.mapper = mapper;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public ShopperSettlementDto getSettlement(AuthUser user, SettlementPeriod period) {
        user.requireRole(Role.SHOPPER);
        LocalDate today = LocalDate.now(clock);
        LocalDate start = period.start(today);
        LocalDate end = period.end(today);
        List<ShopperOrderRowDto> orders = mapper.selectCompletedOrders(
                user.id(), start.atStartOfDay(), end.plusDays(1).atStartOfDay());
        return new ShopperSettlementDto(period, start, end, orders.size(), amount(orders.size()),
                period == SettlementPeriod.DAY ? deliveries(orders) : List.of(),
                period == SettlementPeriod.DAY ? List.of() : groups(orders, period, start, end));
    }

    private static List<ShopperSettlementDto.Delivery> deliveries(List<ShopperOrderRowDto> orders) {
        return orders.stream()
                .map(o -> new ShopperSettlementDto.Delivery(o.getId(), o.getStoreName(), o.getCompletedAt(),
                        AMOUNT_PER_DELIVERY))
                .toList();
    }

    /** 최근 순서인 주문을 날짜(WEEK)나 그 주의 월요일(MONTH)로 묶는다. 묶음도 최근 순서다. */
    private static List<ShopperSettlementDto.Group> groups(List<ShopperOrderRowDto> orders, SettlementPeriod period,
                                                           LocalDate start, LocalDate end) {
        boolean weekly = period == SettlementPeriod.MONTH;
        Map<LocalDate, Integer> counts = new LinkedHashMap<>();
        for (ShopperOrderRowDto order : orders) {
            LocalDate date = order.getCompletedAt().toLocalDate();
            counts.merge(weekly ? SettlementPeriod.monday(date) : date, 1, Integer::sum);
        }
        return counts.entrySet().stream().map(entry -> {
            LocalDate first = entry.getKey();
            LocalDate last = weekly ? first.plusDays(6) : first;
            return new ShopperSettlementDto.Group(first.isBefore(start) ? start : first, last.isAfter(end) ? end : last,
                    entry.getValue(), amount(entry.getValue()));
        }).toList();
    }

    private static int amount(int deliveryCount) {
        return Math.multiplyExact(AMOUNT_PER_DELIVERY, deliveryCount);
    }
}
