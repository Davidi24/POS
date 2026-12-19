package pos.pos.notification.push;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pos.pos.notification.entity.Notification;
import pos.pos.notification.enums.NotificationChannel;
import pos.pos.notification.entity.NotificationPreference;
import pos.pos.notification.repository.NotificationPreferenceRepository;
import pos.pos.security.scope.ActorScopeService;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Phones and push (step 6, decided 2026-11-30): a signed-in phone registers its push token; a personal notification goes to
 * the person's phones unless they switched its kind off in Profile → Notifications (security can't be). Nothing goes out
 * until a Firebase project is connected ({@link PushGateway}).
 */
@Service
@RequiredArgsConstructor
public class PushService {

    public record Register(@NotBlank @Size(max = 500) String token,
                           @Pattern(regexp = "ANDROID|IOS") String platform,
                           @Size(max = 100) String deviceName) { }

    public record Forget(@NotBlank @Size(max = 500) String token) { }

    private final PushDeviceRepository pushDevices;
    private final NotificationPreferenceRepository preferences;
    private final PushGateway gateway;
    private final ActorScopeService actorScopeService;

    @Transactional
    public void register(Authentication authentication, Register request) {
        UUID me = actorScopeService.currentUserId(authentication);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        // One phone, one person: a token signed in by someone else moves to whoever is signed in now.
        PushDevice device = pushDevices.findByToken(request.token()).orElseGet(() -> {
            PushDevice created = new PushDevice();
            created.setId(UUID.randomUUID());
            created.setToken(request.token());
            created.setCreatedAt(now);
            return created;
        });
        device.setUserId(me);
        device.setPlatform(request.platform() == null ? "ANDROID" : request.platform());
        device.setDeviceName(request.deviceName());
        device.setLastSeenAt(now);
        pushDevices.save(device);
    }

    @Transactional
    public void forget(Authentication authentication, Forget request) {
        pushDevices.deleteByTokenAndUserId(request.token(), actorScopeService.currentUserId(authentication));
    }

    /** After a notification was saved: its person's phones, unless they switched its kind off. */
    public void afterSaved(Notification notification) {
        if (!gateway.enabled() || notification.getRecipientUser() == null || notification.getChannel() != NotificationChannel.IN_APP) {
            return;
        }
        UUID userId = notification.getRecipientUser().getId();
        String kind = NotificationKinds.of(notification.getEventCode());
        if (!NotificationKinds.SECURITY.equals(kind)) {
            Set<String> off = preferences.findAllByUser_IdAndChannelAndEnabledFalse(userId, NotificationChannel.PUSH).stream()
                    .map(NotificationPreference::getEventCode).collect(Collectors.toSet());
            if (off.contains(kind)) return;
        }
        Map<String, String> data = new HashMap<>();
        data.put("notificationId", notification.getId().toString());
        if (notification.getRestaurant() != null) data.put("restaurantId", notification.getRestaurant().getId().toString());
        if (notification.getReferenceType() != null) data.put("referenceType", notification.getReferenceType());
        if (notification.getReferenceId() != null) data.put("referenceId", notification.getReferenceId().toString());
        data.put("eventCode", notification.getEventCode());
        for (PushDevice phone : pushDevices.findAllByUserId(userId)) {
            if (!gateway.send(phone.getToken(), notification.getSubject(), notification.getBody(), data)) {
                pushDevices.delete(phone);
            }
        }
    }
}
