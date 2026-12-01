package pos.pos.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import pos.pos.exception.auth.AuthException;
import pos.pos.notification.enums.NotificationChannel;
import pos.pos.notification.enums.NotificationMutationType;
import pos.pos.notification.enums.NotificationPriority;
import pos.pos.notification.enums.NotificationTopic;
import pos.pos.notification.service.NotificationExtras;
import pos.pos.notification.service.NotificationOperationalPublisher;
import pos.pos.order.entity.Order;
import pos.pos.security.rbac.AppRole;
import pos.pos.security.rbac.RoleHierarchyService;
import pos.pos.settings.entity.Settings;
import pos.pos.settings.repository.SettingsRepository;
import pos.pos.shift.repository.ShiftRepository;
import pos.pos.user.entity.User;
import pos.pos.user.repository.UserRepository;
import org.springframework.http.HttpStatus;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Someone changing an order another waiter took (step 14's decision, 2026-11-30; Settings → Orders "Waiters change each
 * other's orders"): TELL = they may, and the waiter who took it is told (once in 5 minutes per order and person); OWN = only
 * managers and up may, or anyone once that waiter has clocked out. Managers and up are never refused, but the waiter is told.
 */
@Component
@RequiredArgsConstructor
public class OrderEditGuard {

    public static final String EVENT_CODE = "ORDER_CHANGED_BY_OTHER";
    private static final Duration QUIET = Duration.ofMinutes(5);

    private final RoleHierarchyService roleHierarchy;
    private final SettingsRepository settingsRepository;
    private final ShiftRepository shiftRepository;
    private final UserRepository userRepository;
    private final NotificationOperationalPublisher notifications;

    private final Map<String, Instant> lastTold = new ConcurrentHashMap<>();

    /** Before [authentication]'s person changes [order]: refuses (403) or lets it go and tells its waiter. [what] says what changed. */
    public void beforeChange(Authentication authentication, Order order, String what) {
        User owner = order.getCreatedByUser();
        UUID actorId = roleHierarchy.currentUserId(authentication);
        if (owner == null || actorId == null || owner.getId().equals(actorId)) {
            return;
        }
        boolean managerOrUp = roleHierarchy.actorRank(authentication) >= AppRole.MANAGER.rank();
        String rule = settingsRepository.findByRestaurant_Id(order.getRestaurant().getId())
                .map(Settings::getWaitersChangeOthersOrders).orElse("TELL");
        boolean ownerAtWork = shiftRepository.findActive(owner.getId()).isPresent();
        if ("OWN".equals(rule) && !managerOrUp && ownerAtWork) {
            throw new AuthException("This is " + nameOf(owner) + "'s order. Ask them or a manager to change it.", HttpStatus.FORBIDDEN);
        }
        tell(order, owner, actorId, what);
    }

    private void tell(Order order, User owner, UUID actorId, String what) {
        Instant now = Instant.now();
        String key = order.getId() + ":" + actorId;
        Instant before = lastTold.get(key);
        if (before != null && before.plus(QUIET).isAfter(now)) {
            return;
        }
        lastTold.put(key, now);
        if (lastTold.size() > 5_000) {
            lastTold.entrySet().removeIf(entry -> entry.getValue().plus(QUIET).isBefore(now));
        }
        String by = userRepository.findActiveById(actorId).map(OrderEditGuard::nameOf).orElse("Someone");
        String table = order.getRestaurantTable() == null ? null : order.getRestaurantTable().getTableNumber();
        String which = "order " + order.getOrderNumber() + (table == null ? "" : " (" + table + ")");
        notifications.publishCustom(
                NotificationTopic.ORDER,
                NotificationMutationType.STATE_CHANGE,
                NotificationChannel.IN_APP,
                NotificationPriority.NORMAL,
                EVENT_CODE,
                order.getRestaurant().getId(),
                order.getBranch() == null ? null : order.getBranch().getId(),
                owner.getId(),
                "ORDER",
                order.getId(),
                actorId,
                by + " changed your " + which,
                by + " " + what + " on your " + which + ".",
                NotificationExtras.of(by, table)
        );
    }

    private static String nameOf(User user) {
        String name = ((user.getFirstName() == null ? "" : user.getFirstName()) + " " + (user.getLastName() == null ? "" : user.getLastName())).trim();
        return name.isEmpty() ? user.getUsername() : name;
    }
}
