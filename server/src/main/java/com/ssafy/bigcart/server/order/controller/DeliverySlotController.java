package com.ssafy.bigcart.server.order.controller;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.LoginUser;
import com.ssafy.bigcart.server.order.dto.DeliveryDateDto;
import com.ssafy.bigcart.server.order.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Order")
@RestController
@RequestMapping("/api/delivery-slots")
public class DeliverySlotController {

    private final OrderService orderService;

    public DeliverySlotController(OrderService orderService) {
        this.orderService = orderService;
    }

    @Operation(summary = "배송 날짜와 시간대",
            description = "오늘부터 2주 후까지. 오늘은 고를 시간대가 남아 있을 때만 준다. "
                    + "시작까지 2시간이 안 남은 시간대는 closed=true. 고객만, 다른 역할은 403")
    @GetMapping
    public List<DeliveryDateDto> getDeliverySlots(@LoginUser AuthUser user) {
        return orderService.getDeliverySlots(user);
    }
}
