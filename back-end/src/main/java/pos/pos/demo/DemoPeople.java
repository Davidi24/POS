package pos.pos.demo;

import pos.pos.security.rbac.AppRole;

import java.util.List;
import java.util.UUID;

/**
 * The demo seed's two restaurants and their people (user, 2026-12-14: "each role, users with data and with no data").
 * Oakridge Kitchen is full: a year of everything seeded so far, rolling with the days. Maple Bistro is just set up and
 * has nothing, so its people see every empty screen. Both are in England (user, 2026-12-14: "English data, not
 * Albanian"). Each has one person per restaurant role; password ChangeMe123!.
 */
public final class DemoPeople {

    public static final UUID FULL_RESTAURANT = DemoIds.fixed(DemoIds.RESTAURANT, 1);
    public static final UUID EMPTY_RESTAURANT = DemoIds.fixed(DemoIds.RESTAURANT, 2);

    public static final String MAIN = "MAIN";
    public static final String SEASIDE = "SEASIDE";

    public static final UUID FULL_OWNER = DemoIds.fixed(DemoIds.USER, 101);
    public static final UUID FULL_CO_OWNER = DemoIds.fixed(DemoIds.USER, 102);
    public static final UUID FULL_ADMIN = DemoIds.fixed(DemoIds.USER, 103);
    public static final UUID FULL_MANAGER = DemoIds.fixed(DemoIds.USER, 104);
    public static final UUID FULL_WAITER = DemoIds.fixed(DemoIds.USER, 105);
    public static final UUID FULL_VIEWER = DemoIds.fixed(DemoIds.USER, 106);
    public static final UUID FULL_KITCHEN = DemoIds.fixed(DemoIds.USER, 107);
    public static final UUID FULL_CLEANER = DemoIds.fixed(DemoIds.USER, 108);
    public static final UUID FULL_EXTRA = DemoIds.fixed(DemoIds.USER, 109);

    public record Branch(String code, String name, String phone, String description) {
    }

    public record Restaurant(UUID id, String name, String legalName, String code, String slug, String description,
                             String email, String phone, String website, String street, String city, String postalCode,
                             String vatNumber, List<Branch> branches) {
    }

    public record Person(UUID id, UUID restaurantId, String username, String firstName, String lastName, AppRole role,
                         String branchCode) {
        public String email() {
            return username + "@demo.pos.test";
        }
    }

    private DemoPeople() {
    }

    public static List<Restaurant> restaurants() {
        return List.of(
                new Restaurant(FULL_RESTAURANT, "Oakridge Kitchen", "Oakridge Kitchen Ltd", "DEMO_OAKRIDGE", "oakridge-kitchen",
                        "Demo restaurant with a full year of data that moves on every day.",
                        "hello@oakridge-kitchen.test", "+44 20 7946 0100", "https://oakridge-kitchen.test",
                        "18 Borough High Street", "London", "SE1 9QG", "GB 284 7612 05",
                        List.of(new Branch(MAIN, "London Bridge", "+44 20 7946 0101", "Our first place, by the market."),
                                new Branch(SEASIDE, "Brighton Seafront", "+44 1632 960 102", "On the seafront; busy in summer."))),
                new Restaurant(EMPTY_RESTAURANT, "Maple Bistro", "Maple Bistro Ltd", "DEMO_MAPLE", "maple-bistro",
                        "Demo restaurant that was just set up: nothing in it yet.",
                        "hello@maple-bistro.test", "+44 161 496 0200", null,
                        "41 Deansgate", "Manchester", "M3 2BA", "GB 319 5528 41",
                        List.of(new Branch(MAIN, "Main Branch", "+44 161 496 0201", null))));
    }

    public static List<Person> people() {
        return List.of(
                new Person(FULL_OWNER, FULL_RESTAURANT, "full.owner", "James", "Whitfield", AppRole.OWNER, MAIN),
                new Person(FULL_CO_OWNER, FULL_RESTAURANT, "full.co-owner", "Sarah", "Whitfield", AppRole.CO_OWNER, SEASIDE),
                new Person(FULL_ADMIN, FULL_RESTAURANT, "full.admin", "Daniel", "Brooks", AppRole.ADMIN, MAIN),
                new Person(FULL_MANAGER, FULL_RESTAURANT, "full.manager", "Emma", "Clarke", AppRole.MANAGER, MAIN),
                new Person(FULL_WAITER, FULL_RESTAURANT, "full.waiter", "Oliver", "Hughes", AppRole.WAITER, MAIN),
                new Person(FULL_VIEWER, FULL_RESTAURANT, "full.viewer", "Grace", "Turner", AppRole.VIEWER, MAIN),
                new Person(FULL_KITCHEN, FULL_RESTAURANT, "full.kitchen", "Thomas", "Wright", AppRole.KITCHEN, MAIN),
                new Person(FULL_CLEANER, FULL_RESTAURANT, "full.cleaner", "Lucy", "Evans", AppRole.CLEANER, MAIN),
                new Person(FULL_EXTRA, FULL_RESTAURANT, "full.extra", "Harry", "Collins", AppRole.EXTRA_WORKER, SEASIDE),
                new Person(DemoIds.fixed(DemoIds.USER, 201), EMPTY_RESTAURANT, "empty.owner", "Charlotte", "Bennett", AppRole.OWNER, MAIN),
                new Person(DemoIds.fixed(DemoIds.USER, 202), EMPTY_RESTAURANT, "empty.co-owner", "Michael", "Bennett", AppRole.CO_OWNER, MAIN),
                new Person(DemoIds.fixed(DemoIds.USER, 203), EMPTY_RESTAURANT, "empty.admin", "Sophie", "Walker", AppRole.ADMIN, MAIN),
                new Person(DemoIds.fixed(DemoIds.USER, 204), EMPTY_RESTAURANT, "empty.manager", "Jack", "Robinson", AppRole.MANAGER, MAIN),
                new Person(DemoIds.fixed(DemoIds.USER, 205), EMPTY_RESTAURANT, "empty.waiter", "Amelia", "Wood", AppRole.WAITER, MAIN),
                new Person(DemoIds.fixed(DemoIds.USER, 206), EMPTY_RESTAURANT, "empty.viewer", "Ethan", "Harris", AppRole.VIEWER, MAIN),
                new Person(DemoIds.fixed(DemoIds.USER, 207), EMPTY_RESTAURANT, "empty.kitchen", "Chloe", "Martin", AppRole.KITCHEN, MAIN),
                new Person(DemoIds.fixed(DemoIds.USER, 208), EMPTY_RESTAURANT, "empty.cleaner", "George", "Lewis", AppRole.CLEANER, MAIN),
                new Person(DemoIds.fixed(DemoIds.USER, 209), EMPTY_RESTAURANT, "empty.extra", "Mia", "Thompson", AppRole.EXTRA_WORKER, MAIN));
    }
}
