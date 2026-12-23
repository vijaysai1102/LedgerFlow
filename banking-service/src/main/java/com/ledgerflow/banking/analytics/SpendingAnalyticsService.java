package com.ledgerflow.banking.analytics;

import com.ledgerflow.banking.transaction.TransactionCategory;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Money that entered or left the customer's accounts. Moves between own accounts and reversed items are ignored. */
@Service
class SpendingAnalyticsService {

    private final JdbcClient jdbc;
    private final Clock clock;

    SpendingAnalyticsService(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    record MonthlyFlow(String month, BigDecimal incoming, BigDecimal outgoing) {
    }

    record CategorySpending(TransactionCategory category, BigDecimal amount, long transactions) {
    }

    record SpendingReport(List<MonthlyFlow> monthlyFlows, List<CategorySpending> categories) {
    }

    @Transactional(readOnly = true)
    public SpendingReport report(UUID userId, int months) {
        YearMonth currentMonth = YearMonth.from(clock.instant().atOffset(ZoneOffset.UTC));
        YearMonth firstMonth = currentMonth.minusMonths(months - 1L);
        OffsetDateTime since = firstMonth.atDay(1).atStartOfDay().atOffset(ZoneOffset.UTC);
        return new SpendingReport(monthlyFlows(userId, since), categories(userId, since));
    }

    private List<MonthlyFlow> monthlyFlows(UUID userId, OffsetDateTime since) {
        return jdbc.sql("""
                        SELECT to_char(month, 'YYYY-MM') AS month,
                               coalesce(sum(t.amount) FILTER (WHERE d.owner_id = :userId), 0) AS incoming,
                               coalesce(sum(t.amount) FILTER (WHERE s.owner_id = :userId), 0) AS outgoing
                        FROM generate_series(CAST(:since AS timestamptz) AT TIME ZONE 'UTC',
                                             now() AT TIME ZONE 'UTC', '1 month') AS month
                        LEFT JOIN (transactions t
                                   JOIN accounts s ON s.id = t.source_account_id
                                   JOIN accounts d ON d.id = t.destination_account_id)
                               ON t.status = 'COMPLETED' AND t.type <> 'REVERSAL'
                              AND t.created_at >= month AT TIME ZONE 'UTC'
                              AND t.created_at < (month + interval '1 month') AT TIME ZONE 'UTC'
                              AND (s.owner_id = :userId OR d.owner_id = :userId)
                              AND s.owner_id IS DISTINCT FROM d.owner_id
                        GROUP BY month ORDER BY month
                        """)
                .param("userId", userId).param("since", since)
                .query((row, index) -> new MonthlyFlow(row.getString("month"), row.getBigDecimal("incoming"),
                        row.getBigDecimal("outgoing")))
                .list();
    }

    private List<CategorySpending> categories(UUID userId, OffsetDateTime since) {
        return jdbc.sql("""
                        SELECT t.category, sum(t.amount) AS amount, count(*) AS transactions
                        FROM transactions t
                        JOIN accounts s ON s.id = t.source_account_id
                        JOIN accounts d ON d.id = t.destination_account_id
                        WHERE s.owner_id = :userId AND d.owner_id IS DISTINCT FROM s.owner_id
                          AND t.status = 'COMPLETED' AND t.type <> 'REVERSAL' AND t.created_at >= :since
                        GROUP BY t.category ORDER BY amount DESC
                        """)
                .param("userId", userId).param("since", since)
                .query((row, index) -> new CategorySpending(TransactionCategory.valueOf(row.getString("category")),
                        row.getBigDecimal("amount"), row.getLong("transactions")))
                .list();
    }
}
