package pos.pos.demo.stock;

import java.util.List;
import java.util.Set;

/**
 * What Oakridge Kitchen keeps in stock: its places, suppliers and items, and how much each branch uses a day. The year of stock
 * changes is worked out from this by {@link DemoStockYear}; nothing here is a date.
 */
final class DemoStock {

    /** Where an item lives in a branch. */
    enum Home { WALK_IN, FREEZER, DRY, BAR }

    /** How an item goes bad, for waste. */
    enum Perish { PRODUCE, ROOT, HERBS, MEAT, FISH, DAIRY, CHEESE, BREAD, BOTTLE, DRYGOOD, FROZEN, PACKAGING }

    /** How its use and price move with the year. */
    enum Season { NONE, SUMMER_DRINK, WINTER, SEAFOOD, PRODUCE }

    static final String LONDON = "MAIN";
    static final String SEASIDE = "SEASIDE";
    static final String WAREHOUSE = "WAREHOUSE";

    record Place(String code, String name, String branch, String type, Home home, String notes) {
    }

    record SupplierPlace(String key, String name, String address, String phone, Set<Integer> days, Set<String> delivers,
                         boolean everyOtherWeek, int arrives) {
    }

    record Supplier(String key, String name, String contact, String phone, String email, String address, String notes,
                    List<SupplierPlace> places) {
    }

    /**
     * [use] is what London uses on an average day, [seaside] how much of that the seaside branch uses in a usual month (it
     * swings with the summer), [step] the size it's ordered in, [viaWarehouse] whether it's bought for the warehouse and
     * sent on to the branches.
     */
    record Item(String code, String name, String type, String unit, double cost, String supplier, Home home,
                boolean viaWarehouse, double use, double seaside, double step, Perish perish, Season season,
                boolean active, String description, String storage) {
        boolean countUnit() {
            return unit.equals("EACH") || unit.equals("BOTTLE") || unit.equals("PACK");
        }
    }

    record Part(String item, double quantity) {
    }

    record SubRecipe(String code, String name, String unit, double batch, String method, List<Part> parts) {
    }

    static final String OWN_KIND = "Coffee & tea";

    private DemoStock() {
    }

    static List<Place> places() {
        return List.of(
                new Place("WH", "Central warehouse", LONDON, "CENTRAL_WAREHOUSE", null,
                        "Everything that keeps: bought here and sent on to both kitchens on Mondays and Thursdays."),
                new Place("LDN-WALK", "Walk-in cooler", LONDON, "WALK_IN", Home.WALK_IN, "London. Meat on the bottom shelf."),
                new Place("LDN-FRZ", "Freezer", LONDON, "FREEZER", Home.FREEZER, "London."),
                new Place("LDN-DRY", "Dry store", LONDON, "DRY_STORAGE", Home.DRY, "London."),
                new Place("LDN-BAR", "Bar", LONDON, "BAR", Home.BAR, "London."),
                new Place("BTN-WALK", "Walk-in cooler", SEASIDE, "WALK_IN", Home.WALK_IN, "Brighton."),
                new Place("BTN-FRZ", "Freezer", SEASIDE, "FREEZER", Home.FREEZER, "Brighton."),
                new Place("BTN-DRY", "Dry store", SEASIDE, "DRY_STORAGE", Home.DRY, "Brighton."),
                new Place("BTN-BAR", "Bar", SEASIDE, "BAR", Home.BAR, "Brighton. The terrace bar opens in May."));
    }

    static List<Supplier> suppliers() {
        Set<String> both = Set.of(LONDON, SEASIDE);
        Set<String> warehouse = Set.of(WAREHOUSE);
        return List.of(
                new Supplier("GREEN", "Greenfield Produce", "Tom Hadley", "+44 20 7946 0311", "orders@greenfield.test",
                        "Nine Elms Market, London SW8 5BH", "Order by 18:00 for the next morning.",
                        List.of(new SupplierPlace("GREEN-LDN", "London market", "Nine Elms Market, London SW8 5BH", "+44 20 7946 0312",
                                        Set.of(1, 2, 3, 4, 5, 6), Set.of(LONDON), false, 7 * 60 + 30),
                                new SupplierPlace("GREEN-BTN", "Brighton depot", "Lewes Road, Brighton BN2 4GL", "+44 1632 960 313",
                                        Set.of(1, 3, 5, 6), Set.of(SEASIDE), false, 8 * 60))),
                new Supplier("HARTLEY", "Hartley's Butchers", "Mark Hartley", "+44 20 7946 0321", "orders@hartleys.test",
                        "Leadenhall Market, London EC3V 1LR", "Cuts to order; ribeye aged 21 days.",
                        List.of(new SupplierPlace("HARTLEY-LDN", "Hartley's Leadenhall", "Leadenhall Market, London EC3V 1LR",
                                "+44 20 7946 0322", Set.of(2, 5), both, false, 8 * 60 + 15))),
                new Supplier("CHANNEL", "Channel Catch Seafood", "Rachel Moore", "+44 1632 960 330", "fish@channelcatch.test",
                        "Newhaven Fish Market, Newhaven BN9 9BY", "Catch of the day by phone before 7:00.",
                        List.of(new SupplierPlace("CHANNEL-NHV", "Newhaven fish market", "Newhaven Fish Market, Newhaven BN9 9BY",
                                "+44 1632 960 331", Set.of(2, 4, 6), both, false, 9 * 60))),
                new Supplier("MEADOW", "Meadow Lane Dairy", "Paul Green", "+44 1632 960 340", "orders@meadowlane.test",
                        "Meadow Lane Farm, Horsham RH12 4QP", "Keeps the cold chain; returns taken on the next drop.",
                        List.of(new SupplierPlace("MEADOW-HSM", "Meadow Lane Horsham", "Meadow Lane Farm, Horsham RH12 4QP",
                                "+44 1632 960 341", Set.of(1, 3, 5), both, false, 7 * 60 + 45))),
                new Supplier("BAKER", "Baker's Corner", "Helen Price", "+44 20 7946 0350", "bake@bakerscorner.test",
                        "12 Bermondsey Street, London SE1 3TQ", "Bread baked overnight.",
                        List.of(new SupplierPlace("BAKER-LDN", "Baker's Corner London", "12 Bermondsey Street, London SE1 3TQ",
                                        "+44 20 7946 0351", Set.of(1, 2, 3, 4, 5, 6, 7), Set.of(LONDON), false, 7 * 60),
                                new SupplierPlace("BAKER-BTN", "Baker's Corner Brighton", "5 Gardner Street, Brighton BN1 1UP",
                                        "+44 1632 960 352", Set.of(2, 4, 6, 7), Set.of(SEASIDE), false, 7 * 60 + 20))),
                new Supplier("CITY", "City Wholesale", "Ian Foster", "+44 20 7946 0360", "sales@citywholesale.test",
                        "Park Royal Road, London NW10 7LQ", "Pallet deliveries to the warehouse only.",
                        List.of(new SupplierPlace("CITY-PR", "City Wholesale Park Royal", "Park Royal Road, London NW10 7LQ",
                                "+44 20 7946 0361", Set.of(1, 4), warehouse, false, 9 * 60 + 30))),
                new Supplier("OLIVE", "Olive Grove Imports", "Luke Harris", "+44 20 7946 0370", "luke@olivegrove.test",
                        "Southall Lane, London UB2 5NH", "Cold-pressed oil from Puglia; comes every other Wednesday.",
                        List.of(new SupplierPlace("OLIVE-SOU", "Southall warehouse", "Southall Lane, London UB2 5NH", "+44 20 7946 0371",
                                Set.of(3), warehouse, true, 11 * 60))),
                new Supplier("ROAST", "Bermondsey Coffee Roasters", "Kate Doyle", "+44 20 7946 0380", "hello@bermondseycoffee.test",
                        "Druid Street Arches, London SE1 2HH", "Roasted on Tuesdays, brought on Wednesdays.",
                        List.of(new SupplierPlace("ROAST-LDN", "Roastery", "Druid Street Arches, London SE1 2HH", "+44 20 7946 0381",
                                Set.of(3), both, false, 10 * 60))),
                new Supplier("THAMES", "Thames Beverages", "Andrew Shaw", "+44 20 7946 0390", "orders@thamesbev.test",
                        "Thames Road, Barking IG11 0HZ", "Water, soft drinks and syrups.",
                        List.of(new SupplierPlace("THAMES-BKG", "Thames Beverages Barking", "Thames Road, Barking IG11 0HZ",
                                "+44 20 7946 0391", Set.of(2, 5), warehouse, false, 10 * 60 + 30))),
                new Supplier("VINE", "Vine & Spirits Brighton", "Ellie Ward", "+44 1632 960 395", "cellar@vinespirits.test",
                        "22 Ship Street, Brighton BN1 1AD", "Wine list changes in spring and autumn.",
                        List.of(new SupplierPlace("VINE-BTN", "Vine & Spirits shop", "22 Ship Street, Brighton BN1 1AD", "+44 1632 960 396",
                                Set.of(4), warehouse, false, 12 * 60))),
                new Supplier("ECOPACK", "EcoPack Supplies", "Dawn Mills", "+44 20 7946 0399", "dawn@ecopack.test",
                        "Purley Way, Croydon CR0 4XS", "Boxes, bags, napkins and cleaning.",
                        List.of(new SupplierPlace("ECOPACK-CRO", "EcoPack Croydon", "Purley Way, Croydon CR0 4XS", "+44 20 7946 0398",
                                Set.of(1), warehouse, false, 13 * 60))));
    }

    static List<Item> items() {
        return List.of(
                // Greenfield Produce
                item("TOMATO-VINE", "Vine tomatoes", "INGREDIENT", "KILOGRAM", 1.60, "GREEN", Home.WALK_IN, 7, 1.1, 1, Perish.PRODUCE, Season.PRODUCE),
                item("CUCUMBER", "Cucumbers", "INGREDIENT", "KILOGRAM", 1.10, "GREEN", Home.WALK_IN, 3, 1.2, 1, Perish.PRODUCE, Season.PRODUCE),
                item("POTATO", "Potatoes", "INGREDIENT", "KILOGRAM", 0.85, "GREEN", Home.DRY, 10, 1.0, 5, Perish.ROOT, Season.NONE),
                item("ONION-YELLOW", "Yellow onions", "INGREDIENT", "KILOGRAM", 0.70, "GREEN", Home.DRY, 4, 0.9, 5, Perish.ROOT, Season.NONE),
                item("GARLIC", "Garlic", "INGREDIENT", "KILOGRAM", 4.50, "GREEN", Home.DRY, 0.4, 0.9, 0.5, Perish.ROOT, Season.NONE),
                item("LEMON", "Lemons", "INGREDIENT", "KILOGRAM", 1.90, "GREEN", Home.BAR, 2, 1.3, 1, Perish.PRODUCE, Season.PRODUCE),
                item("LETTUCE-ROMAINE", "Romaine lettuce", "INGREDIENT", "EACH", 0.95, "GREEN", Home.WALK_IN, 9, 1.1, 6, Perish.HERBS, Season.PRODUCE),
                item("ROCKET", "Rocket leaves", "INGREDIENT", "KILOGRAM", 6.50, "GREEN", Home.WALK_IN, 0.7, 1.0, 0.5, Perish.HERBS, Season.PRODUCE),
                item("BEET-RED", "Red beets", "INGREDIENT", "KILOGRAM", 1.20, "GREEN", Home.WALK_IN, 1.2, 0.7, 1, Perish.ROOT, Season.WINTER),
                item("BASIL", "Fresh basil bunch", "INGREDIENT", "EACH", 0.80, "GREEN", Home.WALK_IN, 4, 1.0, 2, Perish.HERBS, Season.PRODUCE),
                item("MINT", "Fresh mint", "INGREDIENT", "EACH", 0.60, "GREEN", Home.BAR, 4, 1.4, 2, Perish.HERBS, Season.SUMMER_DRINK),
                // Hartley's Butchers
                item("BEEF-RIBEYE", "Ribeye steak", "INGREDIENT", "KILOGRAM", 28.00, "HARTLEY", Home.WALK_IN, 2.8, 0.7, 0.5, Perish.MEAT, Season.NONE),
                item("BEEF-SHORTRIB", "Beef short rib, bone-in", "INGREDIENT", "KILOGRAM", 16.50, "HARTLEY", Home.WALK_IN, 2.2, 0.5, 0.5, Perish.MEAT, Season.WINTER),
                item("CHICKEN-BREAST", "Chicken breast", "INGREDIENT", "KILOGRAM", 7.40, "HARTLEY", Home.WALK_IN, 5.5, 0.9, 1, Perish.MEAT, Season.NONE),
                item("BEEF-GROUND", "Ground beef 20% fat", "INGREDIENT", "KILOGRAM", 9.80, "HARTLEY", Home.WALK_IN, 4.5, 1.1, 1, Perish.MEAT, Season.NONE),
                item("BACON", "Streaky bacon", "INGREDIENT", "KILOGRAM", 11.50, "HARTLEY", Home.WALK_IN, 1.2, 0.9, 0.5, Perish.MEAT, Season.NONE),
                item("TURKEY-SMOKED", "Smoked turkey breast, sliced", "INGREDIENT", "KILOGRAM", 13.20, "HARTLEY", Home.WALK_IN, 0.8, 0.8, 0.5, Perish.MEAT, Season.NONE),
                // Channel Catch Seafood
                item("SEABASS", "Sea bass fillet", "INGREDIENT", "KILOGRAM", 21.00, "CHANNEL", Home.WALK_IN, 1.8, 2.2, 0.5, Perish.FISH, Season.SEAFOOD),
                item("CRAB", "Crab meat, pasteurised", "INGREDIENT", "KILOGRAM", 38.00, "CHANNEL", Home.WALK_IN, 0.35, 2.0, 0.25, Perish.FISH, Season.SEAFOOD),
                // Meadow Lane Dairy
                item("MILK", "Whole milk", "INGREDIENT", "LITER", 1.10, "MEADOW", Home.BAR, 9, 0.9, 6, Perish.DAIRY, Season.NONE),
                item("CREAM-35", "Cream 35%", "INGREDIENT", "LITER", 4.10, "MEADOW", Home.WALK_IN, 2.2, 0.8, 1, Perish.DAIRY, Season.NONE),
                item("BUTTER", "Unsalted butter", "INGREDIENT", "KILOGRAM", 9.20, "MEADOW", Home.WALK_IN, 1.3, 0.8, 0.5, Perish.DAIRY, Season.NONE),
                item("EGGS", "Free-range eggs", "INGREDIENT", "EACH", 0.22, "MEADOW", Home.WALK_IN, 70, 0.9, 30, Perish.DAIRY, Season.NONE),
                item("PARMESAN", "Parmesan, 24 months", "INGREDIENT", "KILOGRAM", 18.50, "MEADOW", Home.WALK_IN, 0.6, 0.9, 0.5, Perish.CHEESE, Season.NONE),
                item("MASCARPONE", "Mascarpone", "INGREDIENT", "KILOGRAM", 8.90, "MEADOW", Home.WALK_IN, 0.8, 0.8, 0.5, Perish.DAIRY, Season.NONE),
                item("BURRATA", "Burrata 125 g", "INGREDIENT", "EACH", 2.60, "MEADOW", Home.WALK_IN, 9, 1.3, 6, Perish.DAIRY, Season.SUMMER_DRINK),
                item("CHEDDAR", "Aged cheddar slices", "INGREDIENT", "KILOGRAM", 12.40, "MEADOW", Home.WALK_IN, 0.7, 1.0, 0.5, Perish.CHEESE, Season.NONE),
                // Baker's Corner
                item("SOURDOUGH", "Sourdough loaf", "INGREDIENT", "EACH", 2.40, "BAKER", Home.DRY, 9, 0.9, 1, Perish.BREAD, Season.NONE),
                item("BUNS-BRIOCHE", "Brioche burger buns", "INGREDIENT", "EACH", 0.45, "BAKER", Home.DRY, 45, 1.2, 12, Perish.BREAD, Season.NONE),
                item("TORTILLA", "Flour tortillas 30 cm (12)", "INGREDIENT", "PACK", 3.60, "BAKER", Home.DRY, 1.2, 1.3, 1, Perish.DRYGOOD, Season.NONE),
                // City Wholesale (through the warehouse)
                warehouse("FLOUR-00", "Flour type 00", "INGREDIENT", "KILOGRAM", 0.75, "CITY", Home.DRY, 6, 0.8, 25, Perish.DRYGOOD, Season.NONE),
                warehouse("SUGAR", "Caster sugar", "INGREDIENT", "KILOGRAM", 0.95, "CITY", Home.DRY, 1.5, 0.9, 5, Perish.DRYGOOD, Season.NONE),
                warehouse("SALT-SEA", "Sea salt", "INGREDIENT", "KILOGRAM", 1.20, "CITY", Home.DRY, 0.4, 1.0, 1, Perish.DRYGOOD, Season.NONE),
                warehouse("PEPPER-BLACK", "Black peppercorns", "INGREDIENT", "KILOGRAM", 16.00, "CITY", Home.DRY, 0.08, 1.0, 0.5, Perish.DRYGOOD, Season.NONE),
                warehouse("OIL-SUNFLOWER", "Sunflower frying oil", "INGREDIENT", "LITER", 2.10, "CITY", Home.DRY, 4.5, 1.2, 10, Perish.DRYGOOD, Season.NONE),
                warehouse("FRIES", "Frozen fries 10 mm", "INGREDIENT", "KILOGRAM", 1.90, "CITY", Home.FREEZER, 10, 1.3, 10, Perish.FROZEN, Season.NONE),
                warehouse("PRAWNS-FROZEN", "Frozen prawns 21/25, peeled", "INGREDIENT", "KILOGRAM", 13.50, "CITY", Home.FREEZER, 1.0, 2.0, 2, Perish.FROZEN, Season.SEAFOOD),
                warehouse("PUFF-PASTRY", "Puff pastry sheets, frozen", "INGREDIENT", "KILOGRAM", 4.20, "CITY", Home.FREEZER, 0.8, 0.8, 2, Perish.FROZEN, Season.NONE),
                warehouse("PEAS-FROZEN", "Frozen garden peas", "INGREDIENT", "KILOGRAM", 2.10, "CITY", Home.FREEZER, 1.2, 1.0, 2.5, Perish.FROZEN, Season.NONE),
                warehouse("CHOCOLATE-70", "Dark chocolate 70%", "INGREDIENT", "KILOGRAM", 14.00, "CITY", Home.DRY, 0.4, 0.8, 1, Perish.DRYGOOD, Season.WINTER),
                warehouse("SAVOIARDI", "Savoiardi ladyfingers 400 g", "INGREDIENT", "PACK", 2.80, "CITY", Home.DRY, 2, 0.8, 10, Perish.DRYGOOD, Season.NONE),
                warehouse("PASSATA", "Tomato passata 700 g", "INGREDIENT", "BOTTLE", 1.05, "CITY", Home.DRY, 5, 1.0, 12, Perish.DRYGOOD, Season.NONE),
                warehouse("BALSAMIC", "Balsamic vinegar 500 ml", "INGREDIENT", "BOTTLE", 3.90, "CITY", Home.DRY, 0.3, 1.0, 6, Perish.BOTTLE, Season.NONE),
                new Item("PAPRIKA-SMOKED", "Smoked paprika", "INGREDIENT", "KILOGRAM", 9.00, "CITY", Home.DRY, true, 0, 0, 0.5,
                        Perish.DRYGOOD, Season.NONE, false, "Off the menu since the goulash went.", null),
                // Olive Grove Imports
                warehouse("OIL-OLIVE", "Extra virgin olive oil", "INGREDIENT", "LITER", 7.50, "OLIVE", Home.DRY, 2.8, 1.0, 5, Perish.DRYGOOD, Season.NONE),
                warehouse("OIL-TRUFFLE", "Black truffle oil 250 ml", "INGREDIENT", "BOTTLE", 12.50, "OLIVE", Home.DRY, 0.12, 0.7, 2, Perish.BOTTLE, Season.NONE),
                // Bermondsey Coffee Roasters
                item("ESPRESSO", "Espresso beans", "CUSTOM", "KILOGRAM", 19.00, "ROAST", Home.BAR, 1.7, 1.0, 1, Perish.DRYGOOD, Season.NONE),
                // Thames Beverages
                warehouse("WATER-SPARKLING", "Sparkling water 750 ml", "BEVERAGE", "BOTTLE", 0.90, "THAMES", Home.BAR, 30, 1.2, 12, Perish.BOTTLE, Season.SUMMER_DRINK),
                warehouse("TONIC", "Tonic water 200 ml", "BEVERAGE", "BOTTLE", 0.70, "THAMES", Home.BAR, 12, 1.4, 24, Perish.BOTTLE, Season.SUMMER_DRINK),
                warehouse("SODA", "Soda water 200 ml", "BEVERAGE", "BOTTLE", 0.40, "THAMES", Home.BAR, 9, 1.4, 24, Perish.BOTTLE, Season.SUMMER_DRINK),
                warehouse("COLA", "Cola 330 ml can", "FINISHED_GOOD", "EACH", 0.55, "THAMES", Home.BAR, 32, 1.5, 24, Perish.BOTTLE, Season.SUMMER_DRINK),
                warehouse("SYRUP-HIBISCUS", "Hibiscus syrup 700 ml", "BEVERAGE", "BOTTLE", 6.50, "THAMES", Home.BAR, 0.3, 1.3, 2, Perish.BOTTLE, Season.SUMMER_DRINK),
                // Vine & Spirits
                warehouse("WINE-RED", "House red wine 750 ml", "ALCOHOL", "BOTTLE", 5.50, "VINE", Home.BAR, 7, 0.8, 6, Perish.BOTTLE, Season.WINTER),
                warehouse("PROSECCO", "Prosecco DOC 750 ml", "ALCOHOL", "BOTTLE", 7.80, "VINE", Home.BAR, 5, 1.4, 6, Perish.BOTTLE, Season.SUMMER_DRINK),
                warehouse("GIN", "London dry gin 700 ml", "ALCOHOL", "BOTTLE", 18.00, "VINE", Home.BAR, 0.6, 1.3, 1, Perish.BOTTLE, Season.SUMMER_DRINK),
                warehouse("BITTER-RED", "Red bitter aperitivo 700 ml", "ALCOHOL", "BOTTLE", 16.50, "VINE", Home.BAR, 0.5, 1.3, 1, Perish.BOTTLE, Season.SUMMER_DRINK),
                warehouse("APERITIVO-ORANGE", "Orange aperitivo 700 ml", "ALCOHOL", "BOTTLE", 14.00, "VINE", Home.BAR, 0.8, 1.6, 1, Perish.BOTTLE, Season.SUMMER_DRINK),
                warehouse("VERMOUTH", "Sweet vermouth 750 ml", "ALCOHOL", "BOTTLE", 11.00, "VINE", Home.BAR, 0.3, 0.9, 1, Perish.BOTTLE, Season.NONE),
                // EcoPack
                warehouse("BOX-KRAFT", "Takeaway box, kraft", "PACKAGING", "EACH", 0.18, "ECOPACK", Home.DRY, 22, 1.4, 50, Perish.PACKAGING, Season.NONE),
                warehouse("BAG-PAPER", "Paper carrier bag", "PACKAGING", "EACH", 0.09, "ECOPACK", Home.DRY, 16, 1.4, 100, Perish.PACKAGING, Season.NONE),
                warehouse("NAPKINS", "Paper napkins (pack of 500)", "SUPPLY", "PACK", 4.20, "ECOPACK", Home.DRY, 0.7, 1.1, 4, Perish.PACKAGING, Season.NONE),
                warehouse("DETERGENT", "Dish detergent", "SUPPLY", "LITER", 1.30, "ECOPACK", Home.DRY, 1.3, 1.0, 5, Perish.PACKAGING, Season.NONE),
                warehouse("CLING-FILM", "Cling film roll", "PACKAGING", "EACH", 4.50, "ECOPACK", Home.DRY, 0.15, 1.0, 2, Perish.PACKAGING, Season.NONE));
    }

    static List<SubRecipe> subRecipes() {
        return List.of(
                new SubRecipe("SAUCE-TOMATO", "House tomato sauce", "LITER", 5,
                        "Sweat the onion and garlic in olive oil, add passata and chopped tomatoes, simmer 40 minutes, basil at the end.",
                        List.of(new Part("PASSATA", 4), new Part("TOMATO-VINE", 1.5), new Part("ONION-YELLOW", 0.5),
                                new Part("GARLIC", 0.08), new Part("OIL-OLIVE", 0.15), new Part("BASIL", 2))),
                new SubRecipe("DRESSING-CAESAR", "Caesar dressing (house)", "LITER", 1,
                        "Whisk yolks, garlic and lemon, stream in the oil, fold in grated parmesan.",
                        List.of(new Part("EGGS", 4), new Part("PARMESAN", 0.12), new Part("GARLIC", 0.02),
                                new Part("OIL-OLIVE", 0.5), new Part("LEMON", 0.2))),
                new SubRecipe("CREAM-TIRAMISU", "Tiramisu cream", "KILOGRAM", 2,
                        "Beat yolks with sugar, fold in mascarpone, then the whipped cream.",
                        List.of(new Part("MASCARPONE", 1), new Part("EGGS", 6), new Part("SUGAR", 0.25), new Part("CREAM-35", 0.4))),
                new SubRecipe("CROUTONS", "Sourdough croutons", "KILOGRAM", 1,
                        "Day-old sourdough in cubes, tossed in garlic oil and salt, baked at 180° for 12 minutes.",
                        List.of(new Part("SOURDOUGH", 2), new Part("OIL-OLIVE", 0.1), new Part("GARLIC", 0.02), new Part("SALT-SEA", 0.01))),
                new SubRecipe("MOUSSE-CHOCOLATE", "Chocolate mousse base", "KILOGRAM", 1.5,
                        "Melt the chocolate, fold in whipped cream and beaten eggs, chill four hours.",
                        List.of(new Part("CHOCOLATE-70", 0.4), new Part("CREAM-35", 0.6), new Part("EGGS", 5), new Part("SUGAR", 0.1))),
                new SubRecipe("SOUP-TOMATO", "Roasted tomato soup (batch)", "LITER", 8,
                        "Roast tomatoes, onion and garlic, blend with stock, finish with cream.",
                        List.of(new Part("TOMATO-VINE", 4), new Part("ONION-YELLOW", 0.8), new Part("GARLIC", 0.1),
                                new Part("OIL-OLIVE", 0.2), new Part("CREAM-35", 0.5))));
    }

    private static Item item(String code, String name, String type, String unit, double cost, String supplier, Home home,
                             double use, double seaside, double step, Perish perish, Season season) {
        return new Item(code, name, type, unit, cost, supplier, home, false, use, seaside, step, perish, season, true, null,
                storageFor(home));
    }

    private static Item warehouse(String code, String name, String type, String unit, double cost, String supplier, Home home,
                                  double use, double seaside, double step, Perish perish, Season season) {
        return new Item(code, name, type, unit, cost, supplier, home, true, use, seaside, step, perish, season, true, null,
                storageFor(home));
    }

    private static String storageFor(Home home) {
        return switch (home) {
            case WALK_IN -> "Keep at 0–4 °C.";
            case FREEZER -> "Keep at −18 °C.";
            case DRY -> "Cool and dry, off the floor.";
            case BAR -> "Behind the bar.";
        };
    }
}
