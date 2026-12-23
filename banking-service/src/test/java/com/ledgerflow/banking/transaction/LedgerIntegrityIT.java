package com.ledgerflow.banking.transaction;

import com.ledgerflow.banking.ledger.ReconciliationReport;
import com.ledgerflow.banking.ledger.ReconciliationService;
import com.ledgerflow.banking.support.BankingApi.Session;
import com.ledgerflow.banking.support.BankingApi.TestAccount;
import com.ledgerflow.banking.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Goes around the application and shows that PostgreSQL itself protects the ledger. */
class LedgerIntegrityIT extends IntegrationTest {

    @Autowired
    private TransactionTemplate transactions;
    @Autowired
    private ReconciliationService reconciliation;

    private Session customer;
    private TestAccount account;
    private UUID transactionId;

    @BeforeEach
    void createHistory() {
        customer = api.newCustomer();
        account = api.openAccount(customer, "100.00");
        transactionId = jdbc.sql("SELECT id FROM transactions WHERE destination_account_id = :id")
                .param("id", account.id()).query(UUID.class).single();
    }

    @Test
    void ledgerEntriesCannotBeChangedOrRemoved() {
        assertRefused("UPDATE ledger_entries SET amount = 1 WHERE transaction_id = :id", "append-only");
        assertRefused("DELETE FROM ledger_entries WHERE transaction_id = :id", "append-only");
        assertThatThrownBy(() -> jdbc.sql("TRUNCATE ledger_entries").update()).hasMessageContaining("append-only");
    }

    @Test
    void transactionsCannotBeEditedOrRemoved() {
        assertRefused("UPDATE transactions SET amount = 1 WHERE id = :id", "final");
        assertRefused("DELETE FROM transactions WHERE id = :id", "append-only");
    }

    @Test
    void auditLogCannotBeRewritten() {
        assertThatThrownBy(() -> jdbc.sql("UPDATE audit_logs SET detail = 'x'").update())
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM audit_logs").update()).hasMessageContaining("append-only");
    }

    @Test
    void anUnbalancedTransactionCannotCommit() {
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            UUID unbalanced = insertTransactionHeader();
            insertEntry(unbalanced, account.id(), "CREDIT", "10.00");
        })).hasStackTraceContaining("unbalanced");
    }

    @Test
    void aCompletedTransactionWithoutEntriesCannotCommit() {
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> insertTransactionHeader()))
                .hasStackTraceContaining("unbalanced");
    }

    @Test
    void anExtraEntryCannotBeAddedToAFinishedTransaction() {
        TestAccount other = api.openAccount(customer, "0");
        assertThatThrownBy(() -> transactions.executeWithoutResult(
                status -> insertEntry(transactionId, other.id(), "CREDIT", "10.00")))
                .hasStackTraceContaining("unbalanced");
    }

    @Test
    void aNegativeCustomerBalanceIsImpossible() {
        assertThatThrownBy(() -> jdbc.sql("UPDATE accounts SET balance = -1 WHERE id = :id").param("id", account.id())
                .update()).hasMessageContaining("ck_accounts_no_overdraft");
    }

    @Test
    void reconciliationFindsABalanceThatDoesNotMatchTheLedger() {
        assertThat(reconciliation.reconcile().balanced()).isTrue();
        jdbc.sql("UPDATE accounts SET balance = balance + 5 WHERE id = :id").param("id", account.id()).update();
        try {
            ReconciliationReport report = reconciliation.reconcile();
            assertThat(report.balanced()).isFalse();
            assertThat(report.accountMismatches()).singleElement().satisfies(mismatch -> {
                assertThat(mismatch.accountId()).isEqualTo(account.id());
                assertThat(mismatch.storedBalance()).isEqualByComparingTo("105.00");
                assertThat(mismatch.ledgerBalance()).isEqualByComparingTo("100.00");
            });
        } finally {
            jdbc.sql("UPDATE accounts SET balance = balance - 5 WHERE id = :id").param("id", account.id()).update();
        }
    }

    private void assertRefused(String sql, String message) {
        assertThatThrownBy(() -> jdbc.sql(sql).param("id", transactionId).update()).hasMessageContaining(message);
    }

    private UUID insertTransactionHeader() {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                        INSERT INTO transactions (id, reference, type, status, amount, source_account_id,
                            destination_account_id, initiated_by, category, correlation_id, created_at)
                        VALUES (:id, :reference, 'DEPOSIT', 'COMPLETED', 10, '00000000-0000-0000-0000-000000000001',
                            :accountId, :userId, 'INCOME', 'manual', now())
                        """)
                .param("id", id).param("reference", id.toString().substring(0, 30))
                .param("accountId", account.id()).param("userId", customer.userId()).update();
        return id;
    }

    private void insertEntry(UUID ownerTransactionId, UUID accountId, String direction, String amount) {
        jdbc.sql("""
                        INSERT INTO ledger_entries
                            (transaction_id, account_id, direction, amount, balance_after, created_at)
                        VALUES (:transactionId, :accountId, :direction, CAST(:amount AS numeric), 0, now())
                        """)
                .param("transactionId", ownerTransactionId).param("accountId", accountId)
                .param("direction", direction).param("amount", amount).update();
    }
}
