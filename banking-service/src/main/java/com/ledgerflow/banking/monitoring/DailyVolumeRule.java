package com.ledgerflow.banking.monitoring;

import com.ledgerflow.banking.transaction.ActivityStatistics;
import com.ledgerflow.banking.transaction.Transaction;
import com.ledgerflow.banking.transaction.TransactionStatus;
import com.ledgerflow.banking.transaction.TransactionType;
import java.math.BigDecimal;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
class DailyVolumeRule implements MonitoringRule {

    static final String CODE = "DAILY_VOLUME";

    private final MonitoringProperties properties;
    private final ActivityStatistics statistics;

    DailyVolumeRule(MonitoringProperties properties, ActivityStatistics statistics) {
        this.properties = properties;
        this.statistics = statistics;
    }

    @Override
    public Optional<RuleHit> evaluate(Transaction transaction) {
        if (transaction.getStatus() != TransactionStatus.COMPLETED || transaction.getType() == TransactionType.DEPOSIT) {
            return Optional.empty();
        }
        BigDecimal total = statistics.completedOutgoingAmount(transaction.getSourceAccountId(),
                transaction.getCreatedAt().truncatedTo(ChronoUnit.DAYS));
        BigDecimal totalBefore = total.subtract(transaction.getAmount());
        BigDecimal threshold = properties.dailyVolumeThreshold();
        // Only the crossing transaction is flagged, so one busy day creates one review item.
        boolean crossedNow = totalBefore.compareTo(threshold) <= 0 && total.compareTo(threshold) > 0;
        return crossedNow
                ? Optional.of(new RuleHit(CODE, FlagSeverity.HIGH,
                        "Outgoing volume today reached " + total + ", above the threshold of " + threshold))
                : Optional.empty();
    }
}
