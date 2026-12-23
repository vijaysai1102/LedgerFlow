package com.ledgerflow.banking.transaction;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/** Readable reference such as LF-20260114-7K2M9QXWTB. Uniqueness is guaranteed by the database constraint. */
final class TransactionReference {

    // No 0/O or 1/I/L, because people read these aloud and retype them.
    private static final String ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final int RANDOM_LENGTH = 10;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);
    private static final SecureRandom RANDOM = new SecureRandom();

    private TransactionReference() {
    }

    static String generate(Instant occurredAt) {
        StringBuilder reference = new StringBuilder("LF-").append(DATE.format(occurredAt)).append('-');
        RANDOM.ints(RANDOM_LENGTH, 0, ALPHABET.length()).mapToObj(ALPHABET::charAt).forEach(reference::append);
        return reference.toString();
    }
}
