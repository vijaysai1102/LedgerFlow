package com.ledgerflow.banking.admin;

import com.ledgerflow.banking.account.Account;
import com.ledgerflow.banking.account.AccountOwnership;
import com.ledgerflow.banking.account.AccountRepository;
import com.ledgerflow.banking.account.AccountStatus;
import com.ledgerflow.banking.account.AccountType;
import com.ledgerflow.banking.audit.AuditAction;
import com.ledgerflow.banking.audit.AuditService;
import com.ledgerflow.banking.common.ApiException;
import com.ledgerflow.banking.common.PageResponse;
import com.ledgerflow.banking.identity.AuthenticatedUser;
import com.ledgerflow.banking.identity.User;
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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AccountAdministrationService {

    private static final String FROM_FILTERED = """
            FROM accounts a JOIN users u ON u.id = a.owner_id
            WHERE a.ownership = 'CUSTOMER'
              AND (:status = '' OR a.status = :status)
              AND (:search = '' OR a.account_number LIKE '%' || :search || '%'
                   OR lower(u.full_name) LIKE '%' || lower(:search) || '%'
                   OR u.email LIKE '%' || lower(:search) || '%')
            """;

    private final AccountRepository accounts;
    private final UserRepository users;
    private final OutboxService outbox;
    private final AuditService audit;
    private final JdbcClient jdbc;
    private final Clock clock;

    AccountAdministrationService(AccountRepository accounts, UserRepository users, OutboxService outbox,
            AuditService audit, JdbcClient jdbc, Clock clock) {
        this.accounts = accounts;
        this.users = users;
        this.outbox = outbox;
        this.audit = audit;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    record AdminAccountView(UUID id, String accountNumber, AccountType type, AccountStatus status, BigDecimal balance,
            String ownerName, String ownerEmail, Instant createdAt) {
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminAccountView> search(String search, AccountStatus status, int page, int size) {
        String searchText = search == null ? "" : search.strip();
        String statusName = status == null ? "" : status.name();
        long total = jdbc.sql("SELECT count(*) " + FROM_FILTERED)
                .param("search", searchText).param("status", statusName).query(Long.class).single();
        List<AdminAccountView> items = jdbc.sql("SELECT a.*, u.full_name, u.email " + FROM_FILTERED
                        + " ORDER BY a.created_at DESC, a.id LIMIT :limit OFFSET :offset")
                .param("search", searchText).param("status", statusName)
                .param("limit", size).param("offset", (long) page * size)
                .query((row, index) -> new AdminAccountView(row.getObject("id", UUID.class),
                        row.getString("account_number"), AccountType.valueOf(row.getString("type")),
                        AccountStatus.valueOf(row.getString("status")), row.getBigDecimal("balance"),
                        row.getString("full_name"), row.getString("email"),
                        row.getTimestamp("created_at").toInstant()))
                .list();
        return PageResponse.of(items, page, size, total);
    }

    /** Takes the same row lock as transfers, so a freeze takes effect between transactions and never inside one. */
    @Transactional
    public AdminAccountView changeStatus(AuthenticatedUser admin, UUID accountId, AccountStatus newStatus,
            String reason) {
        if (newStatus == AccountStatus.CLOSED) {
            throw ApiException.unprocessable("INVALID_ACCOUNT_STATUS", "Administrators can only freeze or unfreeze");
        }
        Account account = accounts.lockInOrder(List.of(accountId)).stream()
                .filter(candidate -> candidate.getOwnership() == AccountOwnership.CUSTOMER)
                .findFirst()
                .orElseThrow(() -> ApiException.notFound("Account"));
        if (account.getStatus() == AccountStatus.CLOSED) {
            throw ApiException.unprocessable("ACCOUNT_CLOSED", "A closed account cannot be reopened");
        }
        if (account.getStatus() == newStatus) {
            throw ApiException.conflict("STATUS_UNCHANGED", "The account is already " + newStatus);
        }
        User owner = users.findById(account.getOwnerId()).orElseThrow();
        account.changeStatus(newStatus, clock.instant());
        audit.record(admin.id(), admin.email(), AuditAction.ACCOUNT_STATUS_CHANGED, "ACCOUNT", accountId,
                "status=" + newStatus + ", reason=" + reason);
        EventType eventType = newStatus == AccountStatus.FROZEN ? EventType.ACCOUNT_FROZEN : EventType.ACCOUNT_UNFROZEN;
        outbox.append(new DomainEvent(eventType, "ACCOUNT", accountId,
                List.of(new Recipient(owner.getId(), owner.getEmail(), Recipient.Role.OWNER)),
                Map.of("accountNumber", account.maskedNumber())));
        return new AdminAccountView(account.getId(), account.getAccountNumber(), account.getType(),
                account.getStatus(), account.getBalance(), owner.getFullName(), owner.getEmail(),
                account.getCreatedAt());
    }
}
