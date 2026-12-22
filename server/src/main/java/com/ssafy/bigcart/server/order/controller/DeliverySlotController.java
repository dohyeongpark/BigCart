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

    @Operation(summary = "고를 수 있는 배송 날짜와 시간",
            description = "오늘부터 2주 후까지. 시간은 오전 11시부터 오후 8시까지 정각이고, "
                    + "3시간이 안 남은 시간은 뺀다. 오늘은 고를 시간이 남아 있을 때만 준다. 고객만, 다른 역할은 403")
    @GetMapping
    public List<DeliveryDateDto> getDeliverySlots(@LoginUser AuthUser user) {
        return orderService.getDeliverySlots(user);
    }
}
