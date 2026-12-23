package com.ledgerflow.notification.notification;

import com.ledgerflow.notification.event.BankingEvent;
import com.ledgerflow.notification.event.BankingEvent.Recipient;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationComposerTest {

    private static final Map<String, String> ATTRIBUTES = Map.of("accountType", "SAVINGS", "accountNumber", "••••1234",
            "amount", "10.00", "reference", "LF-1", "rejectionReason", "The available balance is too low",
            "sourceAccount", "••••1111", "destinationAccount", "••••2222", "rule", "DAILY_VOLUME", "reason", "Too much");

    private final NotificationComposer composer = new NotificationComposer();

    @ParameterizedTest
    @CsvSource({
            "AccountCreated,      Account opened,                 savings account ••••1234",
            "AccountFrozen,       Account frozen,                 ••••1234 was frozen",
            "AccountUnfrozen,     Account active again,           can be used again",
            "TransferRejected,    Transaction rejected,           The available balance is too low",
            "TransactionReversed, Transaction reversed,           ••••1111 back to ••••2222",
            "TransactionFlagged,  Transaction flagged for review, DAILY_VOLUME: Too much"})
    void everyEventTypeHasItsOwnText(String eventType, String title, String bodyPart) {
        assertThat(composer.compose(event(eventType, ATTRIBUTES), recipient("OWNER"))).hasValueSatisfying(text -> {
            assertThat(text.title()).isEqualTo(title);
            assertThat(text.body()).contains(bodyPart);
        });
    }

    @ParameterizedTest
    @CsvSource({
            "DEPOSIT,    RECEIVER, Deposit received",
            "WITHDRAWAL, SENDER,   Withdrawal completed",
            "TRANSFER,   SENDER,   Transfer sent",
            "TRANSFER,   RECEIVER, Money received"})
    void completedTransactionsDependOnTypeAndRole(String type, String role, String title) {
        BankingEvent event = event("TransferCompleted", Map.of("transactionType", type, "amount", "10.00"));
        assertThat(composer.compose(event, recipient(role))).map(NotificationText::title).hasValue(title);
    }

    @Test
    void unknownEventTypesAreIgnored() {
        assertThat(composer.compose(event("SomethingNew", Map.of()), recipient("OWNER"))).isEmpty();
    }

    private static BankingEvent event(String type, Map<String, String> attributes) {
        return new BankingEvent(UUID.randomUUID(), type, Instant.now(), "correlation", List.of(), attributes);
    }

    private static Recipient recipient(String role) {
        return new Recipient(UUID.randomUUID(), "person@example.test", role);
    }
}
