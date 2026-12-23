package com.ledgerflow.banking.transaction;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Aggregates over recent activity. Limits use them under the source account lock, so they cannot be raced. */
@Component
public class ActivityStatistics {

    private final JdbcClient jdbc;

    ActivityStatistics(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public BigDecimal completedOutgoingAmount(UUID accountId, Instant since) {
        return jdbc.sql("""
                        SELECT coalesce(sum(amount), 0) FROM transactions
                        WHERE source_account_id = :accountId AND created_at >= :since
                          AND status = 'COMPLETED' AND type IN ('TRANSFER', 'WITHDRAWAL')
                        """)
                .param("accountId", accountId).param("since", since.atOffset(ZoneOffset.UTC))
                .query(BigDecimal.class).single();
    }

    public long completedTransferCount(UUID accountId, Instant since) {
        return jdbc.sql("""
                        SELECT count(*) FROM transactions
                        WHERE source_account_id = :accountId AND created_at >= :since
                          AND status = 'COMPLETED' AND type = 'TRANSFER'
                        """)
                .param("accountId", accountId).param("since", since.atOffset(ZoneOffset.UTC))
                .query(Long.class).single();
    }

    public long rejectedCount(UUID accountId, Instant since) {
        return jdbc.sql("""
                        SELECT count(*) FROM transactions
                        WHERE source_account_id = :accountId AND created_at >= :since AND status = 'REJECTED'
                        """)
                .param("accountId", accountId).param("since", since.atOffset(ZoneOffset.UTC))
                .query(Long.class).single();
    }

    public boolean isFlaggedSince(String ruleCode, UUID accountId, Instant since) {
        return jdbc.sql("""
                        SELECT EXISTS (SELECT 1 FROM transaction_flags f JOIN transactions t ON t.id = f.transaction_id
                                       WHERE t.source_account_id = :accountId AND t.created_at >= :since
                                         AND f.rule_code = :ruleCode)
                        """)
                .param("accountId", accountId).param("since", since.atOffset(ZoneOffset.UTC))
                .param("ruleCode", ruleCode)
                .query(Boolean.class).single();
    }
}
