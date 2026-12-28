package com.bigcart.server.order.controller;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.LoginUser;
import com.bigcart.server.order.dto.CreateOrderRequestDto;
import com.bigcart.server.order.dto.CreateOrderResponseDto;
import com.bigcart.server.order.dto.OrderDetailDto;
import com.bigcart.server.order.dto.OrderSummaryDto;
import com.bigcart.server.order.dto.QuoteRequestDto;
import com.bigcart.server.order.dto.QuoteResponseDto;
import com.bigcart.server.order.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Order", description = "고객 주문 (고객 전용)")
@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @Operation(summary = "결제 예정 금액 견적",
            description = "가격은 서버 상품 값으로 계산한다. 배송지가 매장 반경 밖이면 오류 대신 deliveryAvailable=false 와 사유를 준다.")
    @PostMapping("/quote")
    public QuoteResponseDto quote(@LoginUser AuthUser user, @Valid @RequestBody QuoteRequestDto request) {
        return orderService.quote(user, request);
    }

    @Operation(summary = "주문 생성 (모의 승인)",
            description = "배송지가 매장 반경 밖이면 OUT_OF_DELIVERY_RANGE. deliveryDate(yyyy-MM-dd)와 deliveryTime(HH:mm)은 "
                    + "둘 다 보내거나 둘 다 뺀다. 고를 수 없는 값이면 INVALID_INPUT, 3시간이 안 남은 시간이면 DELIVERY_SLOT_CLOSED. "
                    + "expectedAmount(견적의 totalAmount)를 보냈는데 서버 계산과 다르면 ORDER_AMOUNT_CHANGED. "
                    + "같은 clientOrderKey 로 다시 보내면 처음 만든 주문 번호를 돌려준다")
    @PostMapping
    public CreateOrderResponseDto createOrder(@LoginUser AuthUser user,
                                              @Valid @RequestBody CreateOrderRequestDto request) {
        return orderService.createOrder(user, request);
    }

    @Operation(summary = "내 주문 목록",
            description = "최근 주문부터 size 건(기본 50, 최대 100). beforeId 를 보내면 그 주문보다 오래된 것부터 준다. "
                    + "소분 주문이면 splitRoom 에 방 정보를 준다")
    @GetMapping
    public List<OrderSummaryDto> getMyOrders(@LoginUser AuthUser user,
                                             @RequestParam(required = false) Integer size,
                                             @RequestParam(required = false) Long beforeId) {
        return orderService.getMyOrders(user, size, beforeId);
    }

    @Operation(summary = "주문 상세",
            description = "품목 상태·금액·상태 이력·담당 쇼퍼. shopperName 은 표시 이름(닉네임, 없으면 가린 실명)이고 "
                    + "shopperPhone 은 ASSIGNED~DELIVERING 에서만 준다. 본인 주문이 아니면 404")
    @GetMapping("/{orderId}")
    public OrderDetailDto getOrder(@LoginUser AuthUser user, @PathVariable long orderId) {
        return orderService.getOrder(user, orderId);
    }

    @Operation(summary = "주문 취소", description = "접수(PLACED) 상태의 일반 주문만. 그 외의 상태와 소분 주문은 ORDER_NOT_CANCELABLE. 전액 환불")
    @PostMapping("/{orderId}/cancel")
    public OrderDetailDto cancel(@LoginUser AuthUser user, @PathVariable long orderId) {
        return orderService.cancel(user, orderId);
    }
}
