package pos.pos.notification.push;

import org.springframework.stereotype.Component;

import java.util.Map;

/** Until a Firebase project is connected (step 6): phones register, nothing is pushed. */
@Component
public class NoPushGateway implements PushGateway {

    @Override
    public boolean enabled() {
        return false;
    }

    @Override
    public boolean send(String token, String title, String body, Map<String, String> data) {
        return true;
    }
}
