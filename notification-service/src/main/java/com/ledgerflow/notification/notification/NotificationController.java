package com.ledgerflow.notification.notification;

import com.ledgerflow.notification.notification.NotificationService.NotificationPage;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "Notifications", description = "Any signed-in user, own notifications only")
class NotificationController {

    private final NotificationService notificationService;

    NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    @Operation(summary = "List own notifications with the unread count")
    NotificationPage list(@AuthenticationPrincipal Jwt token,
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return notificationService.list(UUID.fromString(token.getSubject()), unreadOnly, page, size);
    }

    @PatchMapping("/{id}/read")
    @Operation(summary = "Mark one own notification as read; safe to repeat")
    NotificationView markRead(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        return notificationService.markRead(UUID.fromString(token.getSubject()), id);
    }
}
