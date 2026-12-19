package pos.pos.kds.service;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import pos.pos.notification.enums.NotificationChannel;
import pos.pos.notification.enums.NotificationMutationType;
import pos.pos.notification.enums.NotificationPriority;
import pos.pos.notification.enums.NotificationTopic;
import pos.pos.notification.service.NotificationExtras;
import pos.pos.notification.service.NotificationOperationalPublisher;
import pos.pos.order.entity.Order;
import pos.pos.reservation.entity.Reservation;
import pos.pos.reservation.entity.ReservationTableAssignment;
import pos.pos.reservation.enums.ReservationStatus;
import pos.pos.reservation.event.ReservationStatusChangedEvent;
import pos.pos.reservation.repository.ReservationRepository;
import pos.pos.reservation.repository.ReservationTableAssignmentRepository;
import pos.pos.user.entity.User;

import java.util.List;
import java.util.UUID;

/**
 * The floor's other notifications (step 6, decided 2026-11-30, beside food ready): the guests asked for the bill (every till
 * on the floor, naming whose table it is, and the waiter), and a booking's guests have arrived (every till on the floor).
 */
@Component
@RequiredArgsConstructor
public class FloorArrivalAlerts {

    public static final String BILL_REQUESTED = "ORDER_BILL_REQUESTED";
    public static final String GUESTS_ARRIVED = "RESERVATION_ARRIVED";

    private final NotificationOperationalPublisher notifications;
    private final ReservationRepository reservations;
    private final ReservationTableAssignmentRepository assignments;

    /** [order]'s guests asked for the bill ([actorId] pressed it). */
    public void billRequested(Order order, UUID actorId) {
        if (order == null || order.getRestaurant() == null) return;
        String table = order.getRestaurantTable() == null ? null : order.getRestaurantTable().getTableNumber();
        User waiter = order.getCreatedByUser();
        String waiterName = waiter == null ? null : nameOf(waiter);
        String where = table != null ? table : "Order " + order.getOrderNumber();
        String title = where + " asked for the bill";
        String body = "Order " + order.getOrderNumber() + (order.getGuestCount() > 0 ? " · " + order.getGuestCount() + " guests" : "") + ".";
        UUID restaurantId = order.getRestaurant().getId();
        UUID branchId = order.getBranch() == null ? null : order.getBranch().getId();
        NotificationExtras extras = NotificationExtras.of(waiterName, table);
        notifications.publishCustom(NotificationTopic.ORDER, NotificationMutationType.STATE_CHANGE, NotificationChannel.IN_APP,
                NotificationPriority.NORMAL, BILL_REQUESTED, restaurantId, branchId, null, "ORDER", order.getId(), actorId,
                title, body, extras.onTheFloor());
        if (waiter != null && !waiter.getId().equals(actorId)) {
            notifications.publishCustom(NotificationTopic.ORDER, NotificationMutationType.STATE_CHANGE, NotificationChannel.IN_APP,
                    NotificationPriority.NORMAL, BILL_REQUESTED, restaurantId, branchId, waiter.getId(), "ORDER", order.getId(), actorId,
                    title, body, extras);
        }
    }

    /** A booking checked in: its guests are at the door. */
    @EventListener
    public void onStatusChanged(ReservationStatusChangedEvent event) {
        if (event.newStatus() != ReservationStatus.CHECKED_IN || event.previousStatus() == ReservationStatus.CHECKED_IN) return;
        Reservation booking = reservations.findById(event.reservationId()).orElse(null);
        if (booking == null || booking.getBranch() == null) return;
        String guest = guestOf(booking);
        List<ReservationTableAssignment> tables = assignments.findAllByReservation_IdOrderByPrimaryAssignmentDescAssignedAtAsc(booking.getId());
        String table = tables.isEmpty() || tables.getFirst().getRestaurantTable() == null ? null : tables.getFirst().getRestaurantTable().getTableNumber();
        String occasion = booking.getOccasionName() == null || booking.getOccasionName().isBlank() ? "" : " · " + booking.getOccasionName();
        notifications.publishCustom(NotificationTopic.RESERVATION, NotificationMutationType.STATE_CHANGE, NotificationChannel.IN_APP,
                NotificationPriority.NORMAL, GUESTS_ARRIVED, event.restaurantId(), booking.getBranch().getId(), null, "RESERVATION",
                booking.getId(), event.actorId(),
                guest + " has arrived",
                booking.getPartySize() + " guests" + (table == null ? "" : " · " + table) + occasion + ".",
                NotificationExtras.of(null, table).onTheFloor());
    }

    private static String guestOf(Reservation booking) {
        if (booking.getContactName() != null && !booking.getContactName().isBlank()) return "The " + booking.getContactName().trim() + " booking";
        if (booking.getCustomer() != null) {
            String name = ((booking.getCustomer().getFirstName() == null ? "" : booking.getCustomer().getFirstName()) + " "
                    + (booking.getCustomer().getLastName() == null ? "" : booking.getCustomer().getLastName())).trim();
            if (!name.isEmpty()) return name + "'s booking";
        }
        return "A booking";
    }

    private static String nameOf(User user) {
        String name = ((user.getFirstName() == null ? "" : user.getFirstName()) + " " + (user.getLastName() == null ? "" : user.getLastName())).trim();
        return name.isEmpty() ? user.getUsername() : name;
    }
}
