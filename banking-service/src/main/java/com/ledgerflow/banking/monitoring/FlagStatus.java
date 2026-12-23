package com.ledgerflow.banking.monitoring;

import java.util.Set;

public enum FlagStatus {
    OPEN,
    UNDER_REVIEW,
    RESOLVED,
    DISMISSED;

    Set<FlagStatus> nextStatuses() {
        return switch (this) {
            case OPEN -> Set.of(UNDER_REVIEW, DISMISSED);
            case UNDER_REVIEW -> Set.of(RESOLVED, DISMISSED);
            case RESOLVED, DISMISSED -> Set.of();
        };
    }

    boolean isFinal() {
        return nextStatuses().isEmpty();
    }
}
