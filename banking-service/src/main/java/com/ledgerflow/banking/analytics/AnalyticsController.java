package com.ledgerflow.banking.analytics;

import com.ledgerflow.banking.analytics.SpendingAnalyticsService.SpendingReport;
import com.ledgerflow.banking.identity.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/analytics")
@Tag(name = "Analytics", description = "Role CUSTOMER, own accounts only")
class AnalyticsController {

    private final SpendingAnalyticsService analyticsService;

    AnalyticsController(SpendingAnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping("/spending")
    @Operation(summary = "Monthly cash flow and spending by category")
    SpendingReport spending(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "6") @Min(1) @Max(12) int months) {
        return analyticsService.report(user.id(), months);
    }
}
