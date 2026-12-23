package com.ledgerflow.banking.monitoring;

import com.ledgerflow.banking.transaction.ActivityStatistics;
import com.ledgerflow.banking.transaction.Transaction;
import com.ledgerflow.banking.transaction.TransactionStatus;
import com.ledgerflow.banking.transaction.TransactionType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
class VelocityRule implements MonitoringRule {

    static final String CODE = "TRANSFER_VELOCITY";

    private final MonitoringProperties properties;
    private final ActivityStatistics statistics;

    VelocityRule(MonitoringProperties properties, ActivityStatistics statistics) {
        this.properties = properties;
        this.statistics = statistics;
    }

    @Override
    public Optional<RuleHit> evaluate(Transaction transaction) {
        if (transaction.getStatus() != TransactionStatus.COMPLETED || transaction.getType() != TransactionType.TRANSFER) {
            return Optional.empty();
        }
        Instant windowStart = transaction.getCreatedAt().minus(properties.velocityWindow());
        long transfers = statistics.completedTransferCount(transaction.getSourceAccountId(), windowStart);
        if (transfers < properties.velocityCount()
                || statistics.isFlaggedSince(CODE, transaction.getSourceAccountId(), windowStart)) {
            return Optional.empty();
        }
        return Optional.of(new RuleHit(CODE, FlagSeverity.MEDIUM,
                transfers + " transfers within " + properties.velocityWindow().toMinutes() + " minutes"));
    }
}
