package com.ledgerflow.banking.transaction;

import com.ledgerflow.banking.account.Account;
import com.ledgerflow.banking.account.AccountOwnership;
import com.ledgerflow.banking.identity.User;
import com.ledgerflow.banking.identity.UserRepository;
import com.ledgerflow.banking.outbox.DomainEvent;
import com.ledgerflow.banking.outbox.EventType;
import com.ledgerflow.banking.outbox.OutboxService;
import com.ledgerflow.banking.outbox.Recipient;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class TransactionEvents {

    private static final String AGGREGATE_TYPE = "TRANSACTION";

    private final OutboxService outbox;
    private final UserRepository users;

    TransactionEvents(OutboxService outbox, UserRepository users) {
        this.outbox = outbox;
        this.users = users;
    }

    void publishOutcome(Transaction transaction, Account source, Account destination) {
        boolean rejected = transaction.getStatus() == TransactionStatus.REJECTED;
        EventType eventType = rejected ? EventType.TRANSFER_REJECTED
                : transaction.getType() == TransactionType.REVERSAL ? EventType.TRANSACTION_REVERSED
                : EventType.TRANSFER_COMPLETED;

        Map<UUID, Recipient.Role> roles = new LinkedHashMap<>();
        if (source.getOwnership() == AccountOwnership.CUSTOMER) {
            roles.put(source.getOwnerId(), Recipient.Role.SENDER);
        }
        // A recipient must not learn that somebody tried and failed to pay them. For a rejected deposit,
        // however, the destination owner is the person who asked.
        boolean informDestination = !rejected || source.getOwnership() == AccountOwnership.SYSTEM;
        if (destination.getOwnership() == AccountOwnership.CUSTOMER && informDestination) {
            roles.putIfAbsent(destination.getOwnerId(), Recipient.Role.RECEIVER);
        }
        List<Recipient> recipients = users.findAllById(roles.keySet()).stream()
                .map(user -> toRecipient(user, roles.get(user.getId())))
                .toList();

        Map<String, String> attributes = new HashMap<>();
        attributes.put("reference", transaction.getReference());
        attributes.put("transactionType", transaction.getType().name());
        attributes.put("amount", transaction.getAmount().toPlainString());
        attributes.put("currency", transaction.getCurrency());
        attributes.put("sourceAccount", source.maskedNumber());
        attributes.put("destinationAccount", destination.maskedNumber());
        if (rejected) {
            attributes.put("rejectionReason", transaction.getRejectionCode().message());
        }
        outbox.append(new DomainEvent(eventType, AGGREGATE_TYPE, transaction.getId(), recipients, attributes));
    }

    private static Recipient toRecipient(User user, Recipient.Role role) {
        return new Recipient(user.getId(), user.getEmail(), role);
    }
}
