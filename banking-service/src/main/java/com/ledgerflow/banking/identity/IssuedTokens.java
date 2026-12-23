package com.ledgerflow.banking.identity;

import java.time.Instant;

record IssuedTokens(String accessToken, Instant accessTokenExpiresAt, String refreshToken, UserProfile user) {

    @Override
    public String toString() {
        return "IssuedTokens[user=" + user.id() + "]";
    }
}
