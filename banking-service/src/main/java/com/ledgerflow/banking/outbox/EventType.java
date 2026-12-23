package com.ledgerflow.banking.outbox;

public enum EventType {
    ACCOUNT_CREATED("AccountCreated"),
    ACCOUNT_FROZEN("AccountFrozen"),
    ACCOUNT_UNFROZEN("AccountUnfrozen"),
    TRANSFER_COMPLETED("TransferCompleted"),
    TRANSFER_REJECTED("TransferRejected"),
    TRANSACTION_REVERSED("TransactionReversed"),
    TRANSACTION_FLAGGED("TransactionFlagged");

    private final String wireName;

    EventType(String wireName) {
        this.wireName = wireName;
    }

    public String wireName() {
        return wireName;
    }
}
