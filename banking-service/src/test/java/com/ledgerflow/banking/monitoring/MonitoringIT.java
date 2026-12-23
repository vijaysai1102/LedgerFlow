package com.ledgerflow.banking.monitoring;

import com.ledgerflow.banking.identity.RoleName;
import com.ledgerflow.banking.support.BankingApi.Response;
import com.ledgerflow.banking.support.BankingApi.Session;
import com.ledgerflow.banking.support.BankingApi.TestAccount;
import com.ledgerflow.banking.support.IntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MonitoringIT extends IntegrationTest {

    private Session customer;
    private TestAccount source;
    private TestAccount destination;

    @BeforeEach
    void openAccounts() {
        customer = api.newCustomer();
        source = api.openAccount(customer, "4000.00");
        destination = api.openAccount(api.newCustomer(), "0");
    }

    @Test
    void ordinaryActivityIsNotFlagged() {
        api.transfer(customer, source, destination, "20.00").expect(201);
        assertThat(flaggedRules()).isEmpty();
    }

    @Test
    void largeTransactionIsFlaggedAtTheThreshold() {
        api.deposit(customer, source, "4999.99").expect(201);
        assertThat(flaggedRules()).isEmpty();
        api.deposit(customer, source, "5000.00").expect(201);
        assertThat(flaggedRules()).containsExactly(LargeTransactionRule.CODE);
    }

    @Test
    void crossingTheDailyVolumeIsFlaggedOnce() {
        for (int index = 0; index < 4; index++) {
            api.deposit(customer, source, "4500.00").expect(201);
        }
        for (int index = 0; index < 4; index++) {
            api.withdraw(customer, source, "4000.00").expect(201);
        }
        api.withdraw(customer, source, "100.00").expect(201);
        assertThat(flaggedRules()).containsExactly(DailyVolumeRule.CODE);
    }

    @Test
    void rapidTransfersAreFlaggedOncePerWindow() {
        for (int index = 0; index < 4; index++) {
            api.transfer(customer, source, destination, "1.00").expect(201);
        }
        assertThat(flaggedRules()).isEmpty();
        for (int index = 0; index < 3; index++) {
            api.transfer(customer, source, destination, "1.00").expect(201);
        }
        assertThat(flaggedRules()).containsExactly(VelocityRule.CODE);
    }

    @Test
    void repeatedRejectionsAreFlaggedOncePerWindow() {
        for (int index = 0; index < 2; index++) {
            api.transfer(customer, source, destination, "9000.00").expect(422);
        }
        assertThat(flaggedRules()).isEmpty();
        for (int index = 0; index < 2; index++) {
            api.transfer(customer, source, destination, "9000.00").expect(422);
        }
        assertThat(flaggedRules()).containsExactly(RepeatedRejectionRule.CODE);
    }

    @Test
    void reviewWorkflowAllowsOnlyLegalStepsAndNeedsANote() {
        Session admin = api.newStaff(RoleName.ADMIN);
        api.deposit(customer, source, "6000.00").expect(201);
        String path = "/api/v1/admin/flags/" + flagId();

        review(admin, path, "RESOLVED", "Skipping review").expectCode(409, "ILLEGAL_FLAG_TRANSITION");
        assertThat(review(admin, path, "UNDER_REVIEW", "").expect(200).text("reviewedBy")).isEqualTo(admin.email());
        review(admin, path, "RESOLVED", " ").expectCode(400, "REVIEW_NOTE_REQUIRED");
        assertThat(review(admin, path, "RESOLVED", "Verified").expect(200).text("status")).isEqualTo("RESOLVED");
        review(admin, path, "OPEN", "Again").expectCode(409, "ILLEGAL_FLAG_TRANSITION");
        assertThat(api.get(admin, "/api/v1/admin/flags?status=RESOLVED").expect(200).body().path("items")).isNotEmpty();
    }

    @Test
    void flaggingInformsAdministratorsButNotTheCustomer() {
        Session admin = api.newStaff(RoleName.ADMIN);
        api.deposit(customer, source, "6000.00").expect(201);
        String payload = jdbc.sql("""
                        SELECT o.payload::text FROM outbox_events o
                        JOIN transaction_flags f ON f.transaction_id = o.aggregate_id
                        WHERE f.id = :id AND o.event_type = 'TransactionFlagged'
                        """)
                .param("id", flagId()).query(String.class).single();
        assertThat(payload).contains(admin.email()).doesNotContain(customer.email());
    }

    private Response review(Session admin, String path, String status, String note) {
        return api.patch(admin, path, Map.of("status", status, "note", note));
    }

    private UUID flagId() {
        return jdbc.sql("SELECT f.id FROM transaction_flags f JOIN transactions t ON t.id = f.transaction_id "
                + "WHERE t.initiated_by = :id").param("id", customer.userId()).query(UUID.class).single();
    }

    private List<String> flaggedRules() {
        return jdbc.sql("SELECT f.rule_code FROM transaction_flags f JOIN transactions t ON t.id = f.transaction_id "
                + "WHERE t.initiated_by = :id").param("id", customer.userId()).query(String.class).list();
    }
}
