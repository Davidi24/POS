package pos.pos.notification.push;

import java.util.List;

/**
 * The kinds a person switches on or off for their phone (Profile → Notifications; step 6, 2026-11-30). Stored as
 * notification preferences on the PUSH channel with the kind as the event code. Security can't be switched off; the bell
 * in the app always keeps everything.
 */
public final class NotificationKinds {

    public static final String KITCHEN = "KITCHEN";
    public static final String TABLES = "TABLES";
    public static final String BOOKINGS = "BOOKINGS";
    public static final String PAYMENTS = "PAYMENTS";
    public static final String SECURITY = "SECURITY";
    public static final String REQUESTS = "REQUESTS";
    public static final String DEVICES = "DEVICES";
    public static final String SHIFT = "SHIFT";
    public static final String OTHER = "OTHER";

    public static final List<String> ALL = List.of(KITCHEN, TABLES, BOOKINGS, PAYMENTS, SECURITY, REQUESTS, DEVICES, SHIFT, OTHER);

    private NotificationKinds() {
    }

    /** The kind of a notification by its event code. */
    public static String of(String eventCode) {
        if (eventCode == null) return OTHER;
        String code = eventCode.toUpperCase();
        if (code.startsWith("SECURITY_")) return SECURITY;
        if (code.equals("ORDER_READY") || code.startsWith("KDS")) return KITCHEN;
        if (code.startsWith("TABLE") || code.startsWith("SPECIAL_CASE")) return TABLES;
        if (code.startsWith("RESERVATION") || code.startsWith("BOOKING")) return BOOKINGS;
        if (code.equals("ORDER_CLOSED_UNPAID") || code.startsWith("PAYMENT") || code.startsWith("ORDER")) return PAYMENTS;
        if (code.startsWith("REQUEST")) return REQUESTS;
        if (code.startsWith("DEVICE")) return DEVICES;
        if (code.startsWith("SHIFT")) return SHIFT;
        return OTHER;
    }
}
