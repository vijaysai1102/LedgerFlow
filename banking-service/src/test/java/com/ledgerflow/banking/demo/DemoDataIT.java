package com.ledgerflow.banking.demo;

import com.ledgerflow.banking.ledger.ReconciliationService;
import com.ledgerflow.banking.support.BankingApi;
import com.ledgerflow.banking.support.BankingApi.Session;
import com.ledgerflow.banking.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@TestPropertySource(properties = {"DEMO_DATA_ENABLED=true", "DEMO_PASSWORD=" + BankingApi.PASSWORD})
class DemoDataIT extends IntegrationTest {

    @Autowired
    private ReconciliationService reconciliation;
    @Autowired
    private DemoDataSeeder seeder;

    @Test
    void demoDataReconcilesFillsTheChartsAndIsSeededOnce() {
        long before = countTransactions();
        seeder.run(new DefaultApplicationArguments());
        assertThat(countTransactions()).isEqualTo(before).isGreaterThan(200);
        assertThat(reconciliation.reconcile().balanced()).isTrue();

        Session alice = api.login("alice@ledgerflow.test");
        var report = api.get(alice, "/api/v1/analytics/spending?months=6").expect(200).body();
        assertThat(report.path("categories").size()).isGreaterThanOrEqualTo(6);
        assertThat(report.path("monthlyFlows")).allMatch(month -> month.path("incoming").asDouble() > 0);
        assertThat(jdbc.sql("""
                        SELECT DISTINCT f.rule_code FROM transaction_flags f
                        JOIN transactions t ON t.id = f.transaction_id JOIN users u ON u.id = t.initiated_by
                        WHERE u.email LIKE '%@ledgerflow.test'
                        """).query(String.class).list())
                .containsExactlyInAnyOrder("LARGE_TRANSACTION", "TRANSFER_VELOCITY");
    }

    private long countTransactions() {
        return jdbc.sql("SELECT count(*) FROM transactions").query(Long.class).single();
    }
}
