package pos.pos.auth.entity;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Check;
import pos.pos.auth.enums.SessionType;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(
        name = "user_sessions",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_user_sessions_token_id", columnNames = "token_id")
        },
        indexes = {
                @Index(name = "idx_user_sessions_user_id", columnList = "user_id"),
                @Index(name = "idx_user_sessions_expires_at", columnList = "expires_at"),
                @Index(name = "idx_user_sessions_refresh_token_hash", columnList = "refresh_token_hash"),
                @Index(name = "idx_user_sessions_token_id", columnList = "token_id"),
                @Index(name = "idx_user_sessions_revoked", columnList = "revoked")
        }
)
@Check(constraints = "(revoked = false) OR (revoked = true AND revoked_at IS NOT NULL)")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class UserSession {

    @Id
    @EqualsAndHashCode.Include
    @Column(name = "id", nullable = false, updatable = false, columnDefinition = "uuid")
    private UUID id;

    @Column(name = "user_id", nullable = false, columnDefinition = "uuid")
    private UUID userId;

    @Column(name = "token_id", nullable = false, columnDefinition = "uuid")
    private UUID tokenId;

    @Enumerated(EnumType.STRING)
    @Column(name = "session_type", nullable = false, length = 30)
    private SessionType sessionType;

    @Column(name = "device_name", length = 100)
    private String deviceName;

    // What the device runs ("Linux 6.17", "Android 14"), when the app says (2026-11-25).
    @Column(name = "device_system", length = 80)
    private String deviceSystem;

    @Column(name = "refresh_token_hash", nullable = false, columnDefinition = "text")
    private String refreshTokenHash;

    // The token replaced by the last renewal, still good for a few minutes while the new one is unused (V150).
    @Column(name = "previous_token_id", columnDefinition = "uuid")
    private UUID previousTokenId;

    @Column(name = "previous_refresh_token_hash", columnDefinition = "text")
    private String previousRefreshTokenHash;

    @Column(name = "rotated_at", columnDefinition = "timestamptz")
    private OffsetDateTime rotatedAt;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "user_agent", columnDefinition = "text")
    private String userAgent;

    @Column(name = "last_used_at", columnDefinition = "timestamptz")
    private OffsetDateTime lastUsedAt;

    @Column(name = "expires_at", nullable = false, columnDefinition = "timestamptz")
    private OffsetDateTime expiresAt;

    @Builder.Default
    @Column(name = "revoked", nullable = false)
    private boolean revoked = false;

    @Column(name = "revoked_at", columnDefinition = "timestamptz")
    private OffsetDateTime revokedAt;

    @Column(name = "revoked_reason", length = 100)
    private String revokedReason;

    @Column(name = "created_at", nullable = false, updatable = false, columnDefinition = "timestamptz")
    private OffsetDateTime createdAt;

    @PrePersist
    public void prePersist() {
        if (id == null) {
            id = UuidCreator.getTimeOrdered();
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        if (createdAt == null) {
            createdAt = now;
        }
    }
}
