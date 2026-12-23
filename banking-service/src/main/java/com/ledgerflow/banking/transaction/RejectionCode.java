package com.ledgerflow.banking.transaction;

public enum RejectionCode {
    SOURCE_ACCOUNT_NOT_ACTIVE("The source account is not active"),
    DESTINATION_ACCOUNT_NOT_ACTIVE("The destination account cannot receive funds"),
    TRANSACTION_LIMIT_EXCEEDED("The amount is above the limit for a single transaction"),
    INSUFFICIENT_FUNDS("The available balance is too low"),
    DAILY_LIMIT_EXCEEDED("The daily outgoing limit for this account would be exceeded");

    private final String message;

    RejectionCode(String message) {
        this.message = message;
    }

    public String message() {
        return message;
    }
}
