package pos.pos.notification.push;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

/** A phone that gets push notifications for one person (V151): its push token from Google's push service. */
@Getter
@Setter
@Entity
@Table(name = "push_devices")
public class PushDevice {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    // Never written to logs.
    @Column(name = "token", nullable = false, length = 500)
    private String token;

    @Column(name = "platform", nullable = false, length = 20)
    private String platform = "ANDROID";

    @Column(name = "device_name", length = 100)
    private String deviceName;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "last_seen_at", nullable = false)
    private OffsetDateTime lastSeenAt;
}
