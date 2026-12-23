package com.ledgerflow.banking.admin;

import com.ledgerflow.banking.account.AccountStatus;
import com.ledgerflow.banking.admin.AccountAdministrationService.AdminAccountView;
import com.ledgerflow.banking.admin.SystemStatisticsService.SystemStatistics;
import com.ledgerflow.banking.common.ApiException;
import com.ledgerflow.banking.common.PageResponse;
import com.ledgerflow.banking.identity.AuthenticatedUser;
import com.ledgerflow.banking.identity.RoleName;
import com.ledgerflow.banking.identity.UserAdministrationService;
import com.ledgerflow.banking.identity.UserProfile;
import com.ledgerflow.banking.monitoring.FlagReviewService;
import com.ledgerflow.banking.monitoring.FlagStatus;
import com.ledgerflow.banking.monitoring.FlagView;
import com.ledgerflow.banking.transaction.ReversalService;
import com.ledgerflow.banking.transaction.TransactionFilter;
import com.ledgerflow.banking.transaction.TransactionQueries;
import com.ledgerflow.banking.transaction.TransactionStatus;
import com.ledgerflow.banking.transaction.TransactionType;
import com.ledgerflow.banking.transaction.TransactionView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "Administration", description = "Role ADMIN")
class AdminController {

    private final UserAdministrationService userAdministration;
    private final AccountAdministrationService accountAdministration;
    private final TransactionQueries transactionQueries;
    private final ReversalService reversals;
    private final FlagReviewService flagReviews;
    private final SystemStatisticsService statistics;

    AdminController(UserAdministrationService userAdministration, AccountAdministrationService accountAdministration,
            TransactionQueries transactionQueries, ReversalService reversals, FlagReviewService flagReviews,
            SystemStatisticsService statistics) {
        this.userAdministration = userAdministration;
        this.accountAdministration = accountAdministration;
        this.transactionQueries = transactionQueries;
        this.reversals = reversals;
        this.flagReviews = flagReviews;
        this.statistics = statistics;
    }

    record ChangeAccessRequest(@NotNull Boolean enabled, @NotEmpty Set<@NotNull RoleName> roles) {
    }

    record ChangeAccountStatusRequest(@NotNull AccountStatus status, @NotBlank @Size(max = 300) String reason) {
    }

    record ReviewFlagRequest(@NotNull FlagStatus status, @Size(max = 500) String note) {
    }

    record ReversalRequest(@NotBlank @Size(max = 300) String reason) {
    }

    @GetMapping("/users")
    @Operation(summary = "Search users by name or email")
    PageResponse<UserProfile> users(@RequestParam(required = false) @Size(max = 100) String search,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return userAdministration.search(search, page, size);
    }

    @PatchMapping("/users/{id}")
    @Operation(summary = "Enable or disable a user and set roles; ends the user's sessions")
    UserProfile changeAccess(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable UUID id,
            @Valid @RequestBody ChangeAccessRequest request) {
        return userAdministration.changeAccess(admin, id, request.enabled(), request.roles());
    }

    @GetMapping("/accounts")
    @Operation(summary = "Search customer accounts")
    PageResponse<AdminAccountView> accounts(@RequestParam(required = false) @Size(max = 100) String search,
            @RequestParam(required = false) AccountStatus status,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return accountAdministration.search(search, status, page, size);
    }

    @PatchMapping("/accounts/{id}/status")
    @Operation(summary = "Freeze or unfreeze an account")
    AdminAccountView changeAccountStatus(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable UUID id,
            @Valid @RequestBody ChangeAccountStatusRequest request) {
        return accountAdministration.changeStatus(admin, id, request.status(), request.reason());
    }

    @GetMapping("/transactions")
    @Operation(summary = "Search all transactions")
    PageResponse<TransactionView> transactions(
            @RequestParam(required = false) UUID accountId,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) TransactionStatus status,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount,
            @RequestParam(required = false) @Size(max = 140) String search,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return transactionQueries.searchAll(
                new TransactionFilter(accountId, type, status, from, to, minAmount, maxAmount, search), page, size);
    }

    @PostMapping("/transactions/{id}/reversal")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Reverse a completed transaction with a compensating posting")
    TransactionView reverse(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable UUID id,
            @Valid @RequestBody ReversalRequest request) {
        UUID reversalId = reversals.reverse(admin, id, request.reason());
        return transactionQueries.findAny(reversalId).orElseThrow(() -> ApiException.notFound("Transaction"));
    }

    @GetMapping("/flags")
    @Operation(summary = "List flagged transactions")
    PageResponse<FlagView> flags(@RequestParam(required = false) FlagStatus status,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return flagReviews.list(status, page, size);
    }

    @PatchMapping("/flags/{id}")
    @Operation(summary = "Move a flag through the review workflow")
    FlagView reviewFlag(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable UUID id,
            @Valid @RequestBody ReviewFlagRequest request) {
        return flagReviews.review(admin, id, request.status(), request.note());
    }

    @GetMapping("/statistics")
    @Operation(summary = "System totals and daily volume")
    SystemStatistics statistics() {
        return statistics.collect();
    }
}
