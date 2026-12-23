package com.ledgerflow.banking.account;

import com.ledgerflow.banking.common.PageResponse;
import com.ledgerflow.banking.identity.AuthenticatedUser;
import com.ledgerflow.banking.ledger.AccountActivityEntry;
import com.ledgerflow.banking.ledger.AccountActivityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts")
@Tag(name = "Accounts", description = "Role CUSTOMER, own accounts only")
class AccountController {

    private final AccountService accountService;
    private final AccountActivityService activityService;

    AccountController(AccountService accountService, AccountActivityService activityService) {
        this.accountService = accountService;
        this.activityService = activityService;
    }

    record OpenAccountRequest(@NotNull AccountType type, @NotBlank @Size(max = 60) String nickname) {
    }

    @GetMapping
    @Operation(summary = "List own accounts")
    List<AccountView> list(@AuthenticationPrincipal AuthenticatedUser user) {
        return accountService.listOwned(user.id());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Open a checking or savings account")
    AccountView open(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody OpenAccountRequest request) {
        return accountService.open(user, request.type(), request.nickname());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one own account")
    AccountView get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return accountService.getOwned(user.id(), id);
    }

    @GetMapping("/{id}/balance")
    @Operation(summary = "Get current and available balance")
    AccountService.BalanceView balance(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return accountService.getBalance(user.id(), id);
    }

    @GetMapping("/{id}/activity")
    @Operation(summary = "List ledger entries with the running balance")
    PageResponse<AccountActivityEntry> activity(@AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        accountService.getOwned(user.id(), id);
        return activityService.list(id, page, size);
    }

    @PostMapping("/{id}/close")
    @Operation(summary = "Close an empty account")
    AccountView close(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return accountService.close(user, id);
    }

    @GetMapping("/recipients/{accountNumber}")
    @Operation(summary = "Confirm a recipient by exact account number; the name is abbreviated")
    AccountService.RecipientView recipient(@PathVariable @Size(max = 20) String accountNumber) {
        return accountService.findRecipient(accountNumber);
    }
}
