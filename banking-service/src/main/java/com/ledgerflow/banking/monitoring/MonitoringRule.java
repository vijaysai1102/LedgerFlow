package com.ledgerflow.banking.monitoring;

import com.ledgerflow.banking.transaction.Transaction;
import java.util.Optional;

/** One monitoring heuristic. Add a rule by adding a Spring bean; nothing else needs to change. */
interface MonitoringRule {

    /** Runs after the transaction was written, inside the same database transaction. */
    Optional<RuleHit> evaluate(Transaction transaction);
}
