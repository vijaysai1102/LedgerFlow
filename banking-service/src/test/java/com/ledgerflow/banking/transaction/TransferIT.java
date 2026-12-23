package com.ledgerflow.banking.transaction;

import com.ledgerflow.banking.outbox.OutboxService;
import com.ledgerflow.banking.support.BankingApi;
import com.ledgerflow.banking.support.BankingApi.Response;
import com.ledgerflow.banking.support.BankingApi.Session;
import com.ledgerflow.banking.support.BankingApi.TestAccount;
import com.ledgerflow.banking.support.IntegrationTest;
import java.math.BigDecimal;
import java.util.List;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

class TransferIT extends IntegrationTest {

    @MockitoSpyBean
    private OutboxService outbox;

    private Session sender;
    private Session receiver;
    private TestAccount source;
    private TestAccount destination;

    @BeforeEach
    void openAccounts() {
        sender = api.newCustomer();
        receiver = api.newCustomer();
        source = api.openAccount(sender, "500.00");
        destination = api.openAccount(receiver, "0");
    }

    @Test
    void transferMovesMoneyAndWritesOneBalancedPairOfEntries() {
        Response transfer = api.transfer(sender, source, destination, "120.50").expect(201);

        assertThat(transfer.text("status")).isEqualTo("COMPLETED");
        assertThat(transfer.text("direction")).isEqualTo("OUTGOING");
        assertThat(transfer.text("amount")).isEqualTo("120.50");
        assertBalances("379.50", "120.50");
        UUID transactionId = UUID.fromString(transfer.text("id"));
        assertThat(sumOfEntries(transactionId, "DEBIT")).isEqualByComparingTo("120.50");
        assertThat(sumOfEntries(transactionId, "CREDIT")).isEqualByComparingTo("120.50");
        assertThat(countEvents(transactionId, "TransferCompleted")).isEqualTo(1);
    }

    @Test
    void insufficientFundsAreRecordedAsARejectionWithoutTouchingTheLedger() {
        Response rejected = api.transfer(sender, source, destination, "500.01").expectCode(422, "INSUFFICIENT_FUNDS");

        UUID transactionId = UUID.fromString(rejected.text("transactionId"));
        assertBalances("500.00", "0.00");
        assertThat(countEntries(transactionId)).isZero();
        assertThat(countEvents(transactionId, "TransferRejected")).isEqualTo(1);
        assertThat(api.get(sender, "/api/v1/transactions/" + transactionId).expect(200).text("status"))
                .isEqualTo("REJECTED");
        api.get(receiver, "/api/v1/transactions/" + transactionId).expect(404);
    }

    @Test
    void theWholeBalanceCanBeSpentButNotOneCentMore() {
        api.withdraw(sender, source, "500.00").expect(201);
        api.withdraw(sender, source, "0.01").expectCode(422, "INSUFFICIENT_FUNDS");
        assertBalances("0.00", "0.00");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-5.00", "1.001", "0.009", "\"abc\""})
    void invalidAmountsAreRefused(String amount) {
        String body = """
                {"sourceAccountId":"%s","destinationAccountNumber":"%s","amount":%s}
                """.formatted(source.id(), destination.number(), amount);
        assertThat(api.money(sender, "/api/v1/transfers", BankingApi.newKey(), body).status()).isEqualTo(400);
        assertBalances("500.00", "0.00");
    }

    @Test
    void selfTransfersAndUnknownDestinationsAreRefused() {
        api.transfer(sender, source, source, "1.00").expectCode(422, "SELF_TRANSFER");
        api.transfer(sender, source, new TestAccount(UUID.randomUUID(), "9999999999"), "1.00")
                .expectCode(404, "NOT_FOUND");
        api.transfer(sender, source, new TestAccount(UUID.randomUUID(), "LF-CLEARING-USD"), "1.00")
                .expectCode(404, "NOT_FOUND");
    }

    @Test
    void singleAndDailyLimitsAreEnforced() {
        for (int index = 0; index < 3; index++) {
            api.deposit(sender, source, "10000.00").expect(201);
        }
        api.transfer(sender, source, destination, "10000.01").expectCode(422, "TRANSACTION_LIMIT_EXCEEDED");
        api.transfer(sender, source, destination, "10000.00").expect(201);
        api.transfer(sender, source, destination, "10000.00").expect(201);
        api.transfer(sender, source, destination, "5000.01").expectCode(422, "DAILY_LIMIT_EXCEEDED");
        api.transfer(sender, source, destination, "5000.00").expect(201);
        assertBalances("5500.00", "25000.00");
    }

    @Test
    void repeatedRequestReturnsTheFirstResultWithoutMovingMoneyAgain() {
        String key = BankingApi.newKey();
        Response first = api.transfer(sender, source, destination, "50.00", key).expect(201);
        Response second = api.transfer(sender, source, destination, "50.00", key).expect(201);

        assertThat(second.text("id")).isEqualTo(first.text("id"));
        assertThat(first.raw().getHeader("Idempotency-Replayed")).isEqualTo("false");
        assertThat(second.raw().getHeader("Idempotency-Replayed")).isEqualTo("true");
        assertBalances("450.00", "50.00");
    }

    @Test
    void equivalentAmountsCountAsTheSameRequest() {
        String key = BankingApi.newKey();
        api.transfer(sender, source, destination, "50", key).expect(201);
        api.transfer(sender, source, destination, "50.00", key).expect(201);
        assertBalances("450.00", "50.00");
    }

    @Test
    void aRejectionIsReplayedEvenAfterFundsArrive() {
        String key = BankingApi.newKey();
        Response first = api.transfer(sender, source, destination, "900.00", key).expectCode(422, "INSUFFICIENT_FUNDS");
        api.deposit(sender, source, "1000.00").expect(201);
        Response second = api.transfer(sender, source, destination, "900.00", key).expectCode(422, "INSUFFICIENT_FUNDS");
        assertThat(second.text("transactionId")).isEqualTo(first.text("transactionId"));
        assertBalances("1500.00", "0.00");
    }

    @Test
    void aKeyCannotBeReusedForADifferentRequest() {
        String key = BankingApi.newKey();
        api.transfer(sender, source, destination, "50.00", key).expect(201);
        api.transfer(sender, source, destination, "51.00", key).expectCode(409, "IDEMPOTENCY_KEY_REUSED");
        assertBalances("450.00", "50.00");
    }

    @Test
    void keysAreScopedToTheUserAndRequired() {
        String key = BankingApi.newKey();
        api.transfer(sender, source, destination, "50.00", key).expect(201);
        api.transfer(receiver, destination, source, "10.00", key).expect(201);
        api.transfer(sender, source, destination, "1.00", null).expectCode(400, "INVALID_IDEMPOTENCY_KEY");
        assertBalances("460.00", "40.00");
    }

    @Test
    void aFailureAfterPostingRollsEverythingBackAndTheKeyStaysUsable() {
        String key = BankingApi.newKey();
        // Stub behind the proxy: append() refuses calls made outside a transaction, even while stubbing.
        OutboxService target = AopTestUtils.getUltimateTargetObject(outbox);
        doThrow(new IllegalStateException("simulated crash")).when(target).append(any());
        api.transfer(sender, source, destination, "50.00", key).expectCode(500, "INTERNAL_ERROR");
        assertBalances("500.00", "0.00");
        assertThat(jdbc.sql("SELECT count(*) FROM idempotency_records WHERE idempotency_key = :key").param("key", key)
                .query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM transactions WHERE destination_account_id = :id")
                .param("id", destination.id()).query(Long.class).single()).isZero();

        Mockito.reset(target);
        api.transfer(sender, source, destination, "50.00", key).expect(201);
        assertBalances("450.00", "50.00");
    }

    @Test
    void searchFiltersAndPaginates() {
        for (String amount : new String[] {"10.00", "20.00", "30.00"}) {
            api.transfer(sender, source, destination, amount).expect(201);
        }
        api.transfer(sender, source, destination, "900.00").expect(422);

        assertThat(search("size=2").body().path("items")).hasSize(2);
        assertThat(search("size=2").body().path("totalItems").asInt()).isEqualTo(5);
        assertThat(search("size=2&page=2").body().path("items")).hasSize(1);
        assertThat(search("type=DEPOSIT").body().path("items")).hasSize(1);
        assertThat(search("status=REJECTED").body().path("items")).hasSize(1);
        assertThat(search("minAmount=20&maxAmount=30").body().path("items")).hasSize(2);
        assertThat(search("search=test%20TRANSFER").body().path("items")).hasSize(4);
        assertThat(search("search=%25").body().path("items")).isEmpty();
        assertThat(search("accountId=" + source.id()).body().path("totalItems").asInt()).isEqualTo(5);
        assertThat(search("accountId=" + destination.id()).body().path("totalItems").asInt()).isEqualTo(4);
        assertThat(search("from=2000-01-01T00:00:00Z&to=2000-01-02T00:00:00Z").body().path("items")).isEmpty();
        api.get(sender, "/api/v1/transactions?size=1000").expectCode(400, "VALIDATION_FAILED");

        Response received = api.get(receiver, "/api/v1/transactions").expect(200);
        assertThat(received.body().path("totalItems").asInt()).isEqualTo(3);
        JsonAssertions.assertCounterpartyIsMasked(received.body().path("items").get(0).path("source"), source.number());
    }

    @Test
    void historyMergesBothSidesNewestFirstWithoutDuplicatesOrGaps() {
        TestAccount savings = api.openAccount(sender, "0.00");
        TestAccount receiverAccount = destination;
        api.transfer(sender, source, savings, "11.00").expect(201);
        api.transfer(sender, source, receiverAccount, "12.00").expect(201);
        api.transfer(receiver, receiverAccount, savings, "3.00").expect(201);
        api.transfer(sender, savings, source, "900.00").expect(422);
        api.transfer(receiver, receiverAccount, savings, "900.00").expect(422);

        List<String> paged = new ArrayList<>();
        for (int page = 0; page < 5; page++) {
            search("size=1&page=" + page).body().path("items").forEach(item -> paged.add(item.path("amount").asText()));
        }

        // The last rejection belongs to the other customer, so it is not shown here.
        assertThat(paged).containsExactly("900.00", "3.00", "12.00", "11.00", "500.00");
        assertThat(search("size=50").body().path("totalItems").asInt()).isEqualTo(5);
    }

    @Test
    void receiptIsAvailableToBothPartiesOnly() throws Exception {
        String id = api.transfer(sender, source, destination, "12.34").expect(201).text("id");
        String path = "/api/v1/transactions/" + id + "/receipt";
        assertThat(api.get(sender, path).expect(200).raw().getContentAsString()).contains("12.34 USD", "Test transfer");
        api.get(receiver, path).expect(200);
        api.get(api.newCustomer(), path).expect(404);
    }

    @Test
    void movingMoneyBetweenOwnAccountsIsInternal() {
        TestAccount savings = api.openAccount(sender, "0");
        assertThat(api.transfer(sender, source, savings, "5.00").expect(201).text("direction")).isEqualTo("INTERNAL");
    }

    @Test
    void analyticsCountOnlyMoneyThatLeftTheCustomer() {
        TestAccount savings = api.openAccount(sender, "0");
        api.transfer(sender, source, savings, "100.00").expect(201);
        Map<String, Object> rent = new HashMap<>(Map.of("sourceAccountId", source.id(),
                "destinationAccountNumber", destination.number(), "amount", "70.00", "category", "RENT"));
        api.money(sender, "/api/v1/transfers", BankingApi.newKey(), rent).expect(201);
        api.withdraw(sender, source, "30.00").expect(201);

        Response report = api.get(sender, "/api/v1/analytics/spending?months=3").expect(200);
        assertThat(report.body().path("monthlyFlows")).hasSize(3);
        assertThat(report.body().path("monthlyFlows").get(2).path("incoming").asText()).isEqualTo("500.00");
        assertThat(report.body().path("monthlyFlows").get(2).path("outgoing").asText()).isEqualTo("100.00");
        assertThat(report.body().path("categories").get(0).path("category").asText()).isEqualTo("RENT");
        assertThat(report.body().path("categories")).hasSize(2);
    }

    private Response search(String query) {
        return api.get(sender, "/api/v1/transactions?" + query).expect(200);
    }

    private void assertBalances(String expectedSource, String expectedDestination) {
        assertThat(api.balance(sender, source)).isEqualByComparingTo(expectedSource);
        assertThat(api.balance(receiver, destination)).isEqualByComparingTo(expectedDestination);
    }

    private BigDecimal sumOfEntries(UUID transactionId, String direction) {
        return jdbc.sql("SELECT sum(amount) FROM ledger_entries WHERE transaction_id = :id AND direction = :direction")
                .param("id", transactionId).param("direction", direction).query(BigDecimal.class).single();
    }

    private long countEntries(UUID transactionId) {
        return jdbc.sql("SELECT count(*) FROM ledger_entries WHERE transaction_id = :id").param("id", transactionId)
                .query(Long.class).single();
    }

    private long countEvents(UUID transactionId, String eventType) {
        return jdbc.sql("SELECT count(*) FROM outbox_events WHERE aggregate_id = :id AND event_type = :type")
                .param("id", transactionId).param("type", eventType).query(Long.class).single();
    }
}
