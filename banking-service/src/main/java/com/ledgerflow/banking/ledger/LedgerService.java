package com.ledgerflow.banking.ledger;

import com.ledgerflow.banking.account.Account;
import com.ledgerflow.banking.transaction.RejectionCode;
import com.ledgerflow.banking.transaction.Transaction;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The only code that changes a balance. The caller must already hold row locks on both accounts.
 * PostgreSQL checks the result again at commit (see migration V2).
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class LedgerService {

    private final EntityManager entityManager;

    LedgerService(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public Transaction post(PostingDraft draft, Account source, Account destination) {
        Transaction transaction = Transaction.completed(draft, source.getId(), destination.getId());
        entityManager.persist(transaction);

        source.debit(draft.amount(), draft.occurredAt());
        destination.credit(draft.amount(), draft.occurredAt());
        entityManager.persist(entry(transaction, source, EntryDirection.DEBIT, draft));
        entityManager.persist(entry(transaction, destination, EntryDirection.CREDIT, draft));
        entityManager.flush();
        return transaction;
    }

    /** Keeps a record of a refused request. No ledger entry is written and no balance changes. */
    public Transaction recordRejection(PostingDraft draft, Account source, Account destination, RejectionCode code) {
        Transaction transaction = Transaction.rejected(draft, source.getId(), destination.getId(), code);
        entityManager.persist(transaction);
        entityManager.flush();
        return transaction;
    }

    private static LedgerEntry entry(Transaction transaction, Account account, EntryDirection direction,
            PostingDraft draft) {
        return new LedgerEntry(transaction.getId(), account.getId(), direction, draft.amount(), account.getBalance(),
                draft.occurredAt());
    }
}
