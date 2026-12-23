package com.ledgerflow.banking.audit;

import com.ledgerflow.banking.common.CorrelationId;
import com.ledgerflow.banking.common.PageResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {

    private final AuditLogRepository auditLogs;
    private final Clock clock;

    AuditService(AuditLogRepository auditLogs, Clock clock) {
        this.auditLogs = auditLogs;
        this.clock = clock;
    }

    /** MANDATORY: an audit entry is only meaningful if it commits together with the action it describes. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID actorId, String actorEmail, AuditAction action, String entityType, UUID entityId,
            String detail) {
        auditLogs.save(new AuditLog(clock.instant(), actorId, actorEmail, action, entityType, entityId.toString(),
                detail, CorrelationId.current()));
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditLogView> search(AuditAction action, String actorEmail, Instant from, Instant to,
            int page, int size) {
        Specification<AuditLog> filter = (root, query, builder) -> builder.conjunction();
        if (action != null) {
            filter = filter.and((root, query, builder) -> builder.equal(root.get("action"), action));
        }
        if (actorEmail != null && !actorEmail.isBlank()) {
            String pattern = "%" + actorEmail.strip().toLowerCase(Locale.ROOT) + "%";
            filter = filter.and((root, query, builder) -> builder.like(root.get("actorEmail"), pattern));
        }
        if (from != null) {
            filter = filter.and((root, query, builder) -> builder.greaterThanOrEqualTo(root.get("occurredAt"), from));
        }
        if (to != null) {
            filter = filter.and((root, query, builder) -> builder.lessThan(root.get("occurredAt"), to));
        }
        Sort newestFirst = Sort.by(Sort.Direction.DESC, "id");
        return PageResponse.from(auditLogs.findAll(filter, PageRequest.of(page, size, newestFirst)), AuditLog::toView);
    }
}
