package com.ssafy.bigcart.server.notification.controller;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.LoginUser;
import com.ssafy.bigcart.server.notification.dto.NotificationResponseDto;
import com.ssafy.bigcart.server.notification.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Notification", description = "알림함 (F17)")
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @Operation(summary = "내 알림함", description = "최신순 최대 50개.")
    @GetMapping
    public List<NotificationResponseDto> getMyNotifications(@LoginUser AuthUser user) {
        return notificationService.getMyNotifications(user.id());
    }
}
