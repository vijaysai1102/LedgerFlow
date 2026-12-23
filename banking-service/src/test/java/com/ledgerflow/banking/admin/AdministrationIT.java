package com.ledgerflow.banking.admin;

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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AdministrationIT extends IntegrationTest {

    private Session admin;
    private Session customer;
    private TestAccount account;

    @BeforeEach
    void createPeople() {
        admin = api.newStaff(RoleName.ADMIN);
        customer = api.newCustomer();
        account = api.openAccount(customer, "200.00");
    }

    @ParameterizedTest
    @CsvSource({
            "/api/v1/accounts,                 200, 403, 403",
            "/api/v1/transactions,             200, 403, 403",
            "/api/v1/analytics/spending,       200, 403, 403",
            "/api/v1/users/me,                 200, 200, 200",
            "/api/v1/admin/users,              403, 200, 403",
            "/api/v1/admin/accounts,           403, 200, 403",
            "/api/v1/admin/transactions,       403, 200, 403",
            "/api/v1/admin/flags,              403, 200, 403",
            "/api/v1/admin/statistics,         403, 200, 403",
            "/api/v1/audit/logs,               403, 200, 200",
            "/api/v1/audit/reconciliation,     403, 200, 200",
            "/api/v1/unknown,                  403, 403, 403"})
    void roleMatrix(String path, int customerStatus, int adminStatus, int auditorStatus) {
        Session auditor = api.newStaff(RoleName.AUDITOR);
        api.get(customer, path).expect(customerStatus);
        api.get(admin, path).expect(adminStatus);
        api.get(auditor, path).expect(auditorStatus);
        api.get(null, path).expect(401);
    }

    @Test
    void customersAndAuditorsCannotPerformAdministrativeWrites() {
        Session auditor = api.newStaff(RoleName.AUDITOR);
        for (Session session : List.of(customer, auditor)) {
            freeze(session, "FROZEN").expect(403);
            api.patch(session, "/api/v1/admin/users/" + customer.userId(),
                    Map.of("enabled", true, "roles", List.of("ADMIN"))).expect(403);
            api.post(session, "/api/v1/admin/transactions/" + UUID.randomUUID() + "/reversal",
                    Map.of("reason", "x")).expect(403);
        }
    }

    @Test
    void frozenAccountCanNeitherSendNorReceiveUntilUnfrozen() {
        Session other = api.newCustomer();
        TestAccount otherAccount = api.openAccount(other, "50.00");
        freeze(admin, "FROZEN").expect(200);

        api.transfer(customer, account, otherAccount, "1.00").expectCode(422, "SOURCE_ACCOUNT_NOT_ACTIVE");
        api.withdraw(customer, account, "1.00").expectCode(422, "SOURCE_ACCOUNT_NOT_ACTIVE");
        api.transfer(other, otherAccount, account, "1.00").expectCode(422, "DESTINATION_ACCOUNT_NOT_ACTIVE");
        Response balance = api.get(customer, "/api/v1/accounts/" + account.id() + "/balance").expect(200);
        assertThat(balance.text("currentBalance")).isEqualTo("200.00");
        assertThat(balance.text("availableBalance")).isEqualTo("0.00");
        freeze(admin, "FROZEN").expectCode(409, "STATUS_UNCHANGED");

        freeze(admin, "ACTIVE").expect(200);
        api.transfer(customer, account, otherAccount, "1.00").expect(201);
        assertThat(jdbc.sql("SELECT event_type FROM outbox_events WHERE aggregate_id = :id ORDER BY sequence")
                .param("id", account.id()).query(String.class).list())
                .containsExactly("AccountCreated", "AccountFrozen", "AccountUnfrozen");
        Response audit = api.get(admin, "/api/v1/audit/logs?action=ACCOUNT_STATUS_CHANGED&actorEmail=" + admin.email())
                .expect(200);
        assertThat(audit.body().path("totalItems").asInt()).isEqualTo(2);
    }

    @Test
    void administratorsCannotCloseAccountsOrTouchTheClearingAccount() {
        freeze(admin, "CLOSED").expectCode(422, "INVALID_ACCOUNT_STATUS");
        api.patch(admin, "/api/v1/admin/accounts/00000000-0000-0000-0000-000000000001/status",
                Map.of("status", "FROZEN", "reason", "x")).expect(404);
    }

    @Test
    void disablingAUserTakesEffectOnTheNextRequest() {
        api.get(customer, "/api/v1/accounts").expect(200);
        api.patch(admin, "/api/v1/admin/users/" + customer.userId(),
                Map.of("enabled", false, "roles", List.of("CUSTOMER"))).expect(200);
        api.get(customer, "/api/v1/accounts").expect(401);
        api.post(null, "/api/v1/auth/login", Map.of("email", customer.email(),
                "password", com.ledgerflow.banking.support.BankingApi.PASSWORD)).expect(401);
    }

    @Test
    void roleChangesTakeEffectOnTheNextRequestButNotOnOneself() {
        api.patch(admin, "/api/v1/admin/users/" + customer.userId(),
                Map.of("enabled", true, "roles", List.of("AUDITOR"))).expect(200);
        api.get(customer, "/api/v1/audit/logs").expect(200);
        api.get(customer, "/api/v1/accounts").expect(403);
        api.patch(admin, "/api/v1/admin/users/" + admin.userId(),
                Map.of("enabled", true, "roles", List.of("AUDITOR"))).expectCode(422, "CANNOT_CHANGE_OWN_ACCESS");
    }

    @Test
    void reversalPostsAMirrorImageExactlyOnce() {
        Session other = api.newCustomer();
        TestAccount otherAccount = api.openAccount(other, "0");
        String transferId = api.transfer(customer, account, otherAccount, "80.00").expect(201).text("id");

        Response reversal = reverse(transferId).expect(201);
        assertThat(reversal.text("type")).isEqualTo("REVERSAL");
        assertThat(reversal.text("reversalOf")).isEqualTo(transferId);
        assertThat(api.balance(customer, account)).isEqualByComparingTo("200.00");
        assertThat(api.balance(other, otherAccount)).isEqualByComparingTo("0.00");
        assertThat(api.get(customer, "/api/v1/transactions/" + transferId).text("status")).isEqualTo("REVERSED");

        reverse(transferId).expectCode(409, "TRANSACTION_NOT_REVERSIBLE");
        reverse(reversal.text("id")).expectCode(422, "REVERSAL_NOT_REVERSIBLE");
    }

    @Test
    void reversalIsRefusedWhenTheMoneyIsGone() {
        Session other = api.newCustomer();
        TestAccount otherAccount = api.openAccount(other, "0");
        String transferId = api.transfer(customer, account, otherAccount, "80.00").expect(201).text("id");
        api.withdraw(other, otherAccount, "80.00").expect(201);
        reverse(transferId).expectCode(422, "INSUFFICIENT_FUNDS");
        assertThat(api.get(customer, "/api/v1/transactions/" + transferId).text("status")).isEqualTo("COMPLETED");
    }

    @Test
    void searchesAndStatisticsReflectRealRecords() {
        assertThat(api.get(admin, "/api/v1/admin/users?search=" + customer.email()).body().path("totalItems").asInt())
                .isEqualTo(1);
        assertThat(api.get(admin, "/api/v1/admin/accounts?status=ACTIVE&search=" + account.number()).body()
                .path("items").get(0).path("ownerEmail").asText()).isEqualTo(customer.email());
        Response transactions = api.get(admin, "/api/v1/admin/transactions?accountId=" + account.id()).expect(200);
        assertThat(transactions.body().path("items").get(0).path("destination").path("accountNumber").asText())
                .isEqualTo(account.number());
        Response statistics = api.get(admin, "/api/v1/admin/statistics").expect(200);
        assertThat(statistics.body().path("dailyVolumes")).hasSize(14);
        assertThat(statistics.body().path("dailyVolumes").get(13).path("completed").asInt()).isPositive();
    }

    private Response freeze(Session session, String status) {
        return api.patch(session, "/api/v1/admin/accounts/" + account.id() + "/status",
                Map.of("status", status, "reason", "Test"));
    }

    private Response reverse(String transactionId) {
        return api.post(admin, "/api/v1/admin/transactions/" + transactionId + "/reversal",
                Map.of("reason", "Sent by mistake"));
    }
}
