package com.ledgerflow.banking.identity;

import com.ledgerflow.banking.audit.AuditAction;
import com.ledgerflow.banking.audit.AuditService;
import com.ledgerflow.banking.common.ApiException;
import com.ledgerflow.banking.common.Hashing;
import com.ledgerflow.banking.config.SecurityProperties;
import com.ledgerflow.banking.identity.RefreshToken.RevocationReason;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AuthService {

    private static final String USER_ENTITY = "USER";

    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final TokenIssuer tokenIssuer;
    private final PasswordEncoder passwordEncoder;
    private final AuditService audit;
    private final SecurityProperties properties;
    private final Clock clock;
    private final String unknownUserHash;

    AuthService(UserRepository users, RefreshTokenRepository refreshTokens, TokenIssuer tokenIssuer,
            PasswordEncoder passwordEncoder, AuditService audit, SecurityProperties properties, Clock clock) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.tokenIssuer = tokenIssuer;
        this.passwordEncoder = passwordEncoder;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
        this.unknownUserHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public IssuedTokens register(String email, String password, String fullName, String phone) {
        String normalizedEmail = User.normalizeEmail(email);
        if (users.existsByEmail(normalizedEmail)) {
            throw ApiException.conflict("EMAIL_ALREADY_REGISTERED", "An account with this email already exists");
        }
        User user = users.saveAndFlush(new User(normalizedEmail, passwordEncoder.encode(password), fullName, phone,
                Set.of(RoleName.CUSTOMER), clock.instant()));
        audit.record(user.getId(), user.getEmail(), AuditAction.USER_REGISTERED, USER_ENTITY, user.getId(), null);
        return tokenIssuer.issue(user, UUID.randomUUID());
    }

    // The failure counter and audit entry must be kept when the login is refused.
    @Transactional(noRollbackFor = ApiException.class)
    public IssuedTokens login(String email, String password) {
        Instant now = clock.instant();
        Optional<User> candidate = users.findByEmailForLogin(User.normalizeEmail(email));
        if (candidate.isEmpty()) {
            // Spend the same hashing time as for a real user, so timing does not reveal registered emails.
            passwordEncoder.matches(password, unknownUserHash);
            throw invalidCredentials();
        }
        User user = candidate.get();
        boolean passwordMatches = passwordEncoder.matches(password, user.getPasswordHash());
        if (user.isLocked(now)) {
            throw invalidCredentials();
        }
        if (!passwordMatches || !user.isEnabled()) {
            user.recordFailedLogin(properties.maxFailedLogins(), properties.lockoutDuration(), now);
            audit.record(user.getId(), user.getEmail(), AuditAction.LOGIN_FAILED, USER_ENTITY, user.getId(), null);
            throw invalidCredentials();
        }
        user.recordSuccessfulLogin();
        audit.record(user.getId(), user.getEmail(), AuditAction.LOGIN_SUCCEEDED, USER_ENTITY, user.getId(), null);
        return tokenIssuer.issue(user, UUID.randomUUID());
    }

    // Revoking a stolen family must be kept although the request itself fails.
    @Transactional(noRollbackFor = ApiException.class)
    public IssuedTokens refresh(String rawToken) {
        Instant now = clock.instant();
        RefreshToken token = refreshTokens.findByTokenHash(Hashing.sha256Hex(rawToken))
                .orElseThrow(AuthService::invalidRefreshToken);
        if (token.isRevoked()) {
            int revokedSessions = refreshTokens.revokeFamily(token.getFamilyId(), RevocationReason.REUSE_DETECTED, now);
            audit.record(token.getUserId(), null, AuditAction.REFRESH_TOKEN_REUSED, USER_ENTITY, token.getUserId(),
                    "Active tokens revoked: " + revokedSessions);
            throw invalidRefreshToken();
        }
        if (token.isExpired(now)) {
            throw invalidRefreshToken();
        }
        User user = users.findById(token.getUserId()).filter(User::isEnabled)
                .orElseThrow(AuthService::invalidRefreshToken);
        token.revoke(RevocationReason.ROTATED, now);
        return tokenIssuer.issue(user, token.getFamilyId());
    }

    @Transactional
    public void logout(String rawToken) {
        refreshTokens.findByTokenHash(Hashing.sha256Hex(rawToken)).ifPresent(token -> {
            refreshTokens.revokeFamily(token.getFamilyId(), RevocationReason.LOGOUT, clock.instant());
            audit.record(token.getUserId(), null, AuditAction.LOGGED_OUT, USER_ENTITY, token.getUserId(), null);
        });
    }

    // One message for every cause: a caller must not learn whether the email exists or is locked.
    private static ApiException invalidCredentials() {
        return ApiException.unauthorized("INVALID_CREDENTIALS",
                "Email or password is incorrect, or the account is temporarily locked");
    }

    private static ApiException invalidRefreshToken() {
        return ApiException.unauthorized("INVALID_REFRESH_TOKEN", "Your session has ended. Please sign in again.");
    }
}
