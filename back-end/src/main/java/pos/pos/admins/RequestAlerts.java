package pos.pos.admins;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import pos.pos.auth.service.AuthMailService;
import pos.pos.notification.enums.NotificationChannel;
import pos.pos.notification.enums.NotificationMutationType;
import pos.pos.notification.enums.NotificationPriority;
import pos.pos.notification.enums.NotificationTopic;
import pos.pos.notification.service.NotificationExtras;
import pos.pos.notification.service.NotificationOperationalPublisher;
import pos.pos.notification.service.NotificationText;
import pos.pos.user.entity.User;
import pos.pos.user.repository.UserRepository;

import java.util.UUID;

/**
 * Requests to the Super Admin (step 6, decided 2026-11-30): the support admin a request is given to is told in the app and by
 * email; the person who sent a problem is told when it's solved. The notification belongs to the request's restaurant and
 * points at the request (reference PLATFORM_REQUEST).
 */
@Component
@RequiredArgsConstructor
public class RequestAlerts {

    public static final String ASSIGNED = "REQUEST_ASSIGNED";
    public static final String SOLVED = "REQUEST_SOLVED";

    private final NotificationOperationalPublisher notifications;
    private final UserRepository userRepository;
    private final AuthMailService mail;

    public void assigned(AdminDtos.PlatformRequest request, UUID adminId, UUID byId) {
        if (request == null || adminId == null || adminId.equals(byId)) {
            return;
        }
        User admin = userRepository.findByIdAndDeletedAtIsNull(adminId).orElse(null);
        if (admin == null) {
            return;
        }
        String by = userRepository.findByIdAndDeletedAtIsNull(byId).map(RequestAlerts::nameOf).orElse("The Super Admin");
        String what = whatOf(request);
        notifications.publishCustom(NotificationTopic.RESTAURANT, NotificationMutationType.STATE_CHANGE, NotificationChannel.IN_APP,
                NotificationPriority.HIGH, ASSIGNED, request.restaurantId(), null, adminId, "PLATFORM_REQUEST", request.id(), byId,
                "A request from " + request.restaurantName() + " is yours",
                by + " gave it to you: " + NotificationText.clip(what, 400),
                NotificationExtras.of(request.createdByName(), null));
        mail.sendTicketAssigned(admin, request.restaurantName(), what, by);
    }

    public void solved(AdminDtos.PlatformRequest request, UUID byId) {
        if (request == null || request.createdBy() == null || request.createdBy().equals(byId)) {
            return;
        }
        String answer = request.decisionNote() == null || request.decisionNote().isBlank() ? "" : " " + NotificationText.quote(request.decisionNote(), 300);
        notifications.publishCustom(NotificationTopic.RESTAURANT, NotificationMutationType.STATE_CHANGE, NotificationChannel.IN_APP,
                NotificationPriority.NORMAL, SOLVED, request.restaurantId(), null, request.createdBy(), "PLATFORM_REQUEST", request.id(), byId,
                "Your problem was solved",
                "You wrote: " + NotificationText.quote(whatOf(request), 160) + "." + answer,
                NotificationExtras.of(request.decidedByName(), null));
    }

    private static String whatOf(AdminDtos.PlatformRequest request) {
        if ("REMOVE_OWNER".equals(request.kind())) return "Remove " + (request.targetName() == null ? "an owner" : request.targetName());
        if ("NEED_ADMIN".equals(request.kind())) return "They need a support admin";
        return request.note() == null ? "A problem" : request.note();
    }

    private static String nameOf(User user) {
        String name = ((user.getFirstName() == null ? "" : user.getFirstName()) + " " + (user.getLastName() == null ? "" : user.getLastName())).trim();
        return name.isEmpty() ? user.getUsername() : name;
    }
}
