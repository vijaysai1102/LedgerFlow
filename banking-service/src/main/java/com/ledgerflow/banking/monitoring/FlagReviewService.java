package com.ledgerflow.banking.monitoring;

import com.ledgerflow.banking.audit.AuditAction;
import com.ledgerflow.banking.audit.AuditService;
import com.ledgerflow.banking.common.ApiException;
import com.ledgerflow.banking.common.PageResponse;
import com.ledgerflow.banking.identity.AuthenticatedUser;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FlagReviewService {

    private static final String SELECT_VIEW = """
            SELECT f.*, t.reference, t.type AS transaction_type, t.status AS transaction_status, t.amount,
                   customer.full_name AS customer_name, reviewer.email AS reviewer_email
            FROM transaction_flags f
            JOIN transactions t ON t.id = f.transaction_id
            JOIN users customer ON customer.id = t.initiated_by
            LEFT JOIN users reviewer ON reviewer.id = f.reviewed_by
            """;

    private final TransactionFlagRepository flags;
    private final JdbcClient jdbc;
    private final AuditService audit;
    private final Clock clock;

    FlagReviewService(TransactionFlagRepository flags, JdbcClient jdbc, AuditService audit, Clock clock) {
        this.flags = flags;
        this.jdbc = jdbc;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<FlagView> list(FlagStatus status, int page, int size) {
        String statusName = status == null ? "" : status.name();
        long total = jdbc.sql("SELECT count(*) FROM transaction_flags WHERE :status = '' OR status = :status")
                .param("status", statusName).query(Long.class).single();
        List<FlagView> items = jdbc.sql(SELECT_VIEW + """
                        WHERE :status = '' OR f.status = :status
                        ORDER BY f.created_at DESC, f.id LIMIT :limit OFFSET :offset
                        """)
                .param("status", statusName).param("limit", size).param("offset", (long) page * size)
                .query((row, index) -> toView(row)).list();
        return PageResponse.of(items, page, size, total);
    }

    @Transactional
    public FlagView review(AuthenticatedUser reviewer, UUID flagId, FlagStatus newStatus, String note) {
        TransactionFlag flag = flags.findById(flagId).orElseThrow(() -> ApiException.notFound("Flag"));
        flag.review(newStatus, reviewer.id(), note, clock.instant());
        flags.saveAndFlush(flag);
        audit.record(reviewer.id(), reviewer.email(), AuditAction.FLAG_REVIEWED, "FLAG", flagId,
                "status=" + newStatus);
        return jdbc.sql(SELECT_VIEW + " WHERE f.id = :id").param("id", flagId)
                .query((row, index) -> toView(row)).single();
    }

    private static FlagView toView(ResultSet row) throws SQLException {
        return new FlagView(row.getObject("id", UUID.class), row.getObject("transaction_id", UUID.class),
                row.getString("reference"), row.getString("transaction_type"), row.getString("transaction_status"),
                row.getBigDecimal("amount"), row.getString("customer_name"), row.getString("rule_code"),
                FlagSeverity.valueOf(row.getString("severity")), row.getString("reason"),
                FlagStatus.valueOf(row.getString("status")), row.getString("reviewer_email"),
                row.getString("review_note"), row.getTimestamp("created_at").toInstant(),
                row.getTimestamp("updated_at").toInstant());
    }
}
