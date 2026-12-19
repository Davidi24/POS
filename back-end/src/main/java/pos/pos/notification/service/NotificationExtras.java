package pos.pos.notification.service;

/**
 * What a notification shows besides its words (V151): whose table or order it is, or who did it; the table; whether every
 * till and tablet on the floor shows it (no one person); and whether it's urgent (security alerts, never muted).
 */
public record NotificationExtras(String personName, String tableLabel, boolean floor, boolean urgent) {

    public static final NotificationExtras NONE = new NotificationExtras(null, null, false, false);

    public static NotificationExtras of(String personName, String tableLabel) {
        return new NotificationExtras(NotificationText.clip(personName, 100), NotificationText.clip(tableLabel, 40), false, false);
    }

    public static NotificationExtras alarm() {
        return new NotificationExtras(null, null, false, true);
    }

    public NotificationExtras onTheFloor() {
        return new NotificationExtras(personName, tableLabel, true, urgent);
    }
}
