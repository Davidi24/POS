package pos.pos.notification.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pos.pos.common.dto.PageResponse;
import pos.pos.notification.dto.NotificationResponse;
import pos.pos.notification.service.NotificationService;

import java.util.UUID;

/**
 * Notifications outside one restaurant's feed (step 6, 2026-11-30): a person's own from every restaurant (support admins,
 * who work outside restaurants), and what a till or tablet on the floor shows (its device secret proves it).
 */
@Tag(name = "Notifications")
@RestController
@RequiredArgsConstructor
public class MyNotificationController {

    private final NotificationService notificationService;

    @GetMapping("/notifications/mine")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "The signed-in person's own notifications from every restaurant, newest first")
    public ResponseEntity<PageResponse<NotificationResponse>> mine(
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            Authentication authentication
    ) {
        return ResponseEntity.ok(notificationService.mine(authentication, unreadOnly, page, size));
    }

    @PostMapping("/notifications/mine/{notificationId}/read")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Mark one of the signed-in person's own notifications as read")
    public ResponseEntity<NotificationResponse> markMineRead(@PathVariable UUID notificationId, Authentication authentication) {
        return ResponseEntity.ok(notificationService.markMineRead(authentication, notificationId));
    }

    @PostMapping("/notifications/mine/read-all")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Mark all of the signed-in person's own notifications as read")
    public ResponseEntity<Void> markAllMineRead(Authentication authentication) {
        notificationService.markAllMineRead(authentication);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/public/devices/{deviceId}/floor-notifications")
    @Operation(summary = "What this till or tablet shows on the floor: the last hour's floor notifications, and whether it plays their sound")
    public ResponseEntity<NotificationService.FloorFeed> floor(
            @PathVariable UUID deviceId,
            @RequestHeader(value = "X-Device-Secret", required = false) String secret
    ) {
        return ResponseEntity.ok(notificationService.floor(deviceId, secret));
    }
}
