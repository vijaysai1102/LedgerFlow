package com.ledgerflow.banking.idempotency;

import com.ledgerflow.banking.common.ApiException;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Claims a key inside the caller's financial transaction. The claim, the money movement and the stored result
 * commit or roll back together, so a crash can never leave a key without its result.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class IdempotencyService {

    private static final Pattern VALID_KEY = Pattern.compile("[A-Za-z0-9_-]{8,80}");

    private final JdbcClient jdbc;
    private final Clock clock;

    IdempotencyService(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    private record StoredRequest(String requestHash, UUID transactionId) {
    }

    /**
     * @return the transaction created by an earlier identical request, or empty when this request owns the key.
     *         While another transaction holds the same key uncommitted, the insert waits for it.
     */
    public Optional<UUID> claim(UUID userId, String key, String requestHash) {
        if (key == null || !VALID_KEY.matcher(key).matches()) {
            throw ApiException.badRequest("INVALID_IDEMPOTENCY_KEY",
                    "The Idempotency-Key header must be 8 to 80 letters, digits, '-' or '_'");
        }
        int inserted = jdbc.sql("""
                        INSERT INTO idempotency_records (user_id, idempotency_key, request_hash, created_at)
                        VALUES (:userId, :key, :requestHash, :now)
                        ON CONFLICT (user_id, idempotency_key) DO NOTHING
                        """)
                .param("userId", userId).param("key", key).param("requestHash", requestHash)
                .param("now", clock.instant().atOffset(ZoneOffset.UTC))
                .update();
        if (inserted == 1) {
            return Optional.empty();
        }
        StoredRequest stored = jdbc.sql("""
                        SELECT request_hash, transaction_id FROM idempotency_records
                        WHERE user_id = :userId AND idempotency_key = :key
                        """)
                .param("userId", userId).param("key", key)
                .query((row, index) -> new StoredRequest(row.getString("request_hash"),
                        row.getObject("transaction_id", UUID.class)))
                .single();
        if (!stored.requestHash().equals(requestHash)) {
            throw ApiException.conflict("IDEMPOTENCY_KEY_REUSED",
                    "This idempotency key was already used for a different request");
        }
        return Optional.of(stored.transactionId());
    }

    public void complete(UUID userId, String key, UUID transactionId) {
        jdbc.sql("""
                        UPDATE idempotency_records SET transaction_id = :transactionId
                        WHERE user_id = :userId AND idempotency_key = :key
                        """)
                .param("transactionId", transactionId).param("userId", userId).param("key", key)
                .update();
    }
}
