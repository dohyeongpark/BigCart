package com.ssafy.bigcart.server.order.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.order.dto.CreateOrderRequestDto;
import com.ssafy.bigcart.server.order.dto.CreateOrderResponseDto;
import com.ssafy.bigcart.server.order.dto.DeliveryDateDto;
import com.ssafy.bigcart.server.order.dto.OrderDetailDto;
import com.ssafy.bigcart.server.order.dto.OrderSummaryDto;
import com.ssafy.bigcart.server.order.dto.QuoteRequestDto;
import com.ssafy.bigcart.server.order.dto.QuoteResponseDto;
import java.util.List;

/** 고객 주문 API. 모든 메서드는 고객(CUSTOMER)만 부를 수 있다. */
public interface OrderService {

    /** 결제 예정 금액. 배송지가 반경 밖이어도 오류 대신 deliveryAvailable=false 와 사유를 준다. */
    QuoteResponseDto quote(AuthUser user, QuoteRequestDto request);

    List<DeliveryDateDto> getDeliverySlots(AuthUser user);

    /**
     * 견적과 같은 계산으로 모의 승인하고 PLACED 주문을 만든다. 반경 밖이면 OUT_OF_DELIVERY_RANGE.
     * 배송 날짜와 시간은 둘 다 없어도 된다. 하나만 있거나 고를 수 없는 값이면 INVALID_INPUT, 3시간이 안 남았으면 DELIVERY_SLOT_CLOSED.
     */
    CreateOrderResponseDto createOrder(AuthUser user, CreateOrderRequestDto request);

    List<OrderSummaryDto> getMyOrders(AuthUser user);

    /** 본인 주문이 아니면 NOT_FOUND. */
    OrderDetailDto getOrder(AuthUser user, long orderId);

    /** PLACED 인 일반 주문만 취소된다. 그 외의 상태와 소분 주문은 ORDER_NOT_CANCELABLE. */
    OrderDetailDto cancel(AuthUser user, long orderId);
}
