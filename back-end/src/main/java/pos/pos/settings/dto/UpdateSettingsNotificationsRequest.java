package pos.pos.settings.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Who is told about the security alerts (Admin Hub → Settings → Notifications; decided 2026-11-30). Role codes, commas. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateSettingsNotificationsRequest {

    @NotNull
    @Size(max = 500)
    private String accountLockedAlertRoles;

    @NotNull
    @Size(max = 500)
    private String tillPausedAlertRoles;

    @NotNull
    @Size(max = 500)
    private String outsideNetworkAlertRoles;
}
