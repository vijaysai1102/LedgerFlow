package com.ledgerflow.banking.monitoring;

import com.ledgerflow.banking.transaction.Transaction;
import com.ledgerflow.banking.transaction.TransactionStatus;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
class LargeTransactionRule implements MonitoringRule {

    static final String CODE = "LARGE_TRANSACTION";

    private final MonitoringProperties properties;

    LargeTransactionRule(MonitoringProperties properties) {
        this.properties = properties;
    }

    @Override
    public Optional<RuleHit> evaluate(Transaction transaction) {
        boolean isLarge = transaction.getStatus() == TransactionStatus.COMPLETED
                && transaction.getAmount().compareTo(properties.largeTransactionThreshold()) >= 0;
        return isLarge
                ? Optional.of(new RuleHit(CODE, FlagSeverity.MEDIUM, "Amount " + transaction.getAmount()
                        + " reached the large-transaction threshold of "
                        + properties.largeTransactionThreshold().toPlainString()))
                : Optional.empty();
    }
}
