package com.ledgerflow.banking.admin;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class SystemStatisticsService {

    private static final int DAYS_SHOWN = 14;

    private final JdbcClient jdbc;
    private final Clock clock;

    SystemStatisticsService(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    record DailyVolume(LocalDate date, long completed, long rejected, BigDecimal completedAmount) {
    }

    record SystemStatistics(long users, long activeAccounts, long frozenAccounts, BigDecimal customerFunds,
            long openFlags, long pendingEvents, List<DailyVolume> dailyVolumes) {
    }

    @Transactional(readOnly = true)
    public SystemStatistics collect() {
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        return new SystemStatistics(
                count("SELECT count(*) FROM users"),
                count("SELECT count(*) FROM accounts WHERE ownership = 'CUSTOMER' AND status = 'ACTIVE'"),
                count("SELECT count(*) FROM accounts WHERE status = 'FROZEN'"),
                jdbc.sql("SELECT coalesce(sum(balance), 0) FROM accounts WHERE ownership = 'CUSTOMER'")
                        .query(BigDecimal.class).single(),
                count("SELECT count(*) FROM transaction_flags WHERE status IN ('OPEN', 'UNDER_REVIEW')"),
                count("SELECT count(*) FROM outbox_events WHERE published_at IS NULL"),
                dailyVolumes(today.minusDays(DAYS_SHOWN - 1L), today));
    }

    private long count(String sql) {
        return jdbc.sql(sql).query(Long.class).single();
    }

    private List<DailyVolume> dailyVolumes(LocalDate firstDay, LocalDate lastDay) {
        return jdbc.sql("""
                        SELECT day::date AS day,
                               count(t.id) FILTER (WHERE t.status <> 'REJECTED') AS completed,
                               count(t.id) FILTER (WHERE t.status = 'REJECTED') AS rejected,
                               coalesce(sum(t.amount) FILTER (WHERE t.status <> 'REJECTED'), 0) AS completed_amount
                        FROM generate_series(CAST(:firstDay AS timestamp), CAST(:lastDay AS timestamp), '1 day') AS day
                        LEFT JOIN transactions t ON t.created_at >= day AT TIME ZONE 'UTC'
                                                AND t.created_at < (day + interval '1 day') AT TIME ZONE 'UTC'
                        GROUP BY day ORDER BY day
                        """)
                .param("firstDay", firstDay).param("lastDay", lastDay)
                .query((row, index) -> new DailyVolume(row.getObject("day", LocalDate.class),
                        row.getLong("completed"), row.getLong("rejected"), row.getBigDecimal("completed_amount")))
                .list();
    }
}
