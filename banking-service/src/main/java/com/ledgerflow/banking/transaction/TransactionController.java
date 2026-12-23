package com.ledgerflow.banking.transaction;

import com.ledgerflow.banking.common.ApiException;
import com.ledgerflow.banking.common.PageResponse;
import com.ledgerflow.banking.common.Problems;
import com.ledgerflow.banking.identity.AuthenticatedUser;
import com.ledgerflow.banking.transaction.TransactionService.Outcome;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Transactions", description = "Role CUSTOMER, own accounts only. Money movement needs an Idempotency-Key.")
class TransactionController {

    private static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    private static final String REPLAYED_HEADER = "Idempotency-Replayed";

    private final TransactionService transactionService;
    private final TransactionQueries queries;

    TransactionController(TransactionService transactionService, TransactionQueries queries) {
        this.transactionService = transactionService;
        this.queries = queries;
    }

    record TransferRequest(
            @NotNull UUID sourceAccountId,
            @NotBlank @Size(max = 20) String destinationAccountNumber,
            @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            TransactionCategory category,
            @Size(max = 140) String description) {
    }

    record CashRequest(
            @NotNull UUID accountId,
            @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @Size(max = 140) String description) {
    }

    @PostMapping("/transfers")
    @Operation(summary = "Transfer money to another LedgerFlow account")
    ResponseEntity<?> transfer(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader(name = IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        TransactionCategory category = request.category() == null ? TransactionCategory.OTHER : request.category();
        return respond(user, transactionService.transfer(user.id(), idempotencyKey, request.sourceAccountId(),
                request.destinationAccountNumber(), request.amount(), category, request.description()));
    }

    @PostMapping("/deposits")
    @Operation(summary = "Simulate a cash deposit")
    ResponseEntity<?> deposit(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader(name = IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @Valid @RequestBody CashRequest request) {
        return respond(user, transactionService.deposit(user.id(), idempotencyKey, request.accountId(),
                request.amount(), request.description()));
    }

    @PostMapping("/withdrawals")
    @Operation(summary = "Simulate a cash withdrawal")
    ResponseEntity<?> withdraw(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader(name = IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @Valid @RequestBody CashRequest request) {
        return respond(user, transactionService.withdraw(user.id(), idempotencyKey, request.accountId(),
                request.amount(), request.description()));
    }

    @GetMapping("/transactions")
    @Operation(summary = "Search own transactions")
    PageResponse<TransactionView> search(@AuthenticationPrincipal AuthenticatedUser user,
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
        return queries.searchForCustomer(user.id(),
                new TransactionFilter(accountId, type, status, from, to, minAmount, maxAmount, search), page, size);
    }

    @GetMapping("/transactions/{id}")
    @Operation(summary = "Get one own transaction")
    TransactionView get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return requireVisible(user, id);
    }

    @GetMapping(path = "/transactions/{id}/receipt", produces = MediaType.TEXT_PLAIN_VALUE + ";charset=UTF-8")
    @Operation(summary = "Download a plain-text receipt")
    ResponseEntity<String> receipt(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        TransactionView transaction = requireVisible(user, id);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + transaction.reference() + ".txt\"")
                .body(TransactionReceipt.render(transaction));
    }

    private ResponseEntity<?> respond(AuthenticatedUser user, Outcome outcome) {
        TransactionView transaction = requireVisible(user, outcome.transactionId());
        ResponseEntity.BodyBuilder response = ResponseEntity.status(HttpStatus.CREATED);
        if (transaction.status() == TransactionStatus.REJECTED) {
            ProblemDetail problem = Problems.of(HttpStatus.UNPROCESSABLE_ENTITY, transaction.rejectionCode().name(),
                    transaction.rejectionReason());
            problem.setProperty("transactionId", transaction.id());
            problem.setProperty("reference", transaction.reference());
            return ResponseEntity.unprocessableEntity()
                    .header(REPLAYED_HEADER, Boolean.toString(outcome.replayed())).body(problem);
        }
        return response.header(REPLAYED_HEADER, Boolean.toString(outcome.replayed())).body(transaction);
    }

    private TransactionView requireVisible(AuthenticatedUser user, UUID transactionId) {
        return queries.findForCustomer(user.id(), transactionId)
                .orElseThrow(() -> ApiException.notFound("Transaction"));
    }
}
