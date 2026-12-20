package com.ssafy.bigcart.server.notification.controller;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.LoginUser;
import com.ssafy.bigcart.server.notification.dto.NotificationResponseDto;
import com.ssafy.bigcart.server.notification.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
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

    @Operation(summary = "알림 모두 읽음",
            description = "내 안 읽은 알림을 모두 읽음으로 바꾼다. 앱이 알림함을 열 때 부른다. 요청 본문 없음, 여러 번 불러도 결과가 같다.")
    @PostMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markAllRead(@LoginUser AuthUser user) {
        notificationService.markAllRead(user.id());
    }

    @Operation(summary = "알림 삭제", description = "내 알림만. 없거나 남의 알림이면 404 NOT_FOUND.")
    @DeleteMapping("/{notificationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteMine(@LoginUser AuthUser user, @PathVariable long notificationId) {
        notificationService.deleteMine(user.id(), notificationId);
    }
}
