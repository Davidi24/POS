package pos.pos.notification.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import pos.pos.notification.enums.NotificationChannel;
import pos.pos.notification.enums.NotificationMutationType;
import pos.pos.notification.enums.NotificationPriority;
import pos.pos.notification.enums.NotificationTopic;
import pos.pos.settings.entity.Settings;
import pos.pos.settings.repository.SettingsRepository;
import pos.pos.user.repository.UserRepository;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Security alerts (step 6, decided 2026-11-30): an account locked, a till that stopped PIN sign-in, a device refused outside
 * the restaurant's network. Told to the roles chosen in Settings → Notifications (Owner, Admin, Manager to start with),
 * urgent, never muted. The same thing is told once in 10 minutes, so someone trying again and again isn't a flood.
 */
@Component
@RequiredArgsConstructor
public class SecurityAlerts {

    public static final String ACCOUNT_LOCKED = "SECURITY_ACCOUNT_LOCKED";
    public static final String TILL_PAUSED = "SECURITY_TILL_PAUSED";
    public static final String OUTSIDE_NETWORK = "SECURITY_OUTSIDE_NETWORK";

    private static final Duration QUIET = Duration.ofMinutes(10);
    private static final String DEFAULT_ROLES = "OWNER,ADMIN,MANAGER";

    private final SettingsRepository settingsRepository;
    private final UserRepository userRepository;
    private final NotificationOperationalPublisher notifications;

    private final Map<String, Instant> lastTold = new ConcurrentHashMap<>();

    /** [personId]'s account (working at [branchId]) was locked after wrong passwords; [personName] for the words. */
    public void accountLocked(UUID restaurantId, UUID branchId, UUID personId, String personName, long minutes) {
        tell(ACCOUNT_LOCKED, restaurantId, branchId, "USER", personId, Settings::getAccountLockedAlertRoles,
                "Account locked: " + personName,
                personName + "'s account was locked for " + minutes + " minutes after too many wrong passwords. If it wasn't them, change their password.",
                personName, personId);
    }

    /** [deviceName] stopped PIN sign-in for [minutes] after too many wrong PINs. */
    public void tillPaused(UUID restaurantId, UUID branchId, UUID deviceId, String deviceName, long minutes) {
        tell(TILL_PAUSED, restaurantId, branchId, "DEVICE", deviceId, Settings::getTillPausedAlertRoles,
                deviceName + " stopped PIN sign-in",
                "Too many wrong PINs on " + deviceName + ". PIN sign-in there is paused for " + minutes + " minutes.",
                null, null);
    }

    /** [deviceName] was refused because it was outside the restaurant's network; [what] says what it tried. */
    public void outsideNetwork(UUID restaurantId, UUID branchId, UUID deviceId, String deviceName, String what, String network) {
        tell(OUTSIDE_NETWORK, restaurantId, branchId, "DEVICE", deviceId, Settings::getOutsideNetworkAlertRoles,
                deviceName + " was outside the restaurant's network",
                what + " on " + deviceName + " was refused: it was on another network (" + (network == null ? "unknown" : network)
                        + "). If it's yours, add that network in Settings → Devices & printing.",
                null, null);
    }

    private void tell(String code, UUID restaurantId, UUID branchId, String refType, UUID refId,
                      Function<Settings, String> rolesOf, String title, String body, String personName, UUID skip) {
        if (restaurantId == null) {
            return;
        }
        Instant now = Instant.now();
        String key = code + ":" + restaurantId + ":" + refId;
        Instant before = lastTold.get(key);
        if (before != null && before.plus(QUIET).isAfter(now)) {
            return;
        }
        lastTold.put(key, now);
        if (lastTold.size() > 5_000) {
            lastTold.entrySet().removeIf(entry -> entry.getValue().plus(QUIET).isBefore(now));
        }
        String codes = settingsRepository.findByRestaurant_Id(restaurantId).map(rolesOf).orElse(DEFAULT_ROLES);
        Set<String> roles = Arrays.stream(codes.split(",")).map(String::trim).filter(role -> !role.isEmpty()).collect(Collectors.toSet());
        if (roles.isEmpty()) {
            return;
        }
        NotificationExtras extras = new NotificationExtras(NotificationText.clip(personName, 100), null, false, true);
        // People of that branch (or of none) with those roles; owners wherever their branch is.
        for (UUID recipient : userRepository.findActiveStaffIdsWithRoles(restaurantId, branchId, roles)) {
            if (recipient.equals(skip)) {
                continue;
            }
            notifications.publishCustom(
                    NotificationTopic.AUTH,
                    NotificationMutationType.STATE_CHANGE,
                    NotificationChannel.IN_APP,
                    NotificationPriority.HIGH,
                    code,
                    restaurantId,
                    branchId,
                    recipient,
                    refType,
                    refId,
                    null,
                    title,
                    body,
                    extras
            );
        }
    }
}
