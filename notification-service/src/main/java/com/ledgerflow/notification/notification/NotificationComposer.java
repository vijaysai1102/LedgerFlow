package com.ledgerflow.notification.notification;

import com.ledgerflow.notification.event.BankingEvent;
import com.ledgerflow.notification.event.BankingEvent.Recipient;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Turns an event into text for one recipient. Returns empty for event types nobody needs to hear about. */
@Component
class NotificationComposer {

    private static final String SENDER = "SENDER";

    Optional<NotificationText> compose(BankingEvent event, Recipient recipient) {
        return Optional.ofNullable(switch (event.eventType()) {
            case "AccountCreated" -> new NotificationText("Account opened",
                    "Your new " + event.attribute("accountType").toLowerCase(Locale.ROOT) + " account "
                            + event.attribute("accountNumber") + " is ready to use.");
            case "AccountFrozen" -> new NotificationText("Account frozen",
                    "Account " + event.attribute("accountNumber")
                            + " was frozen by an administrator. Money cannot move in or out.");
            case "AccountUnfrozen" -> new NotificationText("Account active again",
                    "Account " + event.attribute("accountNumber") + " can be used again.");
            case "TransferCompleted" -> completed(event, SENDER.equals(recipient.role()));
            case "TransferRejected" -> new NotificationText("Transaction rejected",
                    amount(event) + " was not moved. " + event.attribute("rejectionReason")
                            + ". Reference " + event.attribute("reference") + ".");
            case "TransactionReversed" -> new NotificationText("Transaction reversed",
                    amount(event) + " was moved from " + event.attribute("sourceAccount") + " back to "
                            + event.attribute("destinationAccount") + ". Reference "
                            + event.attribute("reference") + ".");
            case "TransactionFlagged" -> new NotificationText("Transaction flagged for review",
                    event.attribute("reference") + " matched rule " + event.attribute("rule") + ": "
                            + event.attribute("reason") + ".");
            default -> null;
        });
    }

    private static NotificationText completed(BankingEvent event, boolean isSender) {
        String reference = " Reference " + event.attribute("reference") + ".";
        return switch (event.attribute("transactionType")) {
            case "DEPOSIT" -> new NotificationText("Deposit received",
                    amount(event) + " was added to " + event.attribute("destinationAccount") + "." + reference);
            case "WITHDRAWAL" -> new NotificationText("Withdrawal completed",
                    amount(event) + " was withdrawn from " + event.attribute("sourceAccount") + "." + reference);
            default -> isSender
                    ? new NotificationText("Transfer sent", amount(event) + " was sent from "
                            + event.attribute("sourceAccount") + " to " + event.attribute("destinationAccount") + "."
                            + reference)
                    : new NotificationText("Money received", amount(event) + " arrived in "
                            + event.attribute("destinationAccount") + "." + reference);
        };
    }

    private static String amount(BankingEvent event) {
        return "$" + event.attribute("amount");
    }
}
