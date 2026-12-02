package pos.pos.notification.bootstrap;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Demo notifications for Local Demo Bistroo (user, 2026-11-30: "put some notifications in the database so I see them every
 * time I run the app"). Local profile only. On every start the same set is written again for every active person there
 * (and the Super Admin), fresh and unread: what was clicked or read comes back. Each one points at a real order, table,
 * booking, device or request when the database has one, so a click lands somewhere; without one it still opens the right page.
 * Ids are made from the person and the line, so they replace themselves and never touch real notifications.
 */
@Slf4j
@Component
@Order(300)
@Profile("local")
@RequiredArgsConstructor
public class LocalNotificationSeedRunner implements CommandLineRunner {

    private static final UUID RESTAURANT = UUID.fromString("10000000-0000-0000-0000-000000000001");

    private final JdbcTemplate jdbc;

    @Value("${spring.jpa.properties.hibernate.default_schema:public}")
    private String schema;

    private record Demo(String key, String event, String priority, String title, String body, String refType, UUID refId,
                        String person, String table, boolean urgent, boolean read, int minutesAgo, boolean floor) { }

    // No transaction around it: a lookup that fails (a table this database lacks) must not spoil the writes.
    @Override
    public void run(String... args) {
        try {
            seed();
        } catch (RuntimeException e) {
            log.warn("Demo notifications were not written: {}", e.getMessage());
        }
    }

    private void seed() {
        String s = schema + ".";
        List<UUID> people = jdbc.queryForList(
                "select id from " + s + "users where deleted_at is null and is_active = true and restaurant_id = ?", UUID.class, RESTAURANT);
        UUID admin = first("select id from " + s + "users where username = 'admin' and deleted_at is null");
        if (people.isEmpty() && admin == null) return;
        UUID branch = first("select id from " + s + "branches where restaurant_id = ? and code = 'MAIN'", RESTAURANT);

        // Real things to point at, when there are any.
        Map<String, Object> order = row("select o.id, o.order_number, t.table_number from " + s + "orders o left join " + s
                + "tables t on t.id = o.table_id where o.restaurant_id = ? and o.status in ('OPEN', 'DRAFT') order by o.created_at desc limit 1", RESTAURANT);
        UUID orderId = order == null ? null : (UUID) order.get("id");
        String orderNo = order == null || order.get("order_number") == null ? "#1041" : "#" + order.get("order_number");
        String orderTable = order == null || order.get("table_number") == null ? "T07" : (String) order.get("table_number");
        Map<String, Object> table = row("select id, table_number from " + s + "tables where branch_id = ? order by table_number limit 1", branch);
        UUID tableId = table == null ? null : (UUID) table.get("id");
        String tableNo = table == null ? "T04" : (String) table.get("table_number");
        UUID booking = first("select id from " + s + "reservations where restaurant_id = ? order by created_at desc limit 1", RESTAURANT);
        UUID till = first("select id from " + s + "devices where restaurant_id = ? and device_type in ('POS_TERMINAL', 'TABLET') limit 1", RESTAURANT);
        UUID request = first("select id from " + s + "platform_requests where restaurant_id = ? order by created_at desc limit 1", RESTAURANT);
        UUID waiter = first("select id from " + s + "users where username = 'waiter'");

        List<Demo> mine = List.of(
                new Demo("ready", "ORDER_READY", "HIGH", orderTable + ": ready to serve",
                        "Margherita, Caesar salad ready at the pass for order " + orderNo + ".", "ORDER", orderId, "Marco Bianchi", orderTable, false, false, 1, false),
                new Demo("locked", "SECURITY_ACCOUNT_LOCKED", "HIGH", "Account locked: Klea Dervishi",
                        "Klea Dervishi's account was locked for 15 minutes after too many wrong passwords. If it wasn't them, change their password.",
                        "USER", waiter, "Klea Dervishi", null, true, false, 6, false),
                new Demo("changed", "ORDER_CHANGED_BY_OTHER", "NORMAL", "Sara Basha changed your order " + orderNo + " (" + orderTable + ")",
                        "Sara Basha added a dish on your order " + orderNo + " (" + orderTable + ").", "ORDER", orderId, "Sara Basha", orderTable, false, false, 12, false),
                new Demo("network", "SECURITY_OUTSIDE_NETWORK", "HIGH", "Bar till was outside the restaurant's network",
                        "A PIN sign-in on Bar till was refused: it was on another network (85.12.4.0/24). If it's yours, add that network in Settings → Devices & printing.",
                        "DEVICE", till, null, null, true, false, 22, false),
                new Demo("bill", "ORDER_BILL_REQUESTED", "NORMAL", "T12 asked for the bill", "Order #1038 · 4 guests.", "ORDER", orderId,
                        "Dritan Gjoka", "T12", false, false, 28, false),
                new Demo("review", "RESERVATION_REVIEW", "HIGH", "A booking needs a look",
                        "The Hoxha family's booking for 6 at 13:30 was checked in and never seated. The guests asked for a quiet corner, a high chair, "
                                + "no nuts in anything, and a cake brought out at the end with candles.",
                        "RESERVATION", booking, null, "T15", false, true, 35, false),
                new Demo("paused", "SECURITY_TILL_PAUSED", "HIGH", "Bar till stopped PIN sign-in",
                        "Too many wrong PINs on Bar till. PIN sign-in there is paused for 15 minutes.", "DEVICE", till, null, null, true, true, 50, false),
                new Demo("unpaid", "ORDER_CLOSED_UNPAID", "HIGH", "Order #1036 closed as unpaid",
                        "46.50 EUR not paid at T03 (Main Branch): Guests left. Closed by Ilir Marku.", "ORDER", orderId, "Ilir Marku", "T03", false, true, 70, false),
                new Demo("seating", "TABLE_SEATING_OVER_LIMIT", "HIGH", "Unusual seating at " + tableNo,
                        "7 guests at " + tableNo + " (Main Branch), which has 4 seats.", "TABLE", tableId, null, tableNo, false, true, 130, false),
                new Demo("solved", "REQUEST_SOLVED", "NORMAL", "Your problem was solved",
                        "You wrote: “The receipt printer cuts the logo”. “We set the paper to 80 mm, the logo fits now.”", "PLATFORM_REQUEST", request,
                        "Elira Kola", null, false, true, 60 * 26, false)
        );
        List<Demo> floor = List.of(
                new Demo("floor-ready", "ORDER_READY", "HIGH", orderTable + ": ready to serve",
                        "Margherita, Caesar salad ready at the pass for order " + orderNo + ".", "ORDER", orderId, "Marco Bianchi", orderTable, false, false, 1, true),
                new Demo("floor-bill", "ORDER_BILL_REQUESTED", "NORMAL", "T12 asked for the bill", "Order #1038 · 4 guests.", "ORDER", orderId,
                        "Dritan Gjoka", "T12", false, false, 4, true),
                new Demo("floor-arrived", "RESERVATION_ARRIVED", "NORMAL", "The Hoxha booking has arrived", "6 guests · T15 · Birthday.", "RESERVATION",
                        booking, null, "T15", false, false, 9, true)
        );

        List<Object[]> rows = new ArrayList<>();
        List<UUID> ids = new ArrayList<>();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        for (UUID person : people) {
            for (Demo demo : mine) add(rows, ids, demo, person, null, now);
        }
        if (admin != null) {
            add(rows, ids, new Demo("assigned", "REQUEST_ASSIGNED", "HIGH", "A request from Local Demo Bistroo is yours",
                    "The Super Admin gave it to you: The receipt printer cuts the logo.", "PLATFORM_REQUEST", request, "Klea Dervishi",
                    null, false, false, 3, false), admin, null, now);
        }
        if (branch != null) {
            for (Demo demo : floor) add(rows, ids, demo, null, branch, now);
        }

        for (UUID id : ids) jdbc.update("delete from " + s + "notifications where id = ?", id);
        jdbc.batchUpdate("insert into " + s + "notifications (id, restaurant_id, branch_id, recipient_user_id, channel, status, priority, event_code, "
                + "subject, body, reference_type, reference_id, sent_at, delivered_at, read_at, attempt_count, created_at, updated_at, person_name, "
                + "table_label, audience, urgent) values (?, ?, ?, ?, 'IN_APP', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?, ?, ?, ?)", rows);
        log.info("Demo notifications written: {} for {} people", rows.size(), people.size() + (admin == null ? 0 : 1));
    }

    private void add(List<Object[]> rows, List<UUID> ids, Demo demo, UUID person, UUID branch, OffsetDateTime now) {
        UUID id = UUID.nameUUIDFromBytes(("demo-notification:" + person + ":" + demo.key()).getBytes(StandardCharsets.UTF_8));
        Timestamp at = Timestamp.from(now.minusMinutes(demo.minutesAgo()).toInstant());
        Timestamp readAt = demo.read() ? Timestamp.from(now.minusMinutes(Math.max(0, demo.minutesAgo() - 1)).toInstant()) : null;
        ids.add(id);
        rows.add(new Object[]{id, RESTAURANT, branch, person, demo.read() ? "READ" : "DELIVERED", demo.priority(), demo.event(),
                demo.title(), demo.body(), demo.refType(), demo.refId(), at, at, readAt, at, at, demo.person(), demo.table(),
                demo.floor() ? "FLOOR" : "PERSONAL", demo.urgent()});
    }

    private UUID first(String sql, Object... args) {
        try {
            List<UUID> found = jdbc.queryForList(sql, UUID.class, args);
            return found.isEmpty() ? null : found.getFirst();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private Map<String, Object> row(String sql, Object... args) {
        try {
            List<Map<String, Object>> found = jdbc.queryForList(sql, args);
            return found.isEmpty() ? null : found.getFirst();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
