package pos.pos.settings.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pos.pos.settings.dto.SettingsResponse;
import pos.pos.settings.dto.UpdateSettingsNotificationsRequest;
import pos.pos.settings.dto.UpdateSettingsOrderEditingRequest;
import pos.pos.settings.dto.UpdateRestaurantSettingsRequest;
import pos.pos.settings.dto.UpdateSettingsBillingRequest;
import pos.pos.settings.dto.UpdateSettingsInventoryRequest;
import pos.pos.settings.dto.UpdateSettingsDefaultBranchRequest;
import pos.pos.settings.dto.UpdateSettingsLocalizationRequest;
import pos.pos.settings.dto.UpdateSettingsOrderChannelsRequest;
import pos.pos.settings.dto.UpdateSettingsSequencePrefixesRequest;
import pos.pos.settings.dto.UpdateSettingsPreOrdersRequest;
import pos.pos.settings.dto.UpdateSettingsReservationPolicyRequest;
import pos.pos.settings.dto.UpdateSettingsKitchenStatusRequest;
import pos.pos.settings.dto.UpdateSettingsShiftsRequest;
import pos.pos.settings.dto.UpdateSettingsStaffPermissionsRequest;
import pos.pos.settings.service.SettingsService;

import java.util.UUID;

@Tag(name = "Settings")
@Validated
@RestController
@RequestMapping("/restaurants/{restaurantId}/settings")
@RequiredArgsConstructor
public class SettingsController {

    private final SettingsService settingsService;

    @GetMapping
    @PreAuthorize("hasAuthority('SETTINGS_READ')")
    @Operation(summary = "Get restaurant settings")
    public ResponseEntity<SettingsResponse> getSettings(
            @PathVariable UUID restaurantId,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.getSettings(authentication, restaurantId));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('SETTINGS_UPDATE')")
    @Operation(summary = "Replace restaurant settings core fields")
    public ResponseEntity<SettingsResponse> updateSettings(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody UpdateRestaurantSettingsRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.updateSettings(authentication, restaurantId, request));
    }

    @PatchMapping("/default-branch")
    @PreAuthorize("hasAuthority('SETTINGS_UPDATE')")
    @Operation(summary = "Update the default branch for restaurant settings")
    public ResponseEntity<SettingsResponse> updateDefaultBranch(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody UpdateSettingsDefaultBranchRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.updateDefaultBranch(authentication, restaurantId, request));
    }

    @PatchMapping("/localization")
    @PreAuthorize("hasAuthority('SETTINGS_UPDATE')")
    @Operation(summary = "Update localization and calendar-related settings")
    public ResponseEntity<SettingsResponse> updateLocalization(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody UpdateSettingsLocalizationRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.updateLocalization(authentication, restaurantId, request));
    }

    @PatchMapping("/sequence-prefixes")
    @PreAuthorize("hasAuthority('SETTINGS_UPDATE')")
    @Operation(summary = "Update sequence prefixes used by orders and invoices")
    public ResponseEntity<SettingsResponse> updateSequencePrefixes(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody UpdateSettingsSequencePrefixesRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.updateSequencePrefixes(authentication, restaurantId, request));
    }

    @PatchMapping("/billing")
    @PreAuthorize("hasAuthority('SETTINGS_MONEY')")
    @Operation(summary = "Update billing-related settings")
    public ResponseEntity<SettingsResponse> updateBilling(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody UpdateSettingsBillingRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.updateBilling(authentication, restaurantId, request));
    }

    @PatchMapping("/order-channels")
    @PreAuthorize("hasAuthority('SETTINGS_UPDATE')")
    @Operation(summary = "Update order channel and ticket behavior settings")
    public ResponseEntity<SettingsResponse> updateOrderChannels(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody UpdateSettingsOrderChannelsRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.updateOrderChannels(authentication, restaurantId, request));
    }

    @PatchMapping("/staff-permissions")
    @PreAuthorize("hasAuthority('SETTINGS_UPDATE')")
    @Operation(summary = "Update which staff roles Admins may manage (Owner and Co-Owner only)")
    public ResponseEntity<SettingsResponse> updateStaffPermissions(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody UpdateSettingsStaffPermissionsRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.updateStaffPermissions(authentication, restaurantId, request));
    }

    @PatchMapping("/pre-orders")
    @PreAuthorize("hasAuthority('SETTINGS_UPDATE')")
    @Operation(summary = "Turn reservation pre-orders on or off and set when they go to the kitchen")
    public ResponseEntity<SettingsResponse> updatePreOrders(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody UpdateSettingsPreOrdersRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.updatePreOrders(authentication, restaurantId, request));
    }

    @PatchMapping("/reservation-policy")
    @PreAuthorize("hasAuthority('SETTINGS_UPDATE')")
    @Operation(summary = "Set the reservation policy times and limits (holds, reminders, approvals, corrections)")
    public ResponseEntity<SettingsResponse> updateReservationPolicy(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody UpdateSettingsReservationPolicyRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.updateReservationPolicy(authentication, restaurantId, request));
    }

    @PatchMapping("/kitchen-status")
    @PreAuthorize("hasAuthority('SETTINGS_UPDATE')")
    @Operation(summary = "Set when the waiters' Kitchen Status marks orders as slow and ready food as waiting")
    public ResponseEntity<SettingsResponse> updateKitchenStatus(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody UpdateSettingsKitchenStatusRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.updateKitchenStatus(authentication, restaurantId, request));
    }

    @PatchMapping("/tables")
    @PreAuthorize("hasAuthority('SETTINGS_UPDATE')")
    @Operation(summary = "Set how many guests a table takes, and who is told when it has too many")
    public ResponseEntity<SettingsResponse> updateTables(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody pos.pos.settings.dto.UpdateSettingsTablesRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.updateTables(authentication, restaurantId, request));
    }

    @PatchMapping("/notifications")
    @PreAuthorize("hasAuthority('SETTINGS_UPDATE')")
    public ResponseEntity<SettingsResponse> updateNotifications(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody UpdateSettingsNotificationsRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.updateNotifications(authentication, restaurantId, request));
    }

    @PatchMapping("/order-editing")
    @PreAuthorize("hasAuthority('SETTINGS_UPDATE')")
    public ResponseEntity<SettingsResponse> updateOrderEditing(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody UpdateSettingsOrderEditingRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.updateOrderEditing(authentication, restaurantId, request));
    }

    @PatchMapping("/till-lock")
    @PreAuthorize("hasAuthority('DEVICES_MANAGE')")
    @Operation(summary = "When a till locks, and how many wrong PINs pause it for how long")
    public ResponseEntity<SettingsResponse> updateTillLock(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody pos.pos.settings.dto.UpdateSettingsTillLockRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.updateTillLock(authentication, restaurantId, request));
    }

    @PatchMapping("/printing")
    @PreAuthorize("hasAuthority('SETTINGS_UPDATE')")
    @Operation(summary = "When kitchen tickets, bills and receipts print by themselves")
    public ResponseEntity<SettingsResponse> updatePrinting(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody pos.pos.settings.dto.UpdateSettingsPrintingRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.updatePrinting(authentication, restaurantId, request));
    }

    @PatchMapping("/inventory")
    @PreAuthorize("hasAuthority('SETTINGS_UPDATE')")
    @Operation(summary = "Set from what value stock counts as valuable on the Inventory overview")
    public ResponseEntity<SettingsResponse> updateInventory(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody UpdateSettingsInventoryRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.updateInventory(authentication, restaurantId, request));
    }

    @PatchMapping("/shifts")
    @PreAuthorize("hasAuthority('SETTINGS_UPDATE')")
    @Operation(summary = "Set the shift rules (how early staff can clock in)")
    public ResponseEntity<SettingsResponse> updateShifts(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody UpdateSettingsShiftsRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.updateShifts(authentication, restaurantId, request));
    }

    @PatchMapping("/payments")
    @PreAuthorize("hasAuthority('SETTINGS_MONEY')")
    @Operation(summary = "Set tips, closing paid orders and the refund window")
    public ResponseEntity<SettingsResponse> updatePayments(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody pos.pos.settings.dto.UpdateSettingsPaymentsRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.updatePayments(authentication, restaurantId, request));
    }

    @PatchMapping("/fraud-checks")
    @PreAuthorize("hasAuthority('SETTINGS_MONEY')")
    @Operation(summary = "Set when discounts, refunds, removals and tips are flagged for review, and which checks run")
    public ResponseEntity<SettingsResponse> updateFraudChecks(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody pos.pos.settings.dto.UpdateSettingsFraudRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.updateFraudChecks(authentication, restaurantId, request));
    }

    @PostMapping("/reset")
    @PreAuthorize("hasAuthority('SETTINGS_UPDATE')")
    @Operation(summary = "Reset restaurant settings core fields to defaults")
    public ResponseEntity<SettingsResponse> resetSettings(
            @PathVariable UUID restaurantId,
            Authentication authentication
    ) {
        return ResponseEntity.ok(settingsService.resetSettings(authentication, restaurantId));
    }
}
