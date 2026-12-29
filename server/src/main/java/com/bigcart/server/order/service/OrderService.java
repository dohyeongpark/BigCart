package com.bigcart.server.order.service;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.order.dto.CreateOrderRequestDto;
import com.bigcart.server.order.dto.CreateOrderResponseDto;
import com.bigcart.server.order.dto.DeliveryDateDto;
import com.bigcart.server.order.dto.OrderDetailDto;
import com.bigcart.server.order.dto.OrderSummaryDto;
import com.bigcart.server.order.dto.QuoteRequestDto;
import com.bigcart.server.order.dto.QuoteResponseDto;
import java.util.List;

/** 고객 주문 API. hasUnfinishedOrders 를 뺀 모든 메서드는 고객(CUSTOMER)만 부를 수 있다. */
public interface OrderService {

    /** 결제 예정 금액. 배송지가 반경 밖이어도 오류 대신 deliveryAvailable=false 와 사유를 준다. */
    QuoteResponseDto quote(AuthUser user, QuoteRequestDto request);

    List<DeliveryDateDto> getDeliverySlots(AuthUser user);

    /**
     * 견적과 같은 계산으로 모의 승인하고 PLACED 주문을 만든다. 반경 밖이면 OUT_OF_DELIVERY_RANGE.
     * 배송 날짜와 시간은 둘 다 없어도 된다. 하나만 있거나 고를 수 없는 값이면 INVALID_INPUT, 3시간이 안 남았으면 DELIVERY_SLOT_CLOSED.
     * expectedAmount 를 보냈는데 계산한 금액과 다르면 ORDER_AMOUNT_CHANGED.
     * 같은 clientOrderKey 로 이미 만든 주문이 있으면 다른 검사 없이 그 주문 번호를 돌려주고 알림도 다시 보내지 않는다.
     */
    CreateOrderResponseDto createOrder(AuthUser user, CreateOrderRequestDto request);

    /**
     * 최근 주문부터 size 건.
     *
     * @param size     한 번에 줄 건수. null 이면 50, 100 보다 크면 100. 1 보다 작으면 INVALID_INPUT
     * @param beforeId 이 주문보다 오래된 주문부터 준다(앞에서 받은 마지막 주문 번호). null 이면 처음부터.
     *                 내 주문 번호가 아니면 빈 목록
     */
    List<OrderSummaryDto> getMyOrders(AuthUser user, Integer size, Long beforeId);

    /** 본인 주문이 아니면 NOT_FOUND. */
    OrderDetailDto getOrder(AuthUser user, long orderId);

    /** PLACED 인 일반 주문만 취소된다. 그 외의 상태와 소분 주문은 ORDER_NOT_CANCELABLE. */
    OrderDetailDto cancel(AuthUser user, long orderId);

    /**
     * 탈퇴 처리가 부른다. 이 회원이 고객으로 주문했거나(소분 주문 포함) 쇼퍼로 맡은 주문 중에
     * 끝나지 않은 것(수령 완료·취소가 아닌 것)이 있는지. 역할을 확인하지 않는다.
     */
    boolean hasUnfinishedOrders(long userId);
}
