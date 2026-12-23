package com.ledgerflow.banking.ledger;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ReconciliationReport(Instant checkedAt, boolean balanced, long transactionCount, long entryCount,
        BigDecimal totalDebits, BigDecimal totalCredits, BigDecimal sumOfAllBalances,
        List<AccountMismatch> accountMismatches, List<UUID> unbalancedTransactions,
        List<UUID> overdrawnCustomerAccounts) {

    public record AccountMismatch(UUID accountId, String accountNumber, BigDecimal storedBalance,
            BigDecimal ledgerBalance) {
    }
}
