package com.ledgerflow.banking.ledger;

import com.ledgerflow.banking.ledger.ReconciliationReport.AccountMismatch;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Recomputes every balance from the ledger and compares it with what is stored. */
@Service
public class ReconciliationService {

    private static final int MAXIMUM_REPORTED_PROBLEMS = 100;

    private final JdbcClient jdbc;
    private final Clock clock;

    ReconciliationService(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    private record Totals(long entryCount, BigDecimal debits, BigDecimal credits) {
    }

    // REPEATABLE_READ gives all queries one snapshot, so transfers in flight cannot look like mismatches.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ReconciliationReport reconcile() {
        Totals totals = jdbc.sql("""
                        SELECT count(*) AS entry_count,
                               coalesce(sum(amount) FILTER (WHERE direction = 'DEBIT'), 0) AS debits,
                               coalesce(sum(amount) FILTER (WHERE direction = 'CREDIT'), 0) AS credits
                        FROM ledger_entries
                        """)
                .query((row, index) -> new Totals(row.getLong("entry_count"), row.getBigDecimal("debits"),
                        row.getBigDecimal("credits")))
                .single();
        long transactionCount = jdbc.sql("SELECT count(*) FROM transactions WHERE status <> 'REJECTED'")
                .query(Long.class).single();
        BigDecimal sumOfBalances = jdbc.sql("SELECT coalesce(sum(balance), 0) FROM accounts")
                .query(BigDecimal.class).single();
        List<AccountMismatch> mismatches = findAccountMismatches();
        List<UUID> unbalanced = findUnbalancedTransactions();
        List<UUID> overdrawn = jdbc.sql("""
                        SELECT id FROM accounts WHERE ownership = 'CUSTOMER' AND balance < 0 LIMIT :limit
                        """)
                .param("limit", MAXIMUM_REPORTED_PROBLEMS).query(UUID.class).list();

        boolean balanced = totals.debits().compareTo(totals.credits()) == 0
                && sumOfBalances.signum() == 0
                && mismatches.isEmpty() && unbalanced.isEmpty() && overdrawn.isEmpty();
        return new ReconciliationReport(clock.instant(), balanced, transactionCount, totals.entryCount(),
                totals.debits(), totals.credits(), sumOfBalances, mismatches, unbalanced, overdrawn);
    }

    private List<AccountMismatch> findAccountMismatches() {
        return jdbc.sql("""
                        SELECT a.id, a.account_number, a.balance, coalesce(l.balance, 0) AS ledger_balance
                        FROM accounts a
                        LEFT JOIN (SELECT account_id,
                                          sum(CASE direction WHEN 'CREDIT' THEN amount ELSE -amount END) AS balance
                                   FROM ledger_entries GROUP BY account_id) l ON l.account_id = a.id
                        WHERE a.balance <> coalesce(l.balance, 0)
                        LIMIT :limit
                        """)
                .param("limit", MAXIMUM_REPORTED_PROBLEMS)
                .query((row, index) -> new AccountMismatch(row.getObject("id", UUID.class),
                        row.getString("account_number"), row.getBigDecimal("balance"),
                        row.getBigDecimal("ledger_balance")))
                .list();
    }

    private List<UUID> findUnbalancedTransactions() {
        return jdbc.sql("""
                        SELECT t.id
                        FROM transactions t
                        LEFT JOIN (SELECT transaction_id,
                                          sum(amount) FILTER (WHERE direction = 'DEBIT') AS debits,
                                          sum(amount) FILTER (WHERE direction = 'CREDIT') AS credits
                                   FROM ledger_entries GROUP BY transaction_id) l ON l.transaction_id = t.id
                        WHERE (t.status <> 'REJECTED'
                               AND (l.debits IS DISTINCT FROM t.amount OR l.credits IS DISTINCT FROM t.amount))
                           OR (t.status = 'REJECTED' AND l.transaction_id IS NOT NULL)
                        LIMIT :limit
                        """)
                .param("limit", MAXIMUM_REPORTED_PROBLEMS).query(UUID.class).list();
    }
}
