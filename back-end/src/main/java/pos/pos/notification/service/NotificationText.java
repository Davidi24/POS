package pos.pos.notification.service;

/**
 * Notification words kept within what's stored and shown: spaces tidied, cut at a whole character (never half an emoji)
 * with "…" when too long. The thing a notification is about keeps its full text; a notification only quotes it.
 */
public final class NotificationText {

    public static final int TITLE_MAX = 150;
    public static final int BODY_MAX = 600;

    private NotificationText() {
    }

    public static String clip(String text, int max) {
        if (text == null) {
            return null;
        }
        String tidy = text.replaceAll("\\s+", " ").trim();
        if (tidy.isEmpty()) {
            return null;
        }
        if (tidy.codePointCount(0, tidy.length()) <= max) {
            return tidy;
        }
        int end = tidy.offsetByCodePoints(0, max - 1);
        return tidy.substring(0, end).stripTrailing() + "…";
    }

    /** A short quote of something a person typed (a note, a problem), for the middle of a message. */
    public static String quote(String text, int max) {
        String clipped = clip(text, max);
        return clipped == null ? "" : "“" + clipped + "”";
    }
}
