package pos.pos.notification.push;

import java.util.Map;

/**
 * Sends one push notification to one phone token. Without a Firebase project set up (the user's, step 6) nothing is sent:
 * {@link NoPushGateway}. Tokens and credentials are never logged.
 */
public interface PushGateway {

    /** Whether pushes really go out. */
    boolean enabled();

    /** Sends [title]/[body] with [data] (what the app opens on a tap); false when the token is gone and should be forgotten. */
    boolean send(String token, String title, String body, Map<String, String> data);
}
