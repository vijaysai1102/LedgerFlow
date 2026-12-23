package com.ledgerflow.banking.audit;

import com.ledgerflow.banking.common.PageResponse;
import com.ledgerflow.banking.ledger.ReconciliationReport;
import com.ledgerflow.banking.ledger.ReconciliationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/audit")
@Tag(name = "Audit", description = "Role AUDITOR or ADMIN, read-only")
class AuditController {

    private final AuditService auditService;
    private final ReconciliationService reconciliationService;

    AuditController(AuditService auditService, ReconciliationService reconciliationService) {
        this.auditService = auditService;
        this.reconciliationService = reconciliationService;
    }

    @GetMapping("/logs")
    @Operation(summary = "Search the append-only audit log")
    PageResponse<AuditLogView> logs(@RequestParam(required = false) AuditAction action,
            @RequestParam(required = false) @Size(max = 254) String actorEmail,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return auditService.search(action, actorEmail, from, to, page, size);
    }

    @GetMapping("/reconciliation")
    @Operation(summary = "Recompute all balances from the ledger and report differences")
    ReconciliationReport reconciliation() {
        return reconciliationService.reconcile();
    }
}
