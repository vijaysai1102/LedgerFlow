package com.ledgerflow.banking.monitoring;

import com.ledgerflow.banking.ledger.PostingDraft;
import com.ledgerflow.banking.transaction.ActivityStatistics;
import com.ledgerflow.banking.transaction.RejectionCode;
import com.ledgerflow.banking.transaction.Transaction;
import com.ledgerflow.banking.transaction.TransactionCategory;
import com.ledgerflow.banking.transaction.TransactionType;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

class MonitoringRuleTest {

    private static final Instant NOW = Instant.parse("2026-01-15T12:00:00Z");
    private static final MonitoringProperties PROPERTIES = new MonitoringProperties(new BigDecimal("1000"),
            new BigDecimal("500"), 3, Duration.ofMinutes(10), 2, Duration.ofMinutes(15));

    private final ActivityStatistics statistics = Mockito.mock(ActivityStatistics.class);

    @ParameterizedTest
    @CsvSource({"499.99,false", "500.00,true"})
    void largeTransactionThresholdIsInclusive(String amount, boolean flagged) {
        assertThat(new LargeTransactionRule(PROPERTIES).evaluate(completed(TransactionType.TRANSFER, amount)).isPresent())
                .isEqualTo(flagged);
    }

    @ParameterizedTest
    @CsvSource({"1000.00,false", "1000.01,true", "1100.00,true", "1100.01,false"})
    void dailyVolumeFlagsOnlyTheCrossingTransaction(BigDecimal totalIncludingThis, boolean flagged) {
        when(statistics.completedOutgoingAmount(any(), eq(Instant.parse("2026-01-15T00:00:00Z"))))
                .thenReturn(totalIncludingThis);
        assertThat(new DailyVolumeRule(PROPERTIES, statistics).evaluate(completed(TransactionType.TRANSFER, "100.00"))
                .isPresent()).isEqualTo(flagged);
    }

    @Test
    void velocityLooksAtTheConfiguredWindowAndStaysQuietAfterAFlag() {
        VelocityRule rule = new VelocityRule(PROPERTIES, statistics);
        when(statistics.completedTransferCount(any(), eq(NOW.minus(Duration.ofMinutes(10))))).thenReturn(3L);
        assertThat(rule.evaluate(completed(TransactionType.TRANSFER, "1.00"))).isPresent();
        when(statistics.isFlaggedSince(anyString(), any(), any())).thenReturn(true);
        assertThat(rule.evaluate(completed(TransactionType.TRANSFER, "1.00"))).isEmpty();
    }

    @Test
    void rulesIgnoreTransactionsTheyAreNotAbout() {
        when(statistics.completedTransferCount(any(), any())).thenReturn(99L);
        when(statistics.rejectedCount(any(), any())).thenReturn(99L);
        assertThat(new VelocityRule(PROPERTIES, statistics).evaluate(completed(TransactionType.WITHDRAWAL, "1.00"))).isEmpty();
        assertThat(new DailyVolumeRule(PROPERTIES, statistics).evaluate(completed(TransactionType.DEPOSIT, "1.00"))).isEmpty();
        assertThat(new RepeatedRejectionRule(PROPERTIES, statistics)
                .evaluate(completed(TransactionType.TRANSFER, "1.00"))).isEmpty();
        assertThat(new LargeTransactionRule(PROPERTIES).evaluate(rejected())).isEmpty();
        assertThat(new RepeatedRejectionRule(PROPERTIES, statistics).evaluate(rejected())).isPresent();
    }

    private static Transaction completed(TransactionType type, String amount) {
        return Transaction.completed(draft(type, amount), UUID.randomUUID(), UUID.randomUUID());
    }

    private static Transaction rejected() {
        return Transaction.rejected(draft(TransactionType.TRANSFER, "900.00"), UUID.randomUUID(), UUID.randomUUID(),
                RejectionCode.INSUFFICIENT_FUNDS);
    }

    private static PostingDraft draft(TransactionType type, String amount) {
        return new PostingDraft(type, new BigDecimal(amount), UUID.randomUUID(), TransactionCategory.OTHER, null, null,
                "test", NOW);
    }
}
