package com.ledgerflow.banking.identity;

import java.util.Arrays;

/** Ids match the rows inserted into the roles table by migration V1. */
public enum RoleName {
    CUSTOMER((short) 1),
    ADMIN((short) 2),
    AUDITOR((short) 3);

    private final short databaseId;

    RoleName(short databaseId) {
        this.databaseId = databaseId;
    }

    short databaseId() {
        return databaseId;
    }

    static RoleName fromDatabaseId(short databaseId) {
        return Arrays.stream(values())
                .filter(role -> role.databaseId == databaseId)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Unknown role id " + databaseId));
    }
}
