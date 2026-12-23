package com.ledgerflow.banking.monitoring;

import com.ledgerflow.banking.identity.RoleName;
import com.ledgerflow.banking.identity.UserRepository;
import com.ledgerflow.banking.outbox.DomainEvent;
import com.ledgerflow.banking.outbox.EventType;
import com.ledgerflow.banking.outbox.OutboxService;
import com.ledgerflow.banking.outbox.Recipient;
import com.ledgerflow.banking.transaction.Transaction;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Flags synthetic transactions for review. It never blocks them, and it is not a compliance system. */
@Service
public class MonitoringService {

    private final List<MonitoringRule> rules;
    private final TransactionFlagRepository flags;
    private final UserRepository users;
    private final OutboxService outbox;

    MonitoringService(List<MonitoringRule> rules, TransactionFlagRepository flags, UserRepository users,
            OutboxService outbox) {
        this.rules = rules;
        this.flags = flags;
        this.users = users;
        this.outbox = outbox;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void evaluate(Transaction transaction) {
        rules.stream().map(rule -> rule.evaluate(transaction)).flatMap(Optional::stream)
                .forEach(hit -> flag(transaction, hit));
    }

    private void flag(Transaction transaction, RuleHit hit) {
        flags.saveAndFlush(new TransactionFlag(transaction.getId(), hit, transaction.getCreatedAt()));
        List<Recipient> reviewers = users.findEnabledByRole(RoleName.ADMIN).stream()
                .map(admin -> new Recipient(admin.getId(), admin.getEmail(), Recipient.Role.REVIEWER)).toList();
        outbox.append(new DomainEvent(EventType.TRANSACTION_FLAGGED, "TRANSACTION", transaction.getId(), reviewers,
                Map.of("reference", transaction.getReference(), "rule", hit.ruleCode(),
                        "severity", hit.severity().name(), "reason", hit.reason())));
    }
}
