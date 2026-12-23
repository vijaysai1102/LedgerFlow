package com.ledgerflow.banking.account;

import com.ledgerflow.banking.support.BankingApi.Response;
import com.ledgerflow.banking.support.BankingApi.Session;
import com.ledgerflow.banking.support.BankingApi.TestAccount;
import com.ledgerflow.banking.support.IntegrationTest;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AccountIT extends IntegrationTest {

    @Test
    void customerOpensAndListsAccountsWithUniqueNumbers() {
        Session customer = api.newCustomer();
        TestAccount checking = api.openAccount(customer, "0");
        Response savings = api.post(customer, "/api/v1/accounts", Map.of("type", "SAVINGS", "nickname", "Trip"))
                .expect(201);
        assertThat(savings.text("accountNumber")).isNotEqualTo(checking.number());
        assertThat(savings.text("currentBalance")).isEqualTo("0.00");
        assertThat(api.get(customer, "/api/v1/accounts").expect(200).body()).hasSize(2);
        assertThat(jdbc.sql("SELECT count(*) FROM outbox_events WHERE aggregate_id = :id AND event_type = 'AccountCreated'")
                .param("id", checking.id()).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void clearingAccountsCannotBeOpened() {
        api.post(api.newCustomer(), "/api/v1/accounts", Map.of("type", "CLEARING", "nickname", "Vault"))
                .expectCode(400, "INVALID_ACCOUNT_TYPE");
    }

    @Test
    void anotherCustomersAccountLooksMissingOnEveryEndpoint() {
        Session owner = api.newCustomer();
        TestAccount account = api.openAccount(owner, "50.00");
        Session stranger = api.newCustomer();
        String path = "/api/v1/accounts/" + account.id();
        api.get(stranger, path).expectCode(404, "NOT_FOUND");
        api.get(stranger, path + "/balance").expectCode(404, "NOT_FOUND");
        api.get(stranger, path + "/activity").expectCode(404, "NOT_FOUND");
        api.post(stranger, path + "/close", null).expectCode(404, "NOT_FOUND");
        api.withdraw(stranger, account, "10.00").expectCode(404, "NOT_FOUND");
        api.deposit(stranger, account, "10.00").expectCode(404, "NOT_FOUND");
        api.transfer(stranger, account, api.openAccount(stranger, "0"), "10.00").expectCode(404, "NOT_FOUND");
        assertThat(api.balance(owner, account)).isEqualByComparingTo("50.00");
    }

    @Test
    void activityShowsTheRunningBalance() {
        Session customer = api.newCustomer();
        TestAccount account = api.openAccount(customer, "100.00");
        api.withdraw(customer, account, "30.00").expect(201);
        Response activity = api.get(customer, "/api/v1/accounts/" + account.id() + "/activity").expect(200);
        assertThat(activity.body().path("items")).hasSize(2);
        assertThat(activity.body().path("items").get(0).path("direction").asText()).isEqualTo("DEBIT");
        assertThat(activity.body().path("items").get(0).path("balanceAfter").asText()).isEqualTo("70.00");
        assertThat(activity.body().path("items").get(1).path("balanceAfter").asText()).isEqualTo("100.00");
    }

    @Test
    void onlyAnEmptyAccountCanBeClosedAndItThenRefusesMoney() {
        Session customer = api.newCustomer();
        TestAccount account = api.openAccount(customer, "20.00");
        api.post(customer, "/api/v1/accounts/" + account.id() + "/close", null).expectCode(422, "ACCOUNT_NOT_EMPTY");
        api.withdraw(customer, account, "20.00").expect(201);
        api.post(customer, "/api/v1/accounts/" + account.id() + "/close", null).expect(200);
        api.deposit(customer, account, "1.00").expectCode(422, "DESTINATION_ACCOUNT_NOT_ACTIVE");
        api.get(customer, "/api/v1/accounts/recipients/" + account.number()).expect(404);
    }

    @Test
    void recipientLookupAbbreviatesTheName() {
        TestAccount account = api.openAccount(api.newCustomer(), "0");
        Session sender = api.newCustomer();
        assertThat(api.get(sender, "/api/v1/accounts/recipients/" + account.number()).expect(200).text("displayName"))
                .isEqualTo("Test C.");
        api.get(sender, "/api/v1/accounts/recipients/LF-CLEARING-USD").expect(404);
    }

    @Test
    void unknownAndMalformedIdsAreHandled() {
        Session customer = api.newCustomer();
        api.get(customer, "/api/v1/accounts/" + UUID.randomUUID()).expectCode(404, "NOT_FOUND");
        api.get(customer, "/api/v1/accounts/not-a-uuid").expectCode(400, "BAD_REQUEST");
    }
}
