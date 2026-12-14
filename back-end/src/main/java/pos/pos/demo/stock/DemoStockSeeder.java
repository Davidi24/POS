package pos.pos.demo.stock;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import pos.pos.demo.DemoIds;
import pos.pos.demo.DemoPeople;
import pos.pos.demo.stock.DemoStock.Item;
import pos.pos.demo.stock.DemoStock.Perish;
import pos.pos.demo.stock.DemoStock.SubRecipe;
import pos.pos.demo.stock.DemoStock.Supplier;
import pos.pos.demo.stock.DemoStock.SupplierPlace;
import pos.pos.demo.stock.DemoStockYear.Count;
import pos.pos.demo.stock.DemoStockYear.Line;
import pos.pos.demo.stock.DemoStockYear.Move;
import pos.pos.demo.stock.DemoStockYear.PriceChange;
import pos.pos.inventory.service.InventoryChangeNotifier;
import pos.pos.menu.image.MenuImageStorage;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Keeps Oakridge Kitchen's stock full for the last year (local profile only). A few seconds after start and then every hour
 * it puts in what's missing: its suppliers, places, items with their photos and sub-recipes once, then every stock change,
 * count and price change of the last 365 days up to now, so today fills in as the day goes on. What is older than a year
 * is taken out. Rows it wrote before are never written again, so what someone changes in the app stays; the stock levels
 * move by what was added. Its own executor, so the app's scheduled jobs never wait behind it.
 */
@Slf4j
@Component
@Profile("local")
@ConditionalOnProperty(name = "app.demo-seed.enabled", havingValue = "true", matchIfMissing = true)
public class DemoStockSeeder {

    private static final long LOCK = 0x5eed_0030L;
    private static final int BATCH = 1000;
    private static final UUID KIND_ID = DemoIds.fixed(DemoIds.KIND, 1);

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ObjectProvider<MenuImageStorage> storage;
    private final InventoryChangeNotifier notifier;
    private final String schema;
    private ScheduledExecutorService executor;

    public DemoStockSeeder(JdbcTemplate jdbc, PlatformTransactionManager transactionManager,
                           ObjectProvider<MenuImageStorage> storage, InventoryChangeNotifier notifier,
                           @Value("${spring.jpa.properties.hibernate.default_schema:public}") String schema) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
        this.storage = storage;
        this.notifier = notifier;
        this.schema = schema;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "demo-stock-seed");
            thread.setDaemon(true);
            return thread;
        });
        executor.scheduleWithFixedDelay(this::runQuietly, 5, 3600, TimeUnit.SECONDS);
    }

    @PreDestroy
    void stop() {
        if (executor != null) executor.shutdownNow();
    }

    void runQuietly() {
        try {
            long started = System.nanoTime();
            String done = transactions.execute(status -> runOnce());
            if (done != null) {
                log.info("Demo stock for Oakridge Kitchen: {} ({} ms)", done, (System.nanoTime() - started) / 1_000_000);
            }
        } catch (RuntimeException ex) {
            log.warn("Demo stock seed didn't run: {}", ex.getMessage(), ex);
        }
    }

    // ---- one run ----

    private String runOnce() {
        Boolean locked = jdbc.queryForObject("select pg_try_advisory_xact_lock(?)", Boolean.class, LOCK);
        if (!Boolean.TRUE.equals(locked)) return null;
        UUID restaurant = DemoPeople.FULL_RESTAURANT;
        List<String> zones = jdbc.queryForList("select timezone from " + t("restaurants") + " where id = ? and deleted_at is null",
                String.class, restaurant);
        if (zones.isEmpty()) return null;
        Map<String, UUID> branches = new HashMap<>();
        jdbc.query("select code, id from " + t("branches") + " where restaurant_id = ? and deleted_at is null",
                rs -> {
                    branches.put(rs.getString(1), rs.getObject(2, UUID.class));
                }, restaurant);
        if (!branches.containsKey(DemoStock.LONDON)) return null;

        ZoneId zone = ZoneId.of(zones.get(0));
        ZonedDateTime now = ZonedDateTime.now(zone).withSecond(0).withNano(0);
        LocalDate windowStart = now.toLocalDate().minusDays(365);
        OffsetDateTime anchor = DemoStockYear.START.atTime(9, 0).atZone(zone).toOffsetDateTime();
        Map<String, Item> items = new LinkedHashMap<>();
        DemoStock.items().forEach(item -> items.put(item.code(), item));

        Setup setup = ensureSetup(restaurant, branches, items, anchor, YearMonth.from(now));
        DemoStockYear.Result year = new DemoStockYear(zone, windowStart, now).run();

        Set<UUID> approved = new HashSet<>();
        int counts = writeCounts(restaurant, setup, year.counts(), now.toOffsetDateTime(), approved);
        Map<String, Long> added = new HashMap<>();
        Map<String, OffsetDateTime> lastMove = new HashMap<>();
        int moves = writeMoves(setup, year.moves(), approved, added, lastMove);
        int levels = writeLevels(setup, year, added, lastMove, anchor, now.toOffsetDateTime());
        int prices = writePrices(restaurant, setup, items, year.priceChanges(), YearMonth.from(now), zone);
        int removed = removeOld(windowStart.atStartOfDay(zone).toOffsetDateTime());

        if (setup.created + counts + moves + levels + prices + removed > 0) {
            notifier.changedAfterCommit(restaurant);
        }
        return setup.created + " set up, " + moves + " stock changes, " + counts + " counts, " + levels + " levels, "
                + prices + " price changes added; " + removed + " older than a year taken out";
    }

    /** The seed's items and places that still exist and are in use, after the fixed rows are in. */
    private static final class Setup {
        int created;
        final Map<String, UUID> places = new HashMap<>();   // place code → id, places in use
        final Map<String, UUID> placeBranch = new HashMap<>();
        final Map<String, UUID> items = new HashMap<>();    // item code → id, items in use
        final Map<String, String> names = new HashMap<>();
        final Map<String, String> units = new HashMap<>();
    }

    // ---- fixed rows: kind, suppliers, places, items, sub-recipes, sale places ----

    private Setup ensureSetup(UUID restaurant, Map<String, UUID> branches, Map<String, Item> items, OffsetDateTime anchor,
                              YearMonth month) {
        Setup setup = new Setup();
        UUID owner = DemoPeople.FULL_OWNER;

        setup.created += jdbc.update("insert into " + t("inventory_kinds")
                        + " (id, restaurant_id, applies_to, name, created_at, updated_at, created_by, updated_by)"
                        + " values (?, ?, 'ITEM', ?, ?, ?, ?, ?) on conflict do nothing",
                KIND_ID, restaurant, DemoStock.OWN_KIND, anchor, anchor, owner, owner);
        boolean ownKind = exists("inventory_kinds", KIND_ID);

        List<Object[]> suppliers = new ArrayList<>();
        for (Supplier supplier : DemoStock.suppliers()) {
            suppliers.add(new Object[]{supplierId(supplier.key()), restaurant, supplier.name(), supplier.contact(), supplier.phone(),
                    supplier.email(), supplier.address(), supplier.notes(), anchor, anchor, owner, owner});
        }
        setup.created += insert("insert into " + t("suppliers")
                + " (id, restaurant_id, name, contact_name, phone, email, address, notes, is_active, created_at, updated_at, created_by, updated_by)"
                + " values (?, ?, ?, ?, ?, ?, ?, ?, true, ?, ?, ?, ?) on conflict do nothing", suppliers);
        Set<UUID> liveSuppliers = ids("suppliers", DemoIds.SUPPLIER, " and deleted_at is null");

        List<Object[]> supplierPlaces = new ArrayList<>();
        for (Supplier supplier : DemoStock.suppliers()) {
            if (!liveSuppliers.contains(supplierId(supplier.key()))) continue;
            for (SupplierPlace place : supplier.places()) {
                String days = place.days().stream().sorted().map(String::valueOf).collect(Collectors.joining(","));
                supplierPlaces.add(new Object[]{DemoIds.of(DemoIds.SUPPLIER_PLACE, place.key()), supplierId(supplier.key()), place.name(),
                        place.address(), place.phone(), days, anchor, anchor});
            }
        }
        setup.created += insert("insert into " + t("supplier_places")
                + " (id, supplier_id, name, address, phone, delivery_days, created_at, updated_at)"
                + " values (?, ?, ?, ?, ?, ?, ?, ?) on conflict do nothing", supplierPlaces);

        List<Object[]> places = new ArrayList<>();
        for (DemoStock.Place place : DemoStock.places()) {
            UUID branch = branches.get(place.branch());
            if (branch == null) continue;
            places.add(new Object[]{placeId(place.code()), restaurant, branch, place.code(), place.name(), place.type(), place.notes(),
                    anchor, anchor, owner, owner});
        }
        setup.created += insert("insert into " + t("inventory_locations")
                + " (id, restaurant_id, branch_id, code, name, location_type, notes, is_active, created_at, updated_at, created_by, updated_by)"
                + " values (?, ?, ?, ?, ?, ?, ?, true, ?, ?, ?, ?) on conflict do nothing", places);
        jdbc.query("select code, id, branch_id from " + t("inventory_locations") + " where id between ? and ? and deleted_at is null and is_active",
                rs -> {
                    setup.places.put(rs.getString(1), rs.getObject(2, UUID.class));
                    setup.placeBranch.put(rs.getString(1), rs.getObject(3, UUID.class));
                }, DemoIds.first(DemoIds.PLACE), DemoIds.last(DemoIds.PLACE));

        // Items: the photo goes up only for an item that isn't there yet.
        Set<UUID> knownItems = ids("inventory_items", DemoIds.ITEM, "");
        Map<String, long[]> levels = DemoStockYear.levels();
        List<Object[]> newItems = new ArrayList<>();
        int sku = 0;
        for (Item item : items.values()) {
            sku++;
            UUID id = itemId(item.code());
            if (knownItems.contains(id)) continue;
            long[] level = firstLevel(levels, item.code());
            boolean custom = item.type().equals("CUSTOM");
            UUID supplier = liveSuppliers.contains(supplierId(item.supplier())) ? supplierId(item.supplier()) : null;
            newItems.add(new Object[]{id, restaurant, item.code(), item.name(), item.description(),
                    custom && !ownKind ? "INGREDIENT" : item.type(), item.unit(), barcode(item),
                    supplierName(item.supplier()), item.supplier().substring(0, 3) + "-" + (1000 + sku * 7),
                    DemoStockYear.price(item, month).setScale(4, RoundingMode.HALF_UP),
                    level == null ? null : quantity(level[1]), level == null ? null : quantity(level[0]),
                    item.active(), item.storage(), anchor, anchor, owner, owner, photo(restaurant, item.code()),
                    custom && ownKind ? KIND_ID : null, supplier, true});
        }
        Map<String, BigDecimal> prices = new HashMap<>();
        items.values().forEach(item -> prices.put(item.code(), DemoStockYear.price(item, month)));
        for (SubRecipe sub : DemoStock.subRecipes()) {
            UUID id = DemoIds.of(DemoIds.ITEM, "sub:" + sub.code());
            if (knownItems.contains(id)) continue;
            newItems.add(new Object[]{id, restaurant, sub.code(), sub.name(), sub.method(), "PREPARED_COMPONENT", sub.unit(), null,
                    null, null, batchCost(sub, prices).divide(BigDecimal.valueOf(sub.batch()), 4, RoundingMode.HALF_UP), null, null,
                    true, "Made in the kitchen; keep chilled, use within 3 days.", anchor, anchor, owner, owner,
                    photo(restaurant, sub.code()), null, null, false});
        }
        // track_inventory: stock items are counted, sub-recipes aren't (serving them takes their ingredients).
        setup.created += insert("insert into " + t("inventory_items")
                + " (id, restaurant_id, code, name, description, item_type, base_unit, barcode, supplier_name, supplier_sku,"
                + " cost_per_unit, reorder_point, par_level, is_active, storage_notes, created_at, updated_at, created_by, updated_by,"
                + " image_url, kind_id, supplier_id, track_inventory)"
                + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict do nothing", newItems);
        jdbc.query("select code, id, name, base_unit from " + t("inventory_items")
                        + " where id between ? and ? and deleted_at is null and is_active",
                rs -> {
                    UUID id = rs.getObject(2, UUID.class);
                    // Keyed by the catalog's code, also when someone renamed the code in the app.
                    for (Item item : items.values()) {
                        if (itemId(item.code()).equals(id)) {
                            setup.items.put(item.code(), id);
                            setup.names.put(item.code(), rs.getString(3));
                            setup.units.put(item.code(), rs.getString(4));
                        }
                    }
                }, DemoIds.first(DemoIds.ITEM), DemoIds.last(DemoIds.ITEM));

        List<Object[]> supplierItems = new ArrayList<>();
        sku = 0;
        for (Item item : items.values()) {
            sku++;
            UUID id = setup.items.get(item.code());
            if (id == null || !liveSuppliers.contains(supplierId(item.supplier()))) continue;
            supplierItems.add(new Object[]{DemoIds.of(DemoIds.SUPPLIER_ITEM, item.code()), supplierId(item.supplier()), id,
                    item.supplier().substring(0, 3) + "-" + (1000 + sku * 7), prices.get(item.code()), anchor, anchor});
        }
        setup.created += insert("insert into " + t("supplier_items")
                + " (id, supplier_id, inventory_item_id, code, price, created_at, updated_at) values (?, ?, ?, ?, ?, ?, ?)"
                + " on conflict do nothing", supplierItems);

        setup.created += ensureSubRecipes(restaurant, setup, items, prices, anchor);

        List<Object[]> salePlaces = new ArrayList<>();
        for (String key : levels.keySet()) {
            String place = key.substring(0, key.indexOf('|'));
            String code = key.substring(key.indexOf('|') + 1);
            if (place.equals("WH") || !setup.places.containsKey(place) || !setup.items.containsKey(code)) continue;
            UUID branch = setup.placeBranch.get(place);
            salePlaces.add(new Object[]{DemoIds.of(DemoIds.SALE_PLACE, branch + ":" + code), restaurant, branch, setup.items.get(code),
                    setup.places.get(place), anchor, anchor});
        }
        setup.created += insert("insert into " + t("inventory_sales_sources")
                + " (id, restaurant_id, branch_id, inventory_item_id, location_id, created_at, updated_at) values (?, ?, ?, ?, ?, ?, ?)"
                + " on conflict do nothing", salePlaces);
        return setup;
    }

    private int ensureSubRecipes(UUID restaurant, Setup setup, Map<String, Item> items, Map<String, BigDecimal> prices,
                                 OffsetDateTime anchor) {
        UUID owner = DemoPeople.FULL_OWNER;
        Set<UUID> known = ids("recipes", DemoIds.RECIPE, "");
        Set<UUID> outputs = ids("inventory_items", DemoIds.ITEM, " and deleted_at is null");
        int created = 0;
        for (SubRecipe sub : DemoStock.subRecipes()) {
            UUID recipeId = DemoIds.of(DemoIds.RECIPE, sub.code());
            UUID output = DemoIds.of(DemoIds.ITEM, "sub:" + sub.code());
            if (known.contains(recipeId) || !outputs.contains(output)) continue;
            BigDecimal cost = batchCost(sub, prices).setScale(2, RoundingMode.HALF_UP);
            created += jdbc.update("insert into " + t("recipes")
                            + " (id, restaurant_id, code, name, recipe_type, status, version, yield_quantity, yield_unit, instructions,"
                            + " theoretical_cost, effective_from, output_item_id, created_at, updated_at, created_by, updated_by)"
                            + " values (?, ?, ?, ?, 'SUB_RECIPE', 'ACTIVE', 1, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict do nothing",
                    recipeId, restaurant, "SUB_" + sub.code().replace('-', '_'), sub.name(), BigDecimal.valueOf(sub.batch()), sub.unit(),
                    sub.method(), cost, anchor, output, anchor, anchor, owner, owner);
            if (!exists("recipes", recipeId)) continue;
            List<Object[]> parts = new ArrayList<>();
            int order = 0;
            for (DemoStock.Part part : sub.parts()) {
                UUID itemId = setup.items.get(part.item());
                if (itemId == null) continue;
                parts.add(new Object[]{DemoIds.of(DemoIds.RECIPE_PART, sub.code() + ":" + part.item()), recipeId, itemId,
                        setup.names.get(part.item()), BigDecimal.valueOf(part.quantity()), items.get(part.item()).unit(), order++,
                        anchor, anchor});
            }
            created += insert("insert into " + t("recipe_components")
                    + " (id, recipe_id, inventory_item_id, component_type, component_name_snapshot, quantity, unit, yield_loss_percent,"
                    + " optional_component, display_order, created_at, updated_at)"
                    + " values (?, ?, ?, 'INVENTORY_ITEM', ?, ?, ?, 0, false, ?, ?, ?) on conflict do nothing", parts);
        }
        return created;
    }

    // ---- counts ----

    private enum Stage { DRAFT, IN_PROGRESS, COMPLETED, APPROVED, CANCELLED }

    private record Saved(String status, Instant updated) {
    }

    private int writeCounts(UUID restaurant, Setup setup, List<Count> counts, OffsetDateTime now, Set<UUID> approved) {
        Map<UUID, Saved> saved = new HashMap<>();
        jdbc.query("select id, status, updated_at from " + t("inventory_counts") + " where id between ? and ?",
                rs -> {
                    saved.put(rs.getObject(1, UUID.class), new Saved(rs.getString(2), rs.getObject(3, OffsetDateTime.class).toInstant()));
                }, DemoIds.first(DemoIds.COUNT), DemoIds.last(DemoIds.COUNT));
        int written = 0;
        List<Object[]> lines = new ArrayList<>();
        for (Count count : counts) {
            UUID place = setup.places.get(count.place);
            if (place == null) continue;
            Stage stage = stageAt(count, now);
            Saved before = saved.get(count.id);
            boolean moved;
            if (before == null) {
                written += insertCount(restaurant, setup, count, stage);
                moved = true;
            } else {
                Stage was = Stage.valueOf(before.status());
                // Someone changed it in the app: it's theirs now, the seed leaves it as it is.
                if (!before.updated().equals(stageTime(count, was).toInstant())) continue;
                moved = was != stage && was != Stage.CANCELLED && was != Stage.APPROVED;
                if (moved) written += updateCount(setup, count, stage);
                else stage = was;
            }
            if (stage == Stage.APPROVED) approved.add(count.id);
            if (stage != Stage.DRAFT && (moved || stage == Stage.IN_PROGRESS)) lines.addAll(lineRows(setup, count, stage, now));
        }
        insert("insert into " + t("inventory_count_lines")
                + " (id, inventory_count_id, inventory_item_id, item_name_snapshot, expected_quantity, counted_quantity, variance_quantity,"
                + " unit, unit_cost_snapshot, variance_value, created_at, updated_at) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
                + " on conflict do nothing", lines);
        // A count that didn't make it in (its number was taken) approves nothing.
        approved.retainAll(ids("inventory_counts", DemoIds.COUNT, " and status = 'APPROVED'"));
        return written;
    }

    private int insertCount(UUID restaurant, Setup setup, Count count, Stage stage) {
        return jdbc.update("insert into " + t("inventory_counts")
                        + " (id, restaurant_id, branch_id, location_id, count_number, status, scheduled_at, completed_at, approved_by, approved_at,"
                        + " variance_value, notes, created_at, updated_at, created_by, updated_by)"
                        + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict do nothing",
                count.id, restaurant, setup.placeBranch.get(count.place), setup.places.get(count.place), count.number, stage.name(),
                count.start, completedAt(count, stage), stage == Stage.APPROVED ? count.approver : null,
                stage == Stage.APPROVED ? count.approve : null, variance(setup, count, stage), count.notes, count.created,
                stageTime(count, stage), count.counter, actorFor(count, stage));
    }

    private int updateCount(Setup setup, Count count, Stage stage) {
        return jdbc.update("update " + t("inventory_counts") + " set status = ?, completed_at = ?, approved_by = ?, approved_at = ?,"
                        + " variance_value = ?, updated_at = ?, updated_by = ? where id = ?",
                stage.name(), completedAt(count, stage), stage == Stage.APPROVED ? count.approver : null,
                stage == Stage.APPROVED ? count.approve : null, variance(setup, count, stage), stageTime(count, stage),
                actorFor(count, stage), count.id);
    }

    private List<Object[]> lineRows(Setup setup, Count count, Stage stage, OffsetDateTime now) {
        List<Line> lines = count.lines;
        int shown = lines.size();
        long spanMinutes = 60;
        OffsetDateTime end = count.complete != null ? count.complete : count.cancel;
        if (stage == Stage.IN_PROGRESS) {
            spanMinutes = Math.max(1, java.time.Duration.between(count.start, end).toMinutes());
            long gone = java.time.Duration.between(count.start, now).toMinutes();
            shown = (int) Math.min(lines.size(), Math.max(1, (lines.size() * gone + spanMinutes - 1) / spanMinutes));
        } else {
            spanMinutes = Math.max(1, java.time.Duration.between(count.start, end).toMinutes());
        }
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < shown; i++) {
            Line line = lines.get(i);
            UUID item = setup.items.get(line.item());
            if (item == null) continue;
            OffsetDateTime at = count.start.plusMinutes(spanMinutes * (i + 1) / Math.max(1, lines.size()));
            BigDecimal variance = quantity(line.counted() - line.expected());
            rows.add(new Object[]{line.id(), count.id, item, setup.names.get(line.item()), quantity(line.expected()), quantity(line.counted()),
                    variance, setup.units.get(line.item()), line.unitCost(), variance.abs().multiply(line.unitCost()).setScale(4, RoundingMode.HALF_UP),
                    at, at});
        }
        return rows;
    }

    private BigDecimal variance(Setup setup, Count count, Stage stage) {
        if (stage != Stage.COMPLETED && stage != Stage.APPROVED) return BigDecimal.ZERO;
        BigDecimal total = BigDecimal.ZERO;
        for (Line line : count.lines) {
            if (!setup.items.containsKey(line.item())) continue;
            total = total.add(quantity(Math.abs(line.counted() - line.expected())).multiply(line.unitCost()));
        }
        return total.setScale(4, RoundingMode.HALF_UP);
    }

    private static Stage stageAt(Count count, OffsetDateTime now) {
        if (count.cancel != null && !count.cancel.isAfter(now)) return Stage.CANCELLED;
        if (count.approve != null && !count.approve.isAfter(now)) return Stage.APPROVED;
        if (count.complete != null && !count.complete.isAfter(now)) return Stage.COMPLETED;
        if (!count.start.isAfter(now)) return Stage.IN_PROGRESS;
        return Stage.DRAFT;
    }

    private static OffsetDateTime stageTime(Count count, Stage stage) {
        return switch (stage) {
            case DRAFT -> count.created;
            case IN_PROGRESS -> count.start;
            case COMPLETED -> count.complete;
            case APPROVED -> count.approve;
            case CANCELLED -> count.cancel;
        };
    }

    private static OffsetDateTime completedAt(Count count, Stage stage) {
        return stage == Stage.COMPLETED || stage == Stage.APPROVED ? count.complete : null;
    }

    private static UUID actorFor(Count count, Stage stage) {
        return stage == Stage.APPROVED ? count.approver : count.counter;
    }

    // ---- stock changes and levels ----

    private int writeMoves(Setup setup, List<Move> moves, Set<UUID> approved, Map<String, Long> added,
                           Map<String, OffsetDateTime> lastMove) {
        Set<UUID> known = ids("inventory_movements", DemoIds.MOVEMENT, "");
        List<Object[]> rows = new ArrayList<>();
        for (Move move : moves) {
            if (known.contains(move.id())) continue;
            UUID place = setup.places.get(move.place());
            UUID item = setup.items.get(move.item());
            if (place == null || item == null) continue;
            if (move.type().equals("COUNT_ADJUSTMENT") && !approved.contains(move.referenceId())) continue;
            BigDecimal amount = quantity(move.milli());
            rows.add(new Object[]{move.id(), place, item, move.type(), amount, setup.units.get(move.item()), move.unitCost(),
                    amount.multiply(move.unitCost()).setScale(4, RoundingMode.HALF_UP), move.reason(),
                    move.referenceType() == null ? "" : move.referenceType(),
                    move.referenceId() == null ? "" : move.referenceId().toString(), move.at(), move.at(), move.at(), move.actor(), move.actor()});
            String key = DemoStockYear.key(move.place(), move.item());
            added.merge(key, move.milli(), Long::sum);
            lastMove.merge(key, move.at(), (a, b) -> a.isAfter(b) ? a : b);
        }
        return insert("insert into " + t("inventory_movements")
                + " (id, location_id, inventory_item_id, movement_type, quantity_delta, unit, unit_cost_snapshot, total_cost_delta, reason,"
                + " reference_type, reference_id, occurred_at, created_at, updated_at, created_by, updated_by)"
                + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, nullif(?, ''), nullif(?, '')::uuid, ?, ?, ?, ?, ?) on conflict do nothing", rows);
    }

    private int writeLevels(Setup setup, DemoStockYear.Result year, Map<String, Long> added, Map<String, OffsetDateTime> lastMove,
                            OffsetDateTime anchor, OffsetDateTime now) {
        Set<String> existing = new HashSet<>();
        jdbc.query("select location_id, inventory_item_id from " + t("inventory_levels") + " where location_id between ? and ?",
                rs -> {
                    existing.add(rs.getObject(1, UUID.class) + "|" + rs.getObject(2, UUID.class));
                }, DemoIds.first(DemoIds.PLACE), DemoIds.last(DemoIds.PLACE));
        List<Object[]> inserts = new ArrayList<>();
        List<Object[]> updates = new ArrayList<>();
        for (Map.Entry<String, long[]> level : DemoStockYear.levels().entrySet()) {
            String key = level.getKey();
            String placeCode = key.substring(0, key.indexOf('|'));
            String code = key.substring(key.indexOf('|') + 1);
            UUID place = setup.places.get(placeCode);
            UUID item = setup.items.get(code);
            if (place == null || item == null) continue;
            OffsetDateTime moved = year.lastMove().get(key);
            OffsetDateTime counted = year.lastCounted().get(key);
            if (!existing.contains(place + "|" + item)) {
                long onHand = Math.max(0, year.stock().getOrDefault(key, 0L));
                inserts.add(new Object[]{DemoIds.of(DemoIds.LEVEL, key), place, item, quantity(onHand), quantity(level.getValue()[0]),
                        quantity(level.getValue()[1]), counted, moved, anchor, now});
            } else if (added.containsKey(key) || counted != null) {
                BigDecimal delta = quantity(added.getOrDefault(key, 0L));
                updates.add(new Object[]{delta, lastMove.get(key), counted, now, place, item, delta, lastMove.get(key), counted});
            }
        }
        int written = insert("insert into " + t("inventory_levels")
                + " (id, location_id, inventory_item_id, on_hand_quantity, committed_quantity, par_quantity, reorder_quantity,"
                + " last_counted_at, last_movement_at, created_at, updated_at) values (?, ?, ?, ?, 0, ?, ?, ?, ?, ?, ?)"
                + " on conflict do nothing", inserts);
        // greatest() skips a null, so a level keeps its time when nothing newer came; a level nothing happened to isn't touched.
        insert("update " + t("inventory_levels") + " set on_hand_quantity = greatest(0, on_hand_quantity + ?),"
                + " last_movement_at = greatest(last_movement_at, ?::timestamptz), last_counted_at = greatest(last_counted_at, ?::timestamptz),"
                + " updated_at = ? where location_id = ? and inventory_item_id = ? and (?::numeric <> 0"
                + " or last_movement_at is distinct from greatest(last_movement_at, ?::timestamptz)"
                + " or last_counted_at is distinct from greatest(last_counted_at, ?::timestamptz))", updates);
        return written + (int) updates.stream().filter(row -> ((BigDecimal) row[0]).signum() != 0).count();
    }

    // ---- prices ----

    private int writePrices(UUID restaurant, Setup setup, Map<String, Item> items, List<PriceChange> changes, YearMonth month,
                            ZoneId zone) {
        Set<UUID> known = ids("audit_logs", DemoIds.ITEM_EVENT, "");
        List<Object[]> rows = new ArrayList<>();
        UUID owner = DemoPeople.FULL_OWNER;
        for (PriceChange change : changes) {
            UUID item = setup.items.get(change.item());
            if (item == null || known.contains(change.id())) continue;
            String summary = "Cost " + change.before().stripTrailingZeros().toPlainString() + " → "
                    + change.after().stripTrailingZeros().toPlainString();
            rows.add(new Object[]{change.id(), restaurant, owner, item, summary, setup.names.get(change.item()), change.at(), change.at()});
        }
        int written = insert("insert into " + t("audit_logs")
                + " (id, restaurant_id, actor_user_id, source, severity, entity_type, entity_id, action, summary, metadata_payload,"
                + " created_at, updated_at) values (?, ?, ?, 'BACK_OFFICE', 'INFO', 'INVENTORY_ITEM', ?, 'ITEM_UPDATED', ?, ?, ?, ?)"
                + " on conflict do nothing", rows);

        // The item's cost and the supplier's price follow this month's price while nobody changed them by hand (they still
        // hold one of the prices the seed gave them).
        Map<UUID, BigDecimal> costs = new HashMap<>();
        jdbc.query("select id, cost_per_unit from " + t("inventory_items") + " where id between ? and ?",
                rs -> {
                    costs.put(rs.getObject(1, UUID.class), rs.getBigDecimal(2));
                }, DemoIds.first(DemoIds.ITEM), DemoIds.last(DemoIds.ITEM));
        Map<UUID, BigDecimal> supplierPrices = new HashMap<>();
        jdbc.query("select id, price from " + t("supplier_items") + " where id between ? and ?",
                rs -> {
                    supplierPrices.put(rs.getObject(1, UUID.class), rs.getBigDecimal(2));
                }, DemoIds.first(DemoIds.SUPPLIER_ITEM), DemoIds.last(DemoIds.SUPPLIER_ITEM));
        OffsetDateTime changedAt = month.atDay(1).atTime(9, 10).atZone(zone).toOffsetDateTime();
        for (Item item : items.values()) {
            BigDecimal current = DemoStockYear.price(item, month);
            Set<BigDecimal> ours = new HashSet<>();
            for (int back = 1; back <= 13; back++) ours.add(DemoStockYear.price(item, month.minusMonths(back)).stripTrailingZeros());
            UUID id = itemId(item.code());
            BigDecimal cost = costs.get(id);
            if (cost != null && cost.compareTo(current) != 0 && ours.contains(cost.stripTrailingZeros())) {
                jdbc.update("update " + t("inventory_items") + " set cost_per_unit = ?, updated_at = ?, updated_by = ? where id = ?",
                        current.setScale(4, RoundingMode.HALF_UP), changedAt, owner, id);
            }
            UUID link = DemoIds.of(DemoIds.SUPPLIER_ITEM, item.code());
            BigDecimal price = supplierPrices.get(link);
            if (price != null && price.compareTo(current) != 0 && ours.contains(price.stripTrailingZeros())) {
                jdbc.update("update " + t("supplier_items") + " set price = ?, updated_at = ? where id = ?", current, changedAt, link);
            }
        }
        return written;
    }

    // ---- older than a year ----

    private int removeOld(OffsetDateTime windowStart) {
        int removed = jdbc.update("delete from " + t("inventory_movements") + " where id between ? and ? and occurred_at < ?",
                DemoIds.first(DemoIds.MOVEMENT), DemoIds.last(DemoIds.MOVEMENT), windowStart);
        // A count goes once its last step (the seed's updated_at: approved or cancelled) is older than the year, as
        // DemoStockYear keeps it; one changed in the app goes a year after that change.
        String oldCounts = "select id from " + t("inventory_counts") + " where id between ? and ? and updated_at < ?";
        jdbc.update("delete from " + t("inventory_count_lines") + " where inventory_count_id in (" + oldCounts + ")",
                DemoIds.first(DemoIds.COUNT), DemoIds.last(DemoIds.COUNT), windowStart);
        removed += jdbc.update("delete from " + t("inventory_counts") + " where id between ? and ? and updated_at < ?",
                DemoIds.first(DemoIds.COUNT), DemoIds.last(DemoIds.COUNT), windowStart);
        removed += jdbc.update("delete from " + t("audit_logs") + " where id between ? and ? and created_at < ?",
                DemoIds.first(DemoIds.ITEM_EVENT), DemoIds.last(DemoIds.ITEM_EVENT), windowStart);
        return removed;
    }

    // ---- small parts ----

    private String photo(UUID restaurant, String code) {
        ClassPathResource resource = new ClassPathResource("demo-seed/stock/" + code.toLowerCase(java.util.Locale.ROOT) + ".webp");
        MenuImageStorage photos = storage.getIfAvailable();
        if (photos == null || !resource.exists()) return null;
        try (InputStream in = resource.getInputStream()) {
            String key = photos.store(restaurant, in.readAllBytes(), "image/webp", ".webp");
            return photos.urlFor(key);
        } catch (IOException | RuntimeException ex) {
            log.warn("No photo for demo item {}: {}", code, ex.getMessage());
            return null;
        }
    }

    private static BigDecimal batchCost(SubRecipe sub, Map<String, BigDecimal> prices) {
        BigDecimal total = BigDecimal.ZERO;
        for (DemoStock.Part part : sub.parts()) {
            total = total.add(prices.getOrDefault(part.item(), BigDecimal.ZERO).multiply(BigDecimal.valueOf(part.quantity())));
        }
        return total;
    }

    // Packaged goods carry an in-store EAN-13 (prefix 200); fresh produce, meat, fish and bread have none.
    private static String barcode(Item item) {
        boolean packaged = item.viaWarehouse() || item.perish() == Perish.DAIRY || item.perish() == Perish.CHEESE
                || item.perish() == Perish.DRYGOOD;
        if (!packaged) return null;
        long hash = 0;
        for (byte b : item.code().getBytes(StandardCharsets.UTF_8)) hash = hash * 31 + b;
        String digits = "200" + String.format("%09d", Math.floorMod(hash, 1_000_000_000L));
        int sum = 0;
        for (int i = 0; i < 12; i++) sum += (digits.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
        return digits + (10 - sum % 10) % 10;
    }

    private static String supplierName(String key) {
        return DemoStock.suppliers().stream().filter(supplier -> supplier.key().equals(key)).map(Supplier::name).findFirst().orElse(null);
    }

    private static long[] firstLevel(Map<String, long[]> levels, String code) {
        for (Map.Entry<String, long[]> level : levels.entrySet()) {
            if (level.getKey().endsWith("|" + code)) return level.getValue();
        }
        return null;
    }

    private static BigDecimal quantity(long milli) {
        return BigDecimal.valueOf(milli, 3);
    }

    private static UUID supplierId(String key) {
        return DemoIds.of(DemoIds.SUPPLIER, key);
    }

    private static UUID placeId(String code) {
        return DemoIds.of(DemoIds.PLACE, code);
    }

    private static UUID itemId(String code) {
        return DemoIds.of(DemoIds.ITEM, code);
    }

    private Set<UUID> ids(String table, int kind, String condition) {
        return new HashSet<>(jdbc.queryForList("select id from " + t(table) + " where id between ? and ?" + condition, UUID.class,
                DemoIds.first(kind), DemoIds.last(kind)));
    }

    private boolean exists(String table, UUID id) {
        Integer found = jdbc.queryForObject("select count(*) from " + t(table) + " where id = ?", Integer.class, id);
        return found != null && found > 0;
    }

    private int insert(String sql, List<Object[]> rows) {
        int written = 0;
        for (int from = 0; from < rows.size(); from += BATCH) {
            for (int result : jdbc.batchUpdate(sql, rows.subList(from, Math.min(rows.size(), from + BATCH)))) {
                written += Math.max(0, result);
            }
        }
        return written;
    }

    private String t(String table) {
        return schema + "." + table;
    }
}
