package com.ledgerflow.banking.transaction;

import com.ledgerflow.banking.account.Account;
import com.ledgerflow.banking.account.AccountOwnership;
import com.ledgerflow.banking.account.AccountRepository;
import com.ledgerflow.banking.account.AccountStatus;
import com.ledgerflow.banking.audit.AuditAction;
import com.ledgerflow.banking.audit.AuditService;
import com.ledgerflow.banking.common.ApiException;
import com.ledgerflow.banking.common.CorrelationId;
import com.ledgerflow.banking.identity.AuthenticatedUser;
import com.ledgerflow.banking.ledger.LedgerService;
import com.ledgerflow.banking.ledger.PostingDraft;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Corrects a transaction by posting its mirror image. History is never edited. */
@Service
public class ReversalService {

    private final TransactionRepository transactions;
    private final AccountRepository accounts;
    private final LedgerService ledger;
    private final TransactionEvents events;
    private final AuditService audit;
    private final Clock clock;

    ReversalService(TransactionRepository transactions, AccountRepository accounts, LedgerService ledger,
            TransactionEvents events, AuditService audit, Clock clock) {
        this.transactions = transactions;
        this.accounts = accounts;
        this.ledger = ledger;
        this.events = events;
        this.audit = audit;
        this.clock = clock;
    }

    /** Frozen accounts are allowed, because correcting them is an administrative action. */
    @Transactional
    public UUID reverse(AuthenticatedUser admin, UUID transactionId, String reason) {
        Transaction original = transactions.findForReversal(transactionId)
                .orElseThrow(() -> ApiException.notFound("Transaction"));
        original.markReversed();

        List<Account> locked = accounts.lockInOrder(
                List.of(original.getSourceAccountId(), original.getDestinationAccountId()));
        Account payer = find(locked, original.getDestinationAccountId());
        Account payee = find(locked, original.getSourceAccountId());
        if (payer.getStatus() == AccountStatus.CLOSED || payee.getStatus() == AccountStatus.CLOSED) {
            throw ApiException.unprocessable("ACCOUNT_CLOSED", "An account in this transaction is closed");
        }
        if (payer.getOwnership() == AccountOwnership.CUSTOMER
                && payer.getBalance().compareTo(original.getAmount()) < 0) {
            throw ApiException.unprocessable("INSUFFICIENT_FUNDS",
                    "The receiving account no longer holds enough funds to reverse this transaction");
        }
        Transaction reversal = ledger.post(new PostingDraft(TransactionType.REVERSAL, original.getAmount(), admin.id(),
                original.getCategory(), "Reversal of " + original.getReference(), original.getId(),
                CorrelationId.current(), clock.instant()), payer, payee);
        events.publishOutcome(reversal, payer, payee);
        audit.record(admin.id(), admin.email(), AuditAction.TRANSACTION_REVERSED, "TRANSACTION", transactionId, reason);
        return reversal.getId();
    }

    private static Account find(List<Account> locked, UUID accountId) {
        return locked.stream().filter(account -> account.getId().equals(accountId)).findFirst().orElseThrow();
    }
}
