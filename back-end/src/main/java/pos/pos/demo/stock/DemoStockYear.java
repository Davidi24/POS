package pos.pos.demo.stock;

import pos.pos.demo.DemoIds;
import pos.pos.demo.DemoPeople;
import pos.pos.demo.stock.DemoStock.Home;
import pos.pos.demo.stock.DemoStock.Item;
import pos.pos.demo.stock.DemoStock.Perish;
import pos.pos.demo.stock.DemoStock.Season;
import pos.pos.demo.stock.DemoStock.SupplierPlace;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Oakridge Kitchen's stock, day by day, from a fixed first day ({@link #START}) up to now. Every day is worked out from its own
 * date (deliveries on the suppliers' days, use that follows the weekday and the season, waste, the warehouse's top-ups,
 * counts), so a date always comes out the same whichever day it's run on: Saturdays stay busy and the beach stays busy in
 * August. Only what happened in the last year ([windowStart] to now) is handed back as rows; amounts are kept in
 * thousandths so the stock and the stock changes always add up.
 */
final class DemoStockYear {

    /** The first day of the made-up history. Fixed, so each date's rows are always the same. */
    static final LocalDate START = LocalDate.of(2025, 1, 1);

    private static final double[] LONDON_MONTHS = {0.92, 0.92, 1.0, 1.04, 1.05, 1.0, 0.86, 0.78, 1.0, 1.05, 1.0, 1.22};
    private static final double[] SEASIDE_MONTHS = {0.35, 0.35, 0.5, 0.7, 1.0, 1.55, 2.05, 2.15, 1.4, 0.75, 0.42, 0.55};
    private static final double[] WEEKDAYS = {0.80, 0.85, 0.92, 1.0, 1.25, 1.38, 1.10};
    private static final double WEEKDAY_MEAN = 7.30 / 7;

    record Move(UUID id, String place, String item, String type, long milli, BigDecimal unitCost, String reason,
                String referenceType, UUID referenceId, OffsetDateTime at, UUID actor) {
    }

    record Line(UUID id, String item, long expected, long counted, BigDecimal unitCost) {
    }

    /** A count with the times it moves on: made (DRAFT), started, done, then approved or cancelled. */
    static final class Count {
        final UUID id;
        final String number;
        final String place;
        final String notes;
        final OffsetDateTime created;
        final OffsetDateTime start;
        final OffsetDateTime complete;
        final OffsetDateTime approve;
        final OffsetDateTime cancel;
        final UUID counter;
        final UUID approver;
        final List<Line> lines = new ArrayList<>();

        Count(UUID id, String number, String place, String notes, OffsetDateTime created, OffsetDateTime start,
              OffsetDateTime complete, OffsetDateTime approve, OffsetDateTime cancel, UUID counter, UUID approver) {
            this.id = id;
            this.number = number;
            this.place = place;
            this.notes = notes;
            this.created = created;
            this.start = start;
            this.complete = complete;
            this.approve = approve;
            this.cancel = cancel;
            this.counter = counter;
            this.approver = approver;
        }
    }

    record PriceChange(UUID id, String item, OffsetDateTime at, BigDecimal before, BigDecimal after) {
    }

    record Result(List<Move> moves, List<Count> counts, List<PriceChange> priceChanges, Map<String, Long> stock,
                  Map<String, OffsetDateTime> lastMove, Map<String, OffsetDateTime> lastCounted) {
    }

    /** Where (place code) an item lives in a branch. */
    static String placeOf(String branch, Home home) {
        String prefix = branch.equals(DemoStock.SEASIDE) ? "BTN-" : "LDN-";
        return prefix + switch (home) {
            case WALK_IN -> "WALK";
            case FREEZER -> "FRZ";
            case DRY -> "DRY";
            case BAR -> "BAR";
        };
    }

    static String key(String place, String item) {
        return place + "|" + item;
    }

    /** Every place an item is kept in, with its full and reorder levels (thousandths). */
    static Map<String, long[]> levels() {
        Map<String, long[]> levels = new LinkedHashMap<>();
        for (Item item : DemoStock.items()) {
            if (!item.active() || item.use() <= 0) continue;
            double both = 0;
            for (String branch : List.of(DemoStock.LONDON, DemoStock.SEASIDE)) {
                double daily = averageDaily(item, branch);
                if (daily <= 0) continue;
                both += daily;
                double days = item.perish() == Perish.BREAD ? 1.5 : item.viaWarehouse() ? 6 : 3.5;
                long par = levelAmount(item, daily * days);
                levels.put(key(placeOf(branch, item.home()), item.code()), new long[]{par, levelAmount(item, daily * days * 0.4)});
            }
            if (item.viaWarehouse()) {
                levels.put(key("WH", item.code()), new long[]{levelAmount(item, both * 16), levelAmount(item, both * 16 * 0.35)});
            }
        }
        return levels;
    }

    /** What an item costs in a month: its price, a little inflation, and the season for fresh things. */
    static BigDecimal price(Item item, YearMonth month) {
        boolean seasonal = item.season() == Season.PRODUCE || item.season() == Season.SEAFOOD || item.perish() == Perish.HERBS;
        if (!seasonal) month = month.withMonth(month.getMonthValue() <= 6 ? 1 : 7);
        long months = (month.getYear() - START.getYear()) * 12L + month.getMonthValue() - 1;
        double value = item.cost() * (1 + 0.0025 * months);
        double summer = (1 + Math.cos(2 * Math.PI * (month.getMonthValue() - 7) / 12.0)) / 2;
        if (item.season() == Season.PRODUCE || item.perish() == Perish.HERBS) value *= 1.12 - 0.24 * summer;
        if (item.season() == Season.SEAFOOD) value *= 0.95 + 0.1 * summer;
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP);
    }

    private final ZoneId zone;
    private final LocalDate windowStart;
    private final ZonedDateTime now;
    private final long nowMinute;
    private final long windowMinute;
    private final Map<String, Item> items = new LinkedHashMap<>();
    private final Map<String, long[]> levels = levels();
    private final Map<String, Long> stock = new HashMap<>();
    private final Map<String, OffsetDateTime> lastMove = new HashMap<>();
    private final Map<String, OffsetDateTime> lastCounted = new HashMap<>();
    private final List<Move> moves = new ArrayList<>();
    private final List<Count> counts = new ArrayList<>();
    private final PriorityQueue<Event> queue = new PriorityQueue<>();
    private long sequence;
    private Event current;

    private record Event(long minute, long seq, Runnable action) implements Comparable<Event> {
        @Override
        public int compareTo(Event other) {
            int byMinute = Long.compare(minute, other.minute);
            return byMinute != 0 ? byMinute : Long.compare(seq, other.seq);
        }
    }

    DemoStockYear(ZoneId zone, LocalDate windowStart, ZonedDateTime now) {
        this.zone = zone;
        this.windowStart = windowStart;
        this.now = now.withZoneSameInstant(zone);
        this.nowMinute = minuteOf(this.now.toLocalDateTime());
        this.windowMinute = windowStart.toEpochDay() * 1440;
        DemoStock.items().forEach(item -> items.put(item.code(), item));
        levels.forEach((key, level) -> stock.put(key, level[0]));
    }

    Result run() {
        LocalDate today = now.toLocalDate();
        for (LocalDate day = START; !day.isAfter(today); day = day.plusDays(1)) {
            plan(day);
            long end = day.equals(today) ? nowMinute : (day.toEpochDay() + 1) * 1440 - 1;
            while (!queue.isEmpty() && queue.peek().minute() <= end) {
                current = queue.poll();
                current.action().run();
                current = null;
            }
        }
        List<PriceChange> priceChanges = priceChanges(today);
        return new Result(moves, counts, priceChanges, stock, lastMove, lastCounted);
    }

    // ---- one day ----

    private void plan(LocalDate day) {
        long dayStart = day.toEpochDay() * 1440;
        for (DemoStock.Supplier supplier : DemoStock.suppliers()) {
            for (SupplierPlace place : supplier.places()) {
                if (delivers(place, day)) {
                    SplittableRandom random = random("delivery", day, place.key());
                    long at = dayStart + place.arrives() + random.nextInt(25);
                    at(at, () -> deliver(supplier, place, day));
                }
            }
        }
        if (day.getDayOfWeek() == DayOfWeek.MONDAY || day.getDayOfWeek() == DayOfWeek.THURSDAY) {
            at(dayStart + 11 * 60, () -> topUpFromWarehouse(day));
        }
        at(dayStart + 15 * 60 + 30, () -> service(day, DemoStock.LONDON, "Lunch service", 0.42));
        at(dayStart + 16 * 60, () -> service(day, DemoStock.SEASIDE, "Lunch service", 0.35));
        at(dayStart + 23 * 60 + 30, () -> service(day, DemoStock.LONDON, "Dinner service", 0.58));
        at(dayStart + 23 * 60 + 45, () -> service(day, DemoStock.SEASIDE, "Dinner service", 0.65));
        planWaste(day, dayStart);
        planAdjustment(day, dayStart, DemoStock.LONDON);
        planAdjustment(day, dayStart, DemoStock.SEASIDE);
        int month = day.getMonthValue();
        if (month >= 6 && month <= 9 && random("beach", day, "").nextDouble() < 0.04) {
            at(dayStart + 17 * 60 + 30, () -> sendToSeaside(day));
        }
        planCounts(day, dayStart);
    }

    private void deliver(DemoStock.Supplier supplier, SupplierPlace place, LocalDate day) {
        SplittableRandom whole = random("missed", day, place.key());
        if (whole.nextDouble() < 0.02) return;
        int gap = daysToNextDelivery(place, day);
        String note = supplier.key().substring(0, 2) + "-" + (10000 + random("note", day, place.key()).nextInt(89999));
        long at = minuteNow();
        int line = 0;
        for (String dest : place.delivers()) {
            for (Item item : items.values()) {
                if (!item.supplier().equals(supplier.key()) || !item.active() || item.use() <= 0) continue;
                boolean toWarehouse = dest.equals(DemoStock.WAREHOUSE);
                if (item.viaWarehouse() != toWarehouse) continue;
                String placeCode = toWarehouse ? "WH" : placeOf(dest, item.home());
                String key = key(placeCode, item.code());
                if (!levels.containsKey(key)) continue;
                SplittableRandom random = random("order", day, key);
                if (random.nextDouble() < 0.07) continue; // the supplier ran short of it
                double daily = toWarehouse
                        ? expectedDaily(item, DemoStock.LONDON, day) + expectedDaily(item, DemoStock.SEASIDE, day)
                        : expectedDaily(item, dest, day);
                double cover = toWarehouse ? gap + 7 : item.perish() == Perish.BREAD ? gap + 0.15 : gap + 0.8;
                long target = Math.max(milli(daily * cover), levels.get(key)[1] * 18 / 10);
                long missing = target - stock.getOrDefault(key, 0L);
                long step = milli(item.step());
                if (missing < step / 4) continue;
                long amount = ((missing + step - 1) / step) * step;
                UUID actor = dest.equals(DemoStock.SEASIDE) ? DemoPeople.FULL_CO_OWNER : DemoPeople.FULL_ADMIN;
                String reason = "Delivery from " + supplier.name() + " · note " + note;
                move("receive:" + day + ":" + key, placeCode, item, "RECEIPT", amount, day, reason, at + line, actor);
                if (random.nextDouble() < 0.012) {
                    long back = roundAmount(item, amount * (0.1 + random.nextDouble() * 0.2) / 1000.0);
                    String why = returnReason(item, random);
                    long when = at + line + 20 + random.nextInt(20);
                    at(when, () -> {
                        long taken = Math.min(back, stock.getOrDefault(key, 0L));
                        if (taken > 0) move("return:" + day + ":" + key, placeCode, item, "RETURN", -taken, day, why, minuteNow(), actor);
                    });
                }
                line++;
            }
        }
    }

    private void topUpFromWarehouse(LocalDate day) {
        int gap = day.getDayOfWeek() == DayOfWeek.MONDAY ? 3 : 4;
        long at = minuteNow();
        int line = 0;
        for (Item item : items.values()) {
            if (!item.viaWarehouse() || !item.active() || item.use() <= 0) continue;
            String from = key("WH", item.code());
            for (String branch : List.of(DemoStock.LONDON, DemoStock.SEASIDE)) {
                String place = placeOf(branch, item.home());
                String key = key(place, item.code());
                if (!levels.containsKey(key)) continue;
                long target = Math.max(milli(expectedDaily(item, branch, day) * (gap + 1.5)), levels.get(key)[1] * 18 / 10);
                long missing = target - stock.getOrDefault(key, 0L);
                long step = milli(item.step());
                if (missing < step / 4) continue;
                long amount = Math.min(((missing + step - 1) / step) * step, stock.getOrDefault(from, 0L));
                if (amount <= 0) continue;
                String reason = "Twice-weekly top-up from the warehouse";
                move("out:" + day + ":" + key, "WH", item, "TRANSFER_OUT", -amount, day, reason, at + line, DemoPeople.FULL_ADMIN);
                move("in:" + day + ":" + key, place, item, "TRANSFER_IN", amount, day, reason, at + line, DemoPeople.FULL_ADMIN);
                line++;
            }
        }
    }

    private void service(LocalDate day, String branch, String reason, double share) {
        long at = minuteNow();
        UUID actor = DemoPeople.FULL_WAITER;
        for (Item item : items.values()) {
            if (!item.active() || item.use() <= 0) continue;
            String place = placeOf(branch, item.home());
            String key = key(place, item.code());
            if (!levels.containsKey(key)) continue;
            SplittableRandom random = random(reason, day, key);
            double demand = expectedDaily(item, branch, day) * weekday(day) / WEEKDAY_MEAN * holiday(day) * share
                    * (0.85 + random.nextDouble() * 0.3);
            long wanted = item.countUnit()
                    ? (long) (Math.floor(demand) + (random.nextDouble() < demand - Math.floor(demand) ? 1 : 0)) * 1000
                    : Math.round(demand * 100) * 10;
            long taken = Math.min(wanted, stock.getOrDefault(key, 0L));
            if (taken > 0) move("use:" + day + ":" + reason + ":" + key, place, item, "SALE_CONSUMPTION", -taken, day, reason, at, actor);
        }
    }

    private void planWaste(LocalDate day, long dayStart) {
        boolean freezerDown = random("freezer", day, "").nextDouble() < 0.004;
        for (String key : levels.keySet()) {
            String place = key.substring(0, key.indexOf('|'));
            Item item = items.get(key.substring(key.indexOf('|') + 1));
            if (freezerDown && place.equals("LDN-FRZ")) {
                at(dayStart + 8 * 60 + 10, () -> waste(day, key, item, 0.35 + random("thaw", day, key).nextDouble() * 0.25,
                        "Freezer stopped overnight, thrown away"));
                continue;
            }
            double chance = wasteChance(item.perish()) * (place.equals("WH") ? 0.5 : 1);
            if (place.equals("WH") && item.perish() != Perish.BOTTLE && item.perish() != Perish.DRYGOOD
                    && item.perish() != Perish.PACKAGING && item.perish() != Perish.FROZEN) continue;
            SplittableRandom random = random("waste", day, key);
            if (random.nextDouble() >= chance) continue;
            boolean bread = item.perish() == Perish.BREAD;
            long minute = bread ? dayStart + 23 * 60 + 20 : dayStart + 17 * 60 + random.nextInt(375);
            double share = bread ? 0.15 + random.nextDouble() * 0.35 : 0.03 + random.nextDouble() * 0.09;
            String reason = wasteReason(item.perish(), random);
            at(minute, () -> waste(day, key, item, share, reason));
        }
    }

    private void waste(LocalDate day, String key, Item item, double share, String reason) {
        String place = key.substring(0, key.indexOf('|'));
        long onHand = stock.getOrDefault(key, 0L);
        if (onHand <= 0) return;
        long amount = item.perish() == Perish.BOTTLE ? 1000 : roundAmount(item, onHand * share / 1000.0);
        if (item.countUnit() && amount < 1000) amount = 1000;
        amount = Math.min(amount, onHand);
        if (amount <= 0) return;
        move("waste:" + day + ":" + key + ":" + reason.hashCode(), place, item, "WASTE", -amount, day, reason, minuteNow(),
                actorAt(place, DemoPeople.FULL_ADMIN));
    }

    private void planAdjustment(LocalDate day, long dayStart, String branch) {
        SplittableRandom random = random("adjust", day, branch);
        if (random.nextDouble() >= 0.05) return;
        List<String> keys = levels.keySet().stream()
                .filter(key -> key.startsWith(branch.equals(DemoStock.SEASIDE) ? "BTN-" : "LDN-"))
                .toList();
        String key = keys.get(random.nextInt(keys.size()));
        boolean more = random.nextDouble() < 0.3;
        String reason = more
                ? pick(random, "Found an extra case in the back", "Delivery note was wrong, we got more", "A box was counted twice, put back")
                : pick(random, "Staff meal", "Tasting for the new menu", "Used for a private event, not rung up",
                "Lent to the café next door");
        double share = 0.03 + random.nextDouble() * 0.07;
        UUID actor = branch.equals(DemoStock.SEASIDE) ? DemoPeople.FULL_CO_OWNER : DemoPeople.FULL_OWNER;
        at(dayStart + 21 * 60 + random.nextInt(90), () -> {
            Item item = items.get(key.substring(key.indexOf('|') + 1));
            long onHand = stock.getOrDefault(key, 0L);
            long amount = Math.max(item.countUnit() ? 1000 : 10, roundAmount(item, Math.max(onHand, 1000) * share / 1000.0));
            if (!more) amount = -Math.min(amount, onHand);
            if (amount != 0) {
                move("adjust:" + day + ":" + key, key.substring(0, key.indexOf('|')), item, "MANUAL_ADJUSTMENT", amount, day,
                        reason, minuteNow(), actor);
            }
        });
    }

    private void sendToSeaside(LocalDate day) {
        SplittableRandom random = random("beach-item", day, "");
        List<Item> both = items.values().stream()
                .filter(item -> item.home() == Home.WALK_IN && levels.containsKey(key("LDN-WALK", item.code()))
                        && levels.containsKey(key("BTN-WALK", item.code())))
                .toList();
        Item item = both.get(random.nextInt(both.size()));
        String from = key("LDN-WALK", item.code());
        long amount = roundAmount(item, stock.getOrDefault(from, 0L) * (0.15 + random.nextDouble() * 0.15) / 1000.0);
        if (amount <= 0) return;
        String reason = "Busy night at the beach, sent from London";
        long at = minuteNow();
        move("beach-out:" + day, "LDN-WALK", item, "TRANSFER_OUT", -amount, day, reason, at, DemoPeople.FULL_CO_OWNER);
        move("beach-in:" + day, "BTN-WALK", item, "TRANSFER_IN", amount, day, reason, at, DemoPeople.FULL_CO_OWNER);
    }

    // ---- counts ----

    private record CountRule(String place, String label, int startMinute, int doneMinutes, int approveDays, int approveMinute,
                             UUID counter, UUID approver) {
        boolean monthly() {
            return !label.startsWith("Weekly");
        }
    }

    private void planCounts(LocalDate day, long dayStart) {
        // A count shows (not started yet) two days before it starts.
        LocalDate countDay = day.plusDays(2);
        List<CountRule> rules = new ArrayList<>();
        DayOfWeek weekday = countDay.getDayOfWeek();
        if (weekday == DayOfWeek.MONDAY) {
            rules.add(new CountRule("LDN-WALK", "Weekly walk-in count", 8 * 60, 80, 1, 11 * 60, DemoPeople.FULL_ADMIN, DemoPeople.FULL_CO_OWNER));
        }
        if (weekday == DayOfWeek.TUESDAY) {
            rules.add(new CountRule("BTN-WALK", "Weekly walk-in count", 8 * 60 + 30, 90, 2, 18 * 60, DemoPeople.FULL_CO_OWNER, DemoPeople.FULL_OWNER));
        }
        if (weekday == DayOfWeek.WEDNESDAY) {
            rules.add(new CountRule("LDN-BAR", "Weekly bar count", 16 * 60, 50, 1, 12 * 60, DemoPeople.FULL_ADMIN, DemoPeople.FULL_OWNER));
        }
        if (weekday == DayOfWeek.FRIDAY) {
            rules.add(new CountRule("BTN-BAR", "Weekly bar count", 15 * 60, 45, 3, 10 * 60, DemoPeople.FULL_CO_OWNER, DemoPeople.FULL_OWNER));
        }
        if (countDay.getDayOfMonth() == 1) {
            rules.add(new CountRule("WH", "Monthly warehouse count", 7 * 60, 270, 1, 9 * 60, DemoPeople.FULL_ADMIN, DemoPeople.FULL_OWNER));
        }
        if (countDay.getDayOfMonth() == 15) {
            rules.add(new CountRule("LDN-FRZ", "Mid-month count", 9 * 60, 40, 1, 10 * 60, DemoPeople.FULL_ADMIN, DemoPeople.FULL_CO_OWNER));
            rules.add(new CountRule("LDN-DRY", "Mid-month count", 10 * 60, 60, 1, 10 * 60 + 30, DemoPeople.FULL_ADMIN, DemoPeople.FULL_CO_OWNER));
            rules.add(new CountRule("BTN-FRZ", "Mid-month count", 9 * 60 + 30, 40, 1, 11 * 60, DemoPeople.FULL_CO_OWNER, DemoPeople.FULL_OWNER));
            rules.add(new CountRule("BTN-DRY", "Mid-month count", 10 * 60 + 30, 60, 1, 11 * 60 + 30, DemoPeople.FULL_CO_OWNER, DemoPeople.FULL_OWNER));
        }
        for (CountRule rule : rules) {
            makeCount(countDay, dayStart + 9 * 60, rule);
        }
    }

    private void makeCount(LocalDate countDay, long createdMinute, CountRule rule) {
        String countKey = "count:" + rule.place() + ":" + countDay;
        SplittableRandom random = random("count", countDay, rule.place());
        boolean cancelled = random.nextDouble() < 0.05;
        long start = countDay.toEpochDay() * 1440 + rule.startMinute();
        long complete = start + rule.doneMinutes();
        long approve = countDay.plusDays(rule.approveDays()).toEpochDay() * 1440 + rule.approveMinute();
        long cancel = start + 25;
        String number = countNumber(rule.place(), countDay, rule.monthly());
        String notes = cancelled ? rule.label() + ". A delivery came in the middle; counting again next time." : rule.label() + ".";
        Count count = new Count(DemoIds.of(DemoIds.COUNT, countKey), number, rule.place(), notes, time(createdMinute),
                time(start), cancelled ? null : time(complete), cancelled ? null : time(approve), cancelled ? time(cancel) : null,
                rule.counter(), rule.approver());
        // Kept while its last step (approved, or cancelled) is inside the year, so a count started just before the year still
        // owns the stock corrections it made inside it.
        long lastStep = cancelled ? cancel : approve;
        if (lastStep >= windowMinute && createdMinute <= nowMinute) counts.add(count);
        at(start, () -> {
            List<String> keys = levels.keySet().stream().filter(key -> key.startsWith(rule.place() + "|")).toList();
            int howMany = cancelled ? Math.max(1, keys.size() * 2 / 5) : keys.size();
            List<long[]> differences = new ArrayList<>();
            for (int i = 0; i < howMany; i++) {
                String key = keys.get(i);
                Item item = items.get(key.substring(key.indexOf('|') + 1));
                long expected = Math.max(0, stock.getOrDefault(key, 0L));
                long counted = Math.max(0, expected + countDifference(item, expected, random("line", countDay, key)));
                BigDecimal cost = unitCost(item, countDay);
                count.lines.add(new Line(DemoIds.of(DemoIds.COUNT_LINE, countKey + ":" + item.code()), item.code(), expected, counted, cost));
                differences.add(new long[]{i, counted - expected});
            }
            if (cancelled) return;
            at(approve, () -> {
                for (long[] difference : differences) {
                    String key = keys.get((int) difference[0]);
                    Item item = items.get(key.substring(key.indexOf('|') + 1));
                    long delta = difference[1] < 0 ? -Math.min(-difference[1], stock.getOrDefault(key, 0L)) : difference[1];
                    if (delta != 0) {
                        Move move = new Move(DemoIds.of(DemoIds.MOVEMENT, "countadj:" + countKey + ":" + item.code()), rule.place(),
                                item.code(), "COUNT_ADJUSTMENT", delta, unitCost(item, countDay),
                                "Physical count adjustment (" + number + ")", "INVENTORY_COUNT", count.id, time(minuteNow()),
                                rule.approver());
                        apply(key, move);
                    }
                    lastCounted.put(key, time(minuteNow()));
                }
            });
        });
    }

    private long countDifference(Item item, long expected, SplittableRandom random) {
        double roll = random.nextDouble();
        if (roll < 0.65 || expected == 0) return 0;
        boolean big = roll >= 0.9;
        double share = big ? -(0.05 + random.nextDouble() * 0.07) : (random.nextDouble() < 0.6 ? -1 : 1) * (0.01 + random.nextDouble() * 0.03);
        if (item.countUnit()) {
            long units = Math.max(1, Math.round(Math.abs(expected * share) / 1000.0));
            return (share < 0 ? -units : units) * 1000;
        }
        return Math.round(expected * share / 10.0) * 10;
    }

    private static String countNumber(String place, LocalDate day, boolean monthly) {
        if (monthly) {
            return place + "-" + day.getYear() + "-" + String.format(Locale.ROOT, "%02d", day.getMonthValue());
        }
        int week = day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
        int year = day.get(IsoFields.WEEK_BASED_YEAR) % 100;
        return place + "-" + String.format(Locale.ROOT, "%02dW%02d", year, week);
    }

    // ---- prices ----

    private List<PriceChange> priceChanges(LocalDate today) {
        List<PriceChange> changes = new ArrayList<>();
        YearMonth first = YearMonth.from(windowStart).plusMonths(1);
        for (YearMonth month = first; !month.isAfter(YearMonth.from(today)); month = month.plusMonths(1)) {
            long minute = month.atDay(1).toEpochDay() * 1440 + 9 * 60 + 10;
            if (minute > nowMinute) break;
            for (Item item : items.values()) {
                BigDecimal before = price(item, month.minusMonths(1));
                BigDecimal after = price(item, month);
                if (before.compareTo(after) != 0) {
                    changes.add(new PriceChange(DemoIds.of(DemoIds.ITEM_EVENT, "price:" + item.code() + ":" + month), item.code(),
                            time(minute), before, after));
                }
            }
        }
        return changes;
    }

    // ---- the rules of the year ----

    private static double averageDaily(Item item, String branch) {
        if (branch.equals(DemoStock.SEASIDE)) return item.use() * item.seaside() * 0.85;
        return item.use();
    }

    private static double expectedDaily(Item item, String branch, LocalDate day) {
        double base = averageDaily(item, branch);
        if (base <= 0) return 0;
        double curve = monthCurve(branch.equals(DemoStock.SEASIDE) ? SEASIDE_MONTHS : LONDON_MONTHS, day);
        double summer = (1 + Math.cos(2 * Math.PI * (day.getDayOfYear() - 196) / 365.0)) / 2;
        double season = switch (item.season()) {
            case SUMMER_DRINK -> 0.75 + 0.5 * summer;
            case WINTER -> 1.25 - 0.5 * summer;
            case SEAFOOD -> 0.85 + 0.3 * summer;
            default -> 1;
        };
        return base * curve * season;
    }

    // Each month's figure sits on its 15th; days in between are in a straight line.
    private static double monthCurve(double[] months, LocalDate day) {
        LocalDate middle = day.withDayOfMonth(15);
        LocalDate other = day.getDayOfMonth() >= 15 ? middle.plusMonths(1) : middle.minusMonths(1);
        double a = months[middle.getMonthValue() - 1];
        double b = months[other.getMonthValue() - 1];
        double t = Math.abs(day.toEpochDay() - middle.toEpochDay()) / (double) Math.abs(other.toEpochDay() - middle.toEpochDay());
        return a + (b - a) * t;
    }

    private static double weekday(LocalDate day) {
        return WEEKDAYS[day.getDayOfWeek().getValue() - 1];
    }

    private static double holiday(LocalDate day) {
        int month = day.getMonthValue();
        int date = day.getDayOfMonth();
        if (month == 1 && date == 1) return 0.5;
        if (month == 12 && date == 24) return 1.3;
        if (month == 12 && date == 31) return 1.5;
        if (month == 11 && (date == 28 || date == 29)) return 1.25;
        if (month == 3 && date == 14) return 1.3;
        if (month == 5 && date == 1) return 1.15;
        return 1;
    }

    private static boolean delivers(SupplierPlace place, LocalDate day) {
        if (!place.days().contains(day.getDayOfWeek().getValue())) return false;
        return !place.everyOtherWeek() || day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) % 2 == 0;
    }

    private static int daysToNextDelivery(SupplierPlace place, LocalDate day) {
        for (int gap = 1; gap <= 21; gap++) {
            if (delivers(place, day.plusDays(gap))) return gap;
        }
        return 7;
    }

    private static double wasteChance(Perish perish) {
        return switch (perish) {
            case PRODUCE -> 0.30;
            case ROOT -> 0.08;
            case HERBS -> 0.35;
            case MEAT -> 0.14;
            case FISH -> 0.20;
            case DAIRY -> 0.12;
            case CHEESE -> 0.05;
            case BREAD -> 0.75;
            case BOTTLE -> 0.008;
            case DRYGOOD -> 0.006;
            case FROZEN -> 0.008;
            case PACKAGING -> 0.004;
        };
    }

    private static String wasteReason(Perish perish, SplittableRandom random) {
        return switch (perish) {
            case PRODUCE -> pick(random, "Wilted", "Bruised, not usable", "Went soft", "Mould on a few");
            case ROOT -> pick(random, "Sprouted", "Soft spots", "Mould on a few");
            case HERBS -> pick(random, "Wilted", "Leaves turned black", "Slimy, not usable");
            case MEAT -> pick(random, "Past its date", "Smelled off", "Trim waste");
            case FISH -> pick(random, "Past its date", "Smelled off");
            case DAIRY -> pick(random, "Past its date", "Gone sour", "Container split");
            case CHEESE -> pick(random, "Mould on the rind", "Dried out");
            case BREAD -> pick(random, "Leftover bread at closing", "Stale");
            case BOTTLE -> pick(random, "Broken bottle", "Dropped behind the bar", "Cork tainted");
            case DRYGOOD -> pick(random, "Bag torn, spilled", "Moths found", "Damp got in");
            case FROZEN -> pick(random, "Freezer burn", "Bag split");
            case PACKAGING -> pick(random, "Got wet", "Crushed");
        };
    }

    private static String returnReason(Item item, SplittableRandom random) {
        return switch (item.perish()) {
            case MEAT, FISH -> pick(random, "Two pieces smelled off on arrival, credited by the supplier", "Wrong cut delivered");
            case PRODUCE, HERBS, ROOT -> pick(random, "Crushed in transport", "Not fresh enough, sent back");
            case DAIRY, CHEESE -> pick(random, "Short-dated, sent back", "Arrived warm, sent back");
            case BOTTLE -> pick(random, "Damaged case", "Wrong label delivered");
            default -> pick(random, "Damaged on arrival", "Wrong size delivered");
        };
    }

    // ---- small parts ----

    private void move(String name, String place, Item item, String type, long milli, LocalDate day, String reason,
                      long minute, UUID actor) {
        if (milli == 0) return;
        Move move = new Move(DemoIds.of(DemoIds.MOVEMENT, name), place, item.code(), type, milli, unitCost(item, day), reason,
                null, null, time(minute), actor);
        apply(key(place, item.code()), move);
    }

    private void apply(String key, Move move) {
        stock.merge(key, move.milli(), Long::sum);
        long minute = minuteOf(move.at().atZoneSameInstant(zone).toLocalDateTime());
        if (minute >= windowMinute && minute <= nowMinute) {
            moves.add(move);
            lastMove.put(key, move.at());
        }
    }

    private void at(long minute, Runnable action) {
        queue.add(new Event(minute, sequence++, action));
    }

    // The minute of the event being run (actions read it to stamp what they write).
    private long minuteNow() {
        return current != null ? current.minute() : nowMinute;
    }

    private static BigDecimal unitCost(Item item, LocalDate day) {
        return price(item, YearMonth.from(day)).setScale(4, RoundingMode.HALF_UP);
    }

    private UUID actorAt(String place, UUID london) {
        return place.startsWith("BTN-") ? DemoPeople.FULL_CO_OWNER : london;
    }

    private OffsetDateTime time(long minute) {
        LocalDateTime local = LocalDate.ofEpochDay(Math.floorDiv(minute, 1440)).atStartOfDay().plusMinutes(Math.floorMod(minute, 1440));
        return local.atZone(zone).toOffsetDateTime();
    }

    private static long minuteOf(LocalDateTime local) {
        return local.toLocalDate().toEpochDay() * 1440 + local.getHour() * 60L + local.getMinute();
    }

    private static long milli(double amount) {
        return Math.round(amount * 1000);
    }

    private static long roundAmount(Item item, double amount) {
        if (item.countUnit()) return Math.round(amount) * 1000;
        return Math.round(amount * 100) * 10;
    }

    private static long levelAmount(Item item, double amount) {
        if (item.countUnit()) return Math.max(1, Math.round(amount)) * 1000;
        return Math.max(500, Math.round(amount * 2) * 500);
    }

    private static String pick(SplittableRandom random, String... choices) {
        return choices[random.nextInt(choices.length)];
    }

    private static SplittableRandom random(String what, LocalDate day, String key) {
        long hash = 0xcbf29ce484222325L;
        for (byte b : (what + "|" + day + "|" + key).getBytes(StandardCharsets.UTF_8)) {
            hash ^= b;
            hash *= 0x100000001b3L;
        }
        return new SplittableRandom(hash);
    }
}
