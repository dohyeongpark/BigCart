package com.bigcart.server.order.dto;

import com.bigcart.server.order.domain.OrderLine;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 저장할 새 주문. 금액은 넣지 않는다(OrderPlacer 가 계산한다).
 *
 * @param requestNote  고객 요청 사항. 없으면 null
 * @param deliveryDate 배송 날짜. 앱이 아직 보내지 않는 일반 주문은 null
 * @param deliveryTime 희망 배송 시간. 소분 주문과 날짜 없는 일반 주문은 null
 * @param splitRoomId  소분 주문이면 방 id, 일반 주문은 null
 * @param expectedAmount 고객이 본 결제 예정 금액. 계산한 금액과 다르면 저장하지 않는다. 비교하지 않으려면 null
 * @param clientOrderKey 같은 주문을 두 번 만들지 않게 앱이 보낸 값. 없으면 null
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
        LocalTime deliveryTime,
        Long splitRoomId,
        Integer expectedAmount,
        String clientOrderKey) {
}
