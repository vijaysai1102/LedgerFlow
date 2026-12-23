package com.ledgerflow.banking.monitoring;

import com.ledgerflow.banking.transaction.ActivityStatistics;
import com.ledgerflow.banking.transaction.Transaction;
import com.ledgerflow.banking.transaction.TransactionStatus;
import com.ledgerflow.banking.transaction.TransactionType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
class RepeatedRejectionRule implements MonitoringRule {

    static final String CODE = "REPEATED_REJECTIONS";

    private final MonitoringProperties properties;
    private final ActivityStatistics statistics;

    RepeatedRejectionRule(MonitoringProperties properties, ActivityStatistics statistics) {
        this.properties = properties;
        this.statistics = statistics;
    }

    @Override
    public Optional<RuleHit> evaluate(Transaction transaction) {
        // Deposits all share the clearing account as their source, so counting them would mix customers.
        if (transaction.getStatus() != TransactionStatus.REJECTED || transaction.getType() == TransactionType.DEPOSIT) {
            return Optional.empty();
        }
        Instant windowStart = transaction.getCreatedAt().minus(properties.rejectedAttemptWindow());
        long rejections = statistics.rejectedCount(transaction.getSourceAccountId(), windowStart);
        if (rejections < properties.rejectedAttemptCount()
                || statistics.isFlaggedSince(CODE, transaction.getSourceAccountId(), windowStart)) {
            return Optional.empty();
        }
        return Optional.of(new RuleHit(CODE, FlagSeverity.LOW, rejections + " rejected attempts within "
                + properties.rejectedAttemptWindow().toMinutes() + " minutes"));
    }
}
