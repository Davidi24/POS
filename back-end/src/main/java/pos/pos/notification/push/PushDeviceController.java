package pos.pos.notification.push;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** A signed-in phone registers for push notifications, and forgets itself on sign-out (step 6, 2026-11-30). */
@Tag(name = "Notifications")
@RestController
@RequiredArgsConstructor
public class PushDeviceController {

    private final PushService pushService;

    @PutMapping("/notifications/push-devices")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "This phone gets push notifications for the signed-in person")
    public ResponseEntity<Void> register(@Valid @RequestBody PushService.Register request, Authentication authentication) {
        pushService.register(authentication, request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/notifications/push-devices/forget")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "This phone stops getting push notifications")
    public ResponseEntity<Void> forget(@Valid @RequestBody PushService.Forget request, Authentication authentication) {
        pushService.forget(authentication, request);
        return ResponseEntity.noContent().build();
    }
}
