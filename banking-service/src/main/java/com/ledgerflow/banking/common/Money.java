package com.ledgerflow.banking.common;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Rules for the only supported currency. Amounts are never rounded: extra precision is an error. */
public final class Money {

    public static final String CURRENCY = "USD";
    public static final int SCALE = 2;

    private Money() {
    }

    public static BigDecimal exact(BigDecimal amount) {
        return amount.setScale(SCALE, RoundingMode.UNNECESSARY);
    }

    public static BigDecimal positive(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw ApiException.badRequest("INVALID_AMOUNT", "Amount must be greater than zero");
        }
        try {
            return exact(amount);
        } catch (ArithmeticException exception) {
            throw ApiException.badRequest("INVALID_AMOUNT", "Amount can have at most two decimal places");
        }
    }
}
