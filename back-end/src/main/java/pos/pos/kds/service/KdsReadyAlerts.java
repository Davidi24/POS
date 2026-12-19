package pos.pos.kds.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import pos.pos.kds.entity.KdsTicket;
import pos.pos.kds.entity.KdsTicketItem;
import pos.pos.notification.enums.NotificationChannel;
import pos.pos.notification.enums.NotificationMutationType;
import pos.pos.notification.enums.NotificationPriority;
import pos.pos.notification.enums.NotificationTopic;
import pos.pos.notification.service.NotificationExtras;
import pos.pos.notification.service.NotificationOperationalPublisher;
import pos.pos.notification.service.NotificationText;
import pos.pos.order.entity.Order;
import pos.pos.order.entity.OrderLineItem;
import pos.pos.order.enums.OrderLineItemStatus;
import pos.pos.user.entity.User;

import java.util.UUID;

/**
 * Food ready in the kitchen (step 6, decided 2026-11-30): one floor notification for the branch (every till and tablet on
 * the floor shows it, naming whose table it is) and one to the waiter who took the order, unless they marked it themselves.
 */
@Component
@RequiredArgsConstructor
public class KdsReadyAlerts {

    public static final String EVENT_CODE = "ORDER_READY";

    private final NotificationOperationalPublisher notifications;

    /** [ticket]'s dishes went ready; [whole] = the whole ticket, else the one dish [one]. */
    public void ready(Order order, KdsTicket ticket, KdsTicketItem one, UUID actorId) {
        if (order == null || order.getRestaurant() == null) {
            return;
        }
        String dishes = one != null ? dishOf(one.getOrderLineItem()) : dishesOf(ticket);
        if (dishes.isEmpty()) {
            return;
        }
        String table = order.getRestaurantTable() == null ? null : order.getRestaurantTable().getTableNumber();
        User waiter = order.getCreatedByUser();
        String waiterName = waiter == null ? null : nameOf(waiter);
        String where = table != null ? table : "Order " + order.getOrderNumber();
        String title = where + ": ready to serve";
        String body = NotificationText.clip(dishes, 300) + " ready at the pass" + (table == null ? "" : " for order " + order.getOrderNumber()) + ".";
        UUID restaurantId = order.getRestaurant().getId();
        UUID branchId = order.getBranch() == null ? null : order.getBranch().getId();
        NotificationExtras extras = NotificationExtras.of(waiterName, table);

        notifications.publishCustom(NotificationTopic.ORDER, NotificationMutationType.STATE_CHANGE, NotificationChannel.IN_APP,
                NotificationPriority.HIGH, EVENT_CODE, restaurantId, branchId, null, "ORDER", order.getId(), actorId,
                title, body, extras.onTheFloor());
        if (waiter != null && !waiter.getId().equals(actorId)) {
            notifications.publishCustom(NotificationTopic.ORDER, NotificationMutationType.STATE_CHANGE, NotificationChannel.IN_APP,
                    NotificationPriority.HIGH, EVENT_CODE, restaurantId, branchId, waiter.getId(), "ORDER", order.getId(), actorId,
                    title, body, extras);
        }
    }

    private static String dishesOf(KdsTicket ticket) {
        StringBuilder out = new StringBuilder();
        for (KdsTicketItem item : ticket.getItems()) {
            OrderLineItem line = item.getOrderLineItem();
            if (line == null || line.getStatus() != OrderLineItemStatus.READY) continue;
            String dish = dishOf(line);
            if (dish.isEmpty()) continue;
            if (!out.isEmpty()) out.append(", ");
            out.append(dish);
        }
        return out.toString();
    }

    private static String dishOf(OrderLineItem line) {
        if (line == null || line.getItemNameSnapshot() == null) return "";
        String name = line.getItemNameSnapshot().trim();
        if (line.getVariantNameSnapshot() != null && !line.getVariantNameSnapshot().isBlank()) {
            name = name + " (" + line.getVariantNameSnapshot().trim() + ")";
        }
        return line.getQuantity() > 1 ? line.getQuantity() + " × " + name : name;
    }

    private static String nameOf(User user) {
        String name = ((user.getFirstName() == null ? "" : user.getFirstName()) + " " + (user.getLastName() == null ? "" : user.getLastName())).trim();
        return name.isEmpty() ? user.getUsername() : name;
    }
}
