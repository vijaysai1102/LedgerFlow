package com.ledgerflow.banking.account;

import com.ledgerflow.banking.audit.AuditAction;
import com.ledgerflow.banking.audit.AuditService;
import com.ledgerflow.banking.common.ApiException;
import com.ledgerflow.banking.common.Names;
import com.ledgerflow.banking.identity.AuthenticatedUser;
import com.ledgerflow.banking.identity.UserRepository;
import com.ledgerflow.banking.outbox.DomainEvent;
import com.ledgerflow.banking.outbox.EventType;
import com.ledgerflow.banking.outbox.OutboxService;
import com.ledgerflow.banking.outbox.Recipient;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    private static final String ACCOUNT_ENTITY = "ACCOUNT";
    private static final int MAXIMUM_OPEN_ACCOUNTS = 10;

    private final AccountRepository accounts;
    private final UserRepository users;
    private final OutboxService outbox;
    private final AuditService audit;
    private final Clock clock;

    AccountService(AccountRepository accounts, UserRepository users, OutboxService outbox, AuditService audit,
            Clock clock) {
        this.accounts = accounts;
        this.users = users;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
    }

    public record BalanceView(UUID accountId, BigDecimal currentBalance, BigDecimal availableBalance, String currency,
            Instant asOf) {
    }

    public record RecipientView(String accountNumber, String displayName) {
    }

    @Transactional(readOnly = true)
    public List<AccountView> listOwned(UUID ownerId) {
        return accounts.findByOwnerIdOrderByCreatedAtAscIdAsc(ownerId).stream().map(AccountView::from).toList();
    }

    @Transactional(readOnly = true)
    public AccountView getOwned(UUID ownerId, UUID accountId) {
        return AccountView.from(requireOwned(ownerId, accountId));
    }

    @Transactional(readOnly = true)
    public BalanceView getBalance(UUID ownerId, UUID accountId) {
        Account account = requireOwned(ownerId, accountId);
        return new BalanceView(account.getId(), account.getBalance(), account.availableBalance(),
                account.getCurrency(), clock.instant());
    }

    /** Lets a sender confirm the recipient without revealing the full name. */
    @Transactional(readOnly = true)
    public RecipientView findRecipient(String accountNumber) {
        return accounts.findCustomerAccountId(accountNumber)
                .flatMap(accounts::findById)
                .filter(account -> account.getStatus() != AccountStatus.CLOSED)
                .flatMap(account -> users.findById(account.getOwnerId()))
                .map(owner -> new RecipientView(accountNumber, Names.abbreviate(owner.getFullName())))
                .orElseThrow(() -> ApiException.notFound("Recipient account"));
    }

    @Transactional
    public AccountView open(AuthenticatedUser user, AccountType type, String nickname) {
        if (type == AccountType.CLEARING) {
            throw ApiException.badRequest("INVALID_ACCOUNT_TYPE", "Choose a checking or savings account");
        }
        if (accounts.countByOwnerIdAndStatusNot(user.id(), AccountStatus.CLOSED) >= MAXIMUM_OPEN_ACCOUNTS) {
            throw ApiException.unprocessable("ACCOUNT_LIMIT_REACHED",
                    "You can have at most " + MAXIMUM_OPEN_ACCOUNTS + " open accounts");
        }
        Account account = accounts.save(new Account(user.id(), Long.toString(accounts.nextAccountNumber()), type,
                nickname, clock.instant()));
        audit.record(user.id(), user.email(), AuditAction.ACCOUNT_CREATED, ACCOUNT_ENTITY, account.getId(),
                "type=" + type);
        outbox.append(new DomainEvent(EventType.ACCOUNT_CREATED, ACCOUNT_ENTITY, account.getId(),
                List.of(new Recipient(user.id(), user.email(), Recipient.Role.OWNER)),
                Map.of("accountNumber", account.maskedNumber(), "accountType", type.name())));
        return AccountView.from(account);
    }

    @Transactional
    public AccountView close(AuthenticatedUser user, UUID accountId) {
        Account account = accounts.lockInOrder(List.of(accountId)).stream()
                .filter(candidate -> candidate.isOwnedBy(user.id()))
                .findFirst()
                .orElseThrow(() -> ApiException.notFound("Account"));
        if (!account.isActive()) {
            throw ApiException.unprocessable("ACCOUNT_NOT_ACTIVE", "Only an active account can be closed");
        }
        if (account.getBalance().signum() != 0) {
            throw ApiException.unprocessable("ACCOUNT_NOT_EMPTY", "Move the remaining balance before closing");
        }
        account.changeStatus(AccountStatus.CLOSED, clock.instant());
        audit.record(user.id(), user.email(), AuditAction.ACCOUNT_CLOSED, ACCOUNT_ENTITY, accountId, null);
        return AccountView.from(account);
    }

    /** Someone else's account is reported as missing, so ids cannot be probed. */
    private Account requireOwned(UUID ownerId, UUID accountId) {
        return accounts.findByIdAndOwnerId(accountId, ownerId).orElseThrow(() -> ApiException.notFound("Account"));
    }
}
