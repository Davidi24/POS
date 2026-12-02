package pos.pos.settings.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Can waiters change each other's orders? TELL = yes, and the waiter is told; OWN = only their own (step 14, 2026-11-30). */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateSettingsOrderEditingRequest {

    @NotNull
    @Pattern(regexp = "TELL|OWN", message = "Choose TELL or OWN")
    private String waitersChangeOthersOrders;
}
