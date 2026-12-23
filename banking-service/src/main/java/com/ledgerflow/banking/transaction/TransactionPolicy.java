package com.ledgerflow.banking.transaction;

import com.ledgerflow.banking.account.Account;
import com.ledgerflow.banking.account.AccountOwnership;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/** Decides whether a well-formed request may move money. It has no side effects. */
@Component
class TransactionPolicy {

    private final TransactionLimits limits;

    TransactionPolicy(TransactionLimits limits) {
        this.limits = limits;
    }

    Optional<RejectionCode> findRejection(Account source, Account destination, BigDecimal amount,
            Supplier<BigDecimal> outgoingToday) {
        if (!source.isActive()) {
            return Optional.of(RejectionCode.SOURCE_ACCOUNT_NOT_ACTIVE);
        }
        if (!destination.isActive()) {
            return Optional.of(RejectionCode.DESTINATION_ACCOUNT_NOT_ACTIVE);
        }
        if (amount.compareTo(limits.maxTransactionAmount()) > 0) {
            return Optional.of(RejectionCode.TRANSACTION_LIMIT_EXCEEDED);
        }
        if (source.getOwnership() == AccountOwnership.SYSTEM) {
            return Optional.empty();
        }
        if (source.availableBalance().compareTo(amount) < 0) {
            return Optional.of(RejectionCode.INSUFFICIENT_FUNDS);
        }
        if (outgoingToday.get().add(amount).compareTo(limits.maxDailyOutgoingAmount()) > 0) {
            return Optional.of(RejectionCode.DAILY_LIMIT_EXCEEDED);
        }
        return Optional.empty();
    }
}
