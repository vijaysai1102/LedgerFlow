package com.ledgerflow.banking.transaction;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class TransactionReceipt {

    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("d MMM yyyy HH:mm:ss 'UTC'", Locale.ENGLISH).withZone(ZoneOffset.UTC);

    private TransactionReceipt() {
    }

    static String render(TransactionView transaction) {
        String receipt = """
                LEDGERFLOW TRANSACTION RECEIPT
                Simulated funds only. Not a real financial document.

                Reference:    %s
                Date:         %s
                Type:         %s
                Status:       %s
                Amount:       %s %s
                From:         %s (%s)
                To:           %s (%s)
                Category:     %s
                Description:  %s
                """.formatted(transaction.reference(), TIMESTAMP.format(transaction.createdAt()), transaction.type(),
                transaction.status(), transaction.amount().toPlainString(), transaction.currency(),
                transaction.source().name(), transaction.source().accountNumber(), transaction.destination().name(),
                transaction.destination().accountNumber(), transaction.category(),
                transaction.description() == null ? "-" : transaction.description());
        return transaction.rejectionReason() == null ? receipt
                : receipt + "Rejected:     " + transaction.rejectionReason() + System.lineSeparator();
    }
}
