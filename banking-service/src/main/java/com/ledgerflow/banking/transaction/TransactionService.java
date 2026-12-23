package com.ledgerflow.banking.transaction;

import com.ledgerflow.banking.account.Account;
import com.ledgerflow.banking.account.AccountRepository;
import com.ledgerflow.banking.common.ApiException;
import com.ledgerflow.banking.common.CorrelationId;
import com.ledgerflow.banking.common.Hashing;
import com.ledgerflow.banking.common.Money;
import com.ledgerflow.banking.idempotency.IdempotencyService;
import com.ledgerflow.banking.ledger.LedgerService;
import com.ledgerflow.banking.ledger.PostingDraft;
import com.ledgerflow.banking.monitoring.MonitoringService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Processes customer money movement in one READ COMMITTED transaction:
 * claim key, lock accounts in id order, decide, post or reject, append events, evaluate monitoring rules.
 */
@Service
public class TransactionService {

    private final IdempotencyService idempotency;
    private final AccountRepository accounts;
    private final TransactionPolicy policy;
    private final ActivityStatistics statistics;
    private final LedgerService ledger;
    private final TransactionEvents events;
    private final MonitoringService monitoring;
    private final Clock clock;

    TransactionService(IdempotencyService idempotency, AccountRepository accounts, TransactionPolicy policy,
            ActivityStatistics statistics, LedgerService ledger, TransactionEvents events,
            MonitoringService monitoring, Clock clock) {
        this.idempotency = idempotency;
        this.accounts = accounts;
        this.policy = policy;
        this.statistics = statistics;
        this.ledger = ledger;
        this.events = events;
        this.monitoring = monitoring;
        this.clock = clock;
    }

    /** @param replayed true when the outcome belongs to an earlier request with the same idempotency key */
    public record Outcome(UUID transactionId, boolean replayed) {
    }

    private record MoneyMovement(TransactionType type, UUID customerAccountId, UUID sourceId, UUID destinationId,
            BigDecimal amount, TransactionCategory category, String description) {

        /** Length prefixes keep different field combinations from producing the same text. */
        String fingerprint() {
            return Hashing.sha256Hex(Stream.of(type.name(), sourceId.toString(), destinationId.toString(),
                            amount.toPlainString(), category.name(), description == null ? "" : description)
                    .map(field -> field.length() + ":" + field)
                    .collect(Collectors.joining("|")));
        }
    }

    @Transactional
    public Outcome transfer(UUID userId, String idempotencyKey, UUID sourceAccountId, String destinationAccountNumber,
            BigDecimal amount, TransactionCategory category, String description) {
        BigDecimal validAmount = Money.positive(amount);
        UUID destinationId = accounts.findCustomerAccountId(destinationAccountNumber)
                .orElseThrow(() -> ApiException.notFound("Destination account"));
        if (destinationId.equals(sourceAccountId)) {
            throw ApiException.unprocessable("SELF_TRANSFER", "Source and destination must be different accounts");
        }
        return process(userId, idempotencyKey, new MoneyMovement(TransactionType.TRANSFER, sourceAccountId,
                sourceAccountId, destinationId, validAmount, category, description));
    }

    @Transactional
    public Outcome deposit(UUID userId, String idempotencyKey, UUID accountId, BigDecimal amount, String description) {
        return process(userId, idempotencyKey, new MoneyMovement(TransactionType.DEPOSIT, accountId,
                Account.CLEARING_ACCOUNT_ID, accountId, Money.positive(amount), TransactionCategory.INCOME,
                description));
    }

    @Transactional
    public Outcome withdraw(UUID userId, String idempotencyKey, UUID accountId, BigDecimal amount, String description) {
        return process(userId, idempotencyKey, new MoneyMovement(TransactionType.WITHDRAWAL, accountId,
                accountId, Account.CLEARING_ACCOUNT_ID, Money.positive(amount), TransactionCategory.CASH,
                description));
    }

    private Outcome process(UUID userId, String idempotencyKey, MoneyMovement movement) {
        Optional<UUID> earlierTransaction = idempotency.claim(userId, idempotencyKey, movement.fingerprint());
        if (earlierTransaction.isPresent()) {
            return new Outcome(earlierTransaction.get(), true);
        }
        List<Account> locked = accounts.lockInOrder(List.of(movement.sourceId(), movement.destinationId()));
        Account source = requireAccount(locked, movement.sourceId());
        Account destination = requireAccount(locked, movement.destinationId());
        Account customerAccount = movement.customerAccountId().equals(source.getId()) ? source : destination;
        if (!customerAccount.isOwnedBy(userId)) {
            throw ApiException.notFound("Account");
        }

        // Read after the locks are held, so created_at order matches the order balances changed in.
        Instant now = clock.instant();
        PostingDraft draft = new PostingDraft(movement.type(), movement.amount(), userId, movement.category(),
                movement.description(), null, CorrelationId.current(), now);
        Instant startOfDay = now.truncatedTo(ChronoUnit.DAYS);
        Transaction transaction = policy.findRejection(source, destination, movement.amount(),
                        () -> statistics.completedOutgoingAmount(source.getId(), startOfDay))
                .map(code -> ledger.recordRejection(draft, source, destination, code))
                .orElseGet(() -> ledger.post(draft, source, destination));

        idempotency.complete(userId, idempotencyKey, transaction.getId());
        events.publishOutcome(transaction, source, destination);
        monitoring.evaluate(transaction);
        return new Outcome(transaction.getId(), false);
    }

    private static Account requireAccount(List<Account> locked, UUID accountId) {
        return locked.stream().filter(account -> account.getId().equals(accountId)).findFirst()
                .orElseThrow(() -> ApiException.notFound("Account"));
    }
}
