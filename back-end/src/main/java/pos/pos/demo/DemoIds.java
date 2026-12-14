package pos.pos.demo;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

/**
 * Ids of the demo seed's rows. Every one starts with "5eed" and a four-digit kind ("5eed0030-…" is a stock change), the
 * rest comes from a name ("move:2026-12-14:LDN-WALK:TOMATO-VINE:lunch"), so the same row always gets the same id: a
 * rerun adds nothing twice, and the seed's rows can be found (and removed) by their id range without a table of their own.
 */
public final class DemoIds {

    public static final int RESTAURANT = 0x0001;
    public static final int USER = 0x0003;
    public static final int SUPPLIER = 0x0010;
    public static final int SUPPLIER_PLACE = 0x0011;
    public static final int SUPPLIER_ITEM = 0x0012;
    public static final int KIND = 0x0013;
    public static final int PLACE = 0x0020;
    public static final int ITEM = 0x0021;
    public static final int LEVEL = 0x0022;
    public static final int SALE_PLACE = 0x0023;
    public static final int RECIPE = 0x0024;
    public static final int RECIPE_PART = 0x0025;
    public static final int MOVEMENT = 0x0030;
    public static final int COUNT = 0x0031;
    public static final int COUNT_LINE = 0x0032;
    public static final int ITEM_EVENT = 0x0033;

    private DemoIds() {
    }

    /** A fixed, readable id: 5eedKKKK-0000-4000-8000-00000000NNNN. */
    public static UUID fixed(int kind, long number) {
        return new UUID(0x5eed000000000000L | ((long) kind << 32) | 0x4000L, 0x8000000000000000L | number);
    }

    /** The id of the row named [key], of kind [kind]. */
    public static UUID of(int kind, String key) {
        byte[] hash = sha256(kind + "|" + key);
        ByteBuffer buffer = ByteBuffer.wrap(hash);
        long high = buffer.getLong();
        long low = buffer.getLong();
        high = 0x5eed000000000000L | ((long) kind << 32) | (high & 0xFFFF0FFFL) | 0x4000L;
        low = (low & 0x3FFFFFFFFFFFFFFFL) | 0x8000000000000000L;
        return new UUID(high, low);
    }

    /** The lowest id of a kind, for "id between first(kind) and last(kind)". */
    public static UUID first(int kind) {
        return new UUID(0x5eed000000000000L | ((long) kind << 32), 0L);
    }

    /** The highest id of a kind. */
    public static UUID last(int kind) {
        return new UUID(0x5eed000000000000L | ((long) kind << 32) | 0xFFFFFFFFL, -1L);
    }

    private static byte[] sha256(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
