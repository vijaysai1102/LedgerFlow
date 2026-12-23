package com.ledgerflow.banking.transaction;

import com.fasterxml.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;

final class JsonAssertions {

    private JsonAssertions() {
    }

    static void assertCounterpartyIsMasked(JsonNode party, String fullAccountNumber) {
        assertThat(party.path("accountId").isNull()).isTrue();
        assertThat(party.path("accountNumber").asText()).doesNotContain(fullAccountNumber)
                .endsWith(fullAccountNumber.substring(fullAccountNumber.length() - 4));
        assertThat(party.path("name").asText()).isEqualTo("Test C.");
    }
}
