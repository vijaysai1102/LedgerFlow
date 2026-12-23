package com.ledgerflow.banking.transaction;

import com.ledgerflow.banking.ledger.ReconciliationService;
import com.ledgerflow.banking.support.BankingApi;
import com.ledgerflow.banking.support.BankingApi.Response;
import com.ledgerflow.banking.support.BankingApi.Session;
import com.ledgerflow.banking.support.BankingApi.TestAccount;
import com.ledgerflow.banking.support.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class ConcurrencyIT extends IntegrationTest {

    private static final int THREADS = 16;

    @Autowired
    private ReconciliationService reconciliation;

    private ExecutorService executor;

    @BeforeEach
    void startExecutor() {
        executor = Executors.newFixedThreadPool(THREADS);
    }

    @AfterEach
    void stopExecutorAndReconcile() {
        executor.shutdownNow();
        assertThat(reconciliation.reconcile().balanced()).isTrue();
    }

    @Test
    void parallelWithdrawalsNeverOverdraw() throws Exception {
        Session customer = api.newCustomer();
        TestAccount account = api.openAccount(customer, "100.00");

        List<Response> responses = runTogether(IntStream.range(0, 30)
                .<Callable<Response>>mapToObj(index -> () -> api.withdraw(customer, account, "10.00")).toList());

        assertThat(responses).filteredOn(response -> response.status() == 201).hasSize(10);
        assertThat(responses).filteredOn(response -> response.text("code").equals("INSUFFICIENT_FUNDS")).hasSize(20);
        assertThat(api.balance(customer, account)).isEqualByComparingTo("0.00");
    }

    @Test
    void opposingTransfersNeitherDeadlockNorLoseMoney() throws Exception {
        Session first = api.newCustomer();
        Session second = api.newCustomer();
        TestAccount firstAccount = api.openAccount(first, "1000.00");
        TestAccount secondAccount = api.openAccount(second, "1000.00");

        List<Response> responses = runTogether(IntStream.range(0, 60)
                .<Callable<Response>>mapToObj(index -> index % 2 == 0
                        ? () -> api.transfer(first, firstAccount, secondAccount, "7.00")
                        : () -> api.transfer(second, secondAccount, firstAccount, "3.00")).toList());

        assertThat(responses).allMatch(response -> response.status() == 201);
        assertThat(api.balance(first, firstAccount)).isEqualByComparingTo("880.00");
        assertThat(api.balance(second, secondAccount)).isEqualByComparingTo("1120.00");
    }

    @Test
    void parallelDuplicatesCreateExactlyOneTransaction() throws Exception {
        Session sender = api.newCustomer();
        TestAccount source = api.openAccount(sender, "500.00");
        Session receiver = api.newCustomer();
        TestAccount destination = api.openAccount(receiver, "0");
        String key = BankingApi.newKey();

        List<Response> responses = runTogether(IntStream.range(0, 20)
                .<Callable<Response>>mapToObj(index -> () -> api.transfer(sender, source, destination, "25.00", key))
                .toList());

        assertThat(responses).allMatch(response -> response.status() == 201);
        assertThat(responses.stream().map(response -> response.text("id")).distinct()).hasSize(1);
        assertThat(responses).filteredOn(response -> "false".equals(response.raw().getHeader("Idempotency-Replayed")))
                .hasSize(1);
        assertThat(api.balance(receiver, destination)).isEqualByComparingTo("25.00");
    }

    @Test
    void parallelTransfersCannotBypassTheDailyLimit() throws Exception {
        Session sender = api.newCustomer();
        TestAccount source = api.openAccount(sender, "10000.00");
        api.deposit(sender, source, "10000.00").expect(201);
        api.deposit(sender, source, "10000.00").expect(201);
        api.deposit(sender, source, "10000.00").expect(201);
        TestAccount destination = api.openAccount(api.newCustomer(), "0");

        List<Response> responses = runTogether(IntStream.range(0, 12)
                .<Callable<Response>>mapToObj(index -> () -> api.transfer(sender, source, destination, "5000.00"))
                .toList());

        assertThat(responses).filteredOn(response -> response.status() == 201).hasSize(5);
        assertThat(api.balance(sender, source)).isEqualByComparingTo("15000.00");
    }

    private List<Response> runTogether(List<Callable<Response>> tasks) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Response>> futures = new ArrayList<>();
        for (Callable<Response> task : tasks) {
            futures.add(executor.submit(() -> {
                start.await();
                return task.call();
            }));
        }
        start.countDown();
        List<Response> responses = new ArrayList<>();
        for (Future<Response> future : futures) {
            responses.add(future.get());
        }
        return responses;
    }
}
