package com.ledgerflow.banking.common;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.transaction.CannotCreateTransactionException;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    @Test
    void anExhaustedConnectionPoolIsReportedAsRetryable() {
        var response = new GlobalExceptionHandler()
                .handleOverload(new CannotCreateTransactionException("pool exhausted"));

        assertThat(response.getStatusCode().value()).isEqualTo(503);
        assertThat(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isNotBlank();
        assertThat(response.getBody().getProperties()).containsEntry("code", "SERVICE_BUSY");
        assertThat(response.getBody().getDetail()).doesNotContain("pool");
    }
}
