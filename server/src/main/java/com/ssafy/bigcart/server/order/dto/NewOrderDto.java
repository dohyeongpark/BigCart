package com.ssafy.bigcart.server.order.dto;

import com.ssafy.bigcart.server.order.domain.DeliverySlot;
import com.ssafy.bigcart.server.order.domain.OrderLine;
import java.time.LocalDate;
import java.util.List;

/**
 * 저장할 새 주문. 금액은 넣지 않는다(OrderPlacer 가 계산한다).
 *
 * @param requestNote  고객 요청 사항. 없으면 null
 * @param deliveryDate 배송 날짜. 앱이 아직 보내지 않으면 null
 * @param deliverySlot 배송 시간대. 날짜가 없으면 null
 */
public record NewOrderDto(
        long customerId,
        OrderStoreRowDto store,
        List<OrderLine> lines,
        String address,
        double latitude,
        double longitude,
        String requestNote,
        LocalDate deliveryDate,
        DeliverySlot deliverySlot) {
}
